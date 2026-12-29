package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiAgentArtifact;
import com.wanji.know.domain.AiAgentRun;
import com.wanji.know.domain.AiAgentRunStep;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatFeedback;
import com.wanji.know.domain.AiChatKbSupplement;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatMessageVersion;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.mapper.AiAgentArtifactMapper;
import com.wanji.know.mapper.AiAgentRunMapper;
import com.wanji.know.mapper.AiAgentRunStepMapper;
import com.wanji.know.mapper.AiChatAttachmentMapper;
import com.wanji.know.mapper.AiChatFeedbackMapper;
import com.wanji.know.mapper.AiChatKbSupplementMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatMessageVersionMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkbenchDataRetentionServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        for (Class<?> entity : List.of(
            AiChatSession.class, AiChatMessage.class, AiChatAttachment.class,
            AiAgentArtifact.class, AiAgentRun.class, AiAgentRunStep.class,
            AiChatFeedback.class, AiChatMessageVersion.class, AiChatKbSupplement.class,
            AiWorkbenchSkillInstance.class)) {
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Mock
    private AiAgentRunStepMapper stepMapper;

    @Mock
    private AiAgentRunMapper runMapper;

    @Mock
    private AiChatMessageMapper messageMapper;

    @Mock
    private WorkbenchArtifactService artifactService;

    @Mock
    private AiChatSessionMapper sessionMapper;

    @Mock
    private AiChatAttachmentMapper attachmentMapper;

    @Mock
    private AiAgentArtifactMapper artifactMapper;

    @Mock
    private AiChatFeedbackMapper feedbackMapper;

    @Mock
    private AiChatMessageVersionMapper messageVersionMapper;

    @Mock
    private AiChatKbSupplementMapper kbSupplementMapper;

    @Mock
    private AiWorkbenchSkillInstanceMapper skillInstanceMapper;

    @Mock
    private WorkbenchPaths paths;

    @TempDir
    Path tempDir;

    @Test
    void purgesSoftDeletedSessionDataAndWorkspace() throws Exception {
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setRunStepRetentionDays(0);
        properties.setRunRetentionDays(0);
        properties.setArtifactRetentionDays(0);
        properties.setDeletedSessionRetentionDays(30);

        WorkbenchDataRetentionService service = new WorkbenchDataRetentionService(
            stepMapper, runMapper, messageMapper, properties, artifactService,
            sessionMapper, attachmentMapper, artifactMapper, feedbackMapper,
            messageVersionMapper, kbSupplementMapper, skillInstanceMapper, paths);

        AiChatSession session = new AiChatSession();
        session.setId(1L);
        session.setUserKey("admin");
        session.setSource(WorkbenchSessionService.SOURCE);
        session.setDeleted(System.currentTimeMillis() - 31L * 86_400_000L);

        AiChatMessage message = new AiChatMessage();
        message.setId(10L);
        message.setSessionId(1L);

        when(sessionMapper.selectList(any())).thenReturn(List.of(session), List.of());
        when(messageMapper.selectList(any())).thenReturn(List.of(message));
        when(attachmentMapper.selectList(any())).thenReturn(List.of());

        Path sessionDir = tempDir.resolve("sessions/1");
        Files.createDirectories(sessionDir.resolve("outputs"));
        Files.writeString(sessionDir.resolve("outputs/report.pdf"), "pdf");
        when(paths.sessionDir("admin", 1L)).thenReturn(sessionDir);

        service.cleanup();

        verify(sessionMapper, org.mockito.Mockito.atLeastOnce()).selectList(any());
        verify(messageMapper, org.mockito.Mockito.atLeastOnce()).selectList(any());
        verify(attachmentMapper, org.mockito.Mockito.atLeastOnce()).selectList(any());
        verify(paths, org.mockito.Mockito.atLeastOnce()).sessionDir("admin", 1L);
        verify(sessionMapper).deleteById(1L);
        assertFalse(Files.exists(sessionDir), "会话目录应被删除");
        verify(messageMapper).delete(any());
        verify(feedbackMapper).delete(any());
        verify(messageVersionMapper).delete(any());
        verify(kbSupplementMapper).delete(any());
        verify(attachmentMapper).delete(any());
        verify(artifactMapper).delete(any());
        verify(stepMapper).delete(any());
        verify(runMapper).delete(any());
    }

    @Test
    void doesNotPurgeRecentSoftDeletedSession() {
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setRunStepRetentionDays(0);
        properties.setRunRetentionDays(0);
        properties.setArtifactRetentionDays(0);
        properties.setDeletedSessionRetentionDays(30);

        WorkbenchDataRetentionService service = new WorkbenchDataRetentionService(
            stepMapper, runMapper, messageMapper, properties, artifactService,
            sessionMapper, attachmentMapper, artifactMapper, feedbackMapper,
            messageVersionMapper, kbSupplementMapper, skillInstanceMapper, paths);

        when(sessionMapper.selectList(any())).thenReturn(List.of());

        service.cleanup();

        org.mockito.Mockito.verify(sessionMapper, org.mockito.Mockito.never()).deleteById(any(Long.class));
        org.mockito.Mockito.verifyNoInteractions(messageMapper, feedbackMapper, artifactMapper);
    }

    @Test
    void cleanupRemovedSkillInstancesDeletesRowsAndDirectories() throws Exception {
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setRunStepRetentionDays(0);
        properties.setRunRetentionDays(0);
        properties.setArtifactRetentionDays(0);
        properties.setDeletedSessionRetentionDays(0);
        properties.setRemovedSkillInstanceRetentionDays(30);

        AiWorkbenchSkillInstance instance = new AiWorkbenchSkillInstance();
        instance.setId(1L);
        instance.setUserKey("alice");
        instance.setSkillId(10L);
        instance.setStatus("removed");
        instance.setUpdateTime(new Date(System.currentTimeMillis() - 31L * 86_400_000L));
        when(skillInstanceMapper.selectList(any())).thenReturn(List.of(instance), List.of());

        Path dir = tempDir.resolve("skills/1");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("SKILL.md"), "hello");
        when(paths.skillDir("alice", 1L)).thenReturn(dir);

        WorkbenchDataRetentionService service = new WorkbenchDataRetentionService(
            stepMapper, runMapper, messageMapper, properties, artifactService,
            sessionMapper, attachmentMapper, artifactMapper, feedbackMapper,
            messageVersionMapper, kbSupplementMapper, skillInstanceMapper, paths);

        service.cleanup();

        assertFalse(Files.exists(dir), "超期 removed 实例应清理物化目录");
        verify(skillInstanceMapper).hardDeleteById(1L);
    }
}
