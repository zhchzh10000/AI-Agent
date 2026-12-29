package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiAgentArtifact;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.mapper.AiAgentArtifactMapper;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkbenchArtifactServiceTest {

    @Mock
    private AiAgentArtifactMapper artifactMapper;

    @Mock
    private AiChatSessionMapper sessionMapper;

    @Mock
    private AiAgentMapper agentMapper;

    @Mock
    private WorkbenchSessionService sessionService;

    @Mock
    private WorkbenchPaths paths;

    @TempDir
    Path tempDir;

    @Test
    void cleanupExpiredDeletesIndexAndFile() throws Exception {
        WorkbenchArtifactService service = service(new WorkbenchProperties());
        Path sessionDir = tempDir.resolve("sessions/1");
        Path file = sessionDir.resolve("outputs/x.pdf");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "pdf-content");

        AiAgentArtifact artifact = artifact(5L, 1L, "outputs/x.pdf", new Date(0));
        when(artifactMapper.selectList(any())).thenReturn(List.of(artifact), List.of());
        when(sessionMapper.selectById(1L)).thenReturn(session(1L, "admin"));
        when(paths.sessionDir("admin", 1L)).thenReturn(sessionDir);

        int removed = service.cleanupExpiredArtifacts(30);

        assertEquals(1, removed);
        assertFalse(Files.exists(file), "过期产物文件应被删除");
        verify(artifactMapper).deleteById(5L);
    }

    @Test
    void scanExcludesIntermediateJsonAndTxt() throws Exception {
        WorkbenchArtifactService service = service(new WorkbenchProperties());
        Path sessionDir = tempDir.resolve("sessions/4");
        Files.createDirectories(sessionDir.resolve("outputs"));
        Files.writeString(sessionDir.resolve("outputs/report.docx"), "docx");
        Files.writeString(sessionDir.resolve("outputs/rows.json"), "{}");
        Files.writeString(sessionDir.resolve("outputs/fetch_log.txt"), "log");

        when(paths.sessionDir("admin", 4L)).thenReturn(sessionDir);

        List<String> names = service.scan("run", 4L, 1L, "admin", Map.of())
                .stream().map(view -> view.getName()).toList();

        assertEquals(List.of("report.docx"), names);
    }

    @Test
    void listExcludesExistingJsonAndTxtRows() throws Exception {
        WorkbenchArtifactService service = service(new WorkbenchProperties());
        Path sessionDir = tempDir.resolve("sessions/5");
        Files.createDirectories(sessionDir.resolve("outputs"));
        Files.writeString(sessionDir.resolve("outputs/report.docx"), "docx");
        Files.writeString(sessionDir.resolve("outputs/rows.json"), "{}");
        Files.writeString(sessionDir.resolve("outputs/fetch_log.txt"), "log");
        when(sessionService.requireOwned(5L, "admin")).thenReturn(session(5L, "admin"));
        when(paths.sessionDir("admin", 5L)).thenReturn(sessionDir);
        when(artifactMapper.selectList(any())).thenReturn(List.of(
                artifact(11L, 5L, "outputs/report.docx", new Date()),
                artifact(12L, 5L, "outputs/rows.json", new Date()),
                artifact(13L, 5L, "outputs/fetch_log.txt", new Date())));

        List<String> names = service.list(5L, "admin")
                .stream().map(view -> view.getName()).toList();

        assertEquals(List.of("report.docx"), names);
    }

    @Test
    void quotaRejectsWhenNonArtifactFilesExceedLimit() throws Exception {
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setMaxSessionDiskBytes(100);
        properties.setMaxUserDiskBytes(0);
        WorkbenchArtifactService service = service(properties);

        Path sessionDir = tempDir.resolve("sessions/2");
        Files.createDirectories(sessionDir);
        Files.write(sessionDir.resolve("big.bin"), new byte[200]);
        when(paths.sessionDir("admin", 2L)).thenReturn(sessionDir);
        when(artifactMapper.selectList(any())).thenReturn(List.of());

        String error = service.checkQuota("admin", 2L);

        assertNotNull(error);
        assertTrue(error.contains("超过上限"), error);
    }

    @Test
    void quotaAutoTrimsOldArtifactAndAllowsRun() throws Exception {
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setMaxSessionDiskBytes(100);
        properties.setMaxUserDiskBytes(0);
        WorkbenchArtifactService service = service(properties);

        Path sessionDir = tempDir.resolve("sessions/3");
        Path file = sessionDir.resolve("outputs/old.pdf");
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[200]);
        when(paths.sessionDir("admin", 3L)).thenReturn(sessionDir);
        when(artifactMapper.selectList(any())).thenReturn(List.of(
            artifact(6L, 3L, "outputs/old.pdf", new Date())));

        String error = service.checkQuota("admin", 3L);

        assertNull(error, "清理旧产物后应允许运行");
        assertFalse(Files.exists(file), "旧产物文件应被自动清理");
        verify(artifactMapper).deleteById(6L);
    }

    private WorkbenchArtifactService service(WorkbenchProperties properties) {
        return new WorkbenchArtifactService(artifactMapper, sessionMapper, agentMapper, sessionService, paths, properties);
    }

    private static AiAgentArtifact artifact(Long id, Long sessionId, String relPath, Date createTime) {
        AiAgentArtifact artifact = new AiAgentArtifact();
        artifact.setId(id);
        artifact.setSessionId(sessionId);
        artifact.setRelPath(relPath);
        artifact.setCreateTime(createTime);
        artifact.setName(relPath.substring(relPath.lastIndexOf('/') + 1));
        return artifact;
    }

    private static AiChatSession session(Long id, String userKey) {
        AiChatSession session = new AiChatSession();
        session.setId(id);
        session.setUserKey(userKey);
        return session;
    }
}
