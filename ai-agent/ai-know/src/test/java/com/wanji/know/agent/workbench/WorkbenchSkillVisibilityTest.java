package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.dto.workbench.WorkbenchSkillView;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkbenchSkillVisibilityTest {

    @TempDir
    Path tempDir;

    @Test
    void listSkillsOnlyReturnsPublicAndOwnPrivateSkills() throws Exception {
        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        WorkbenchPaths paths = mock(WorkbenchPaths.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        WorkbenchMcpService mcpService = mock(WorkbenchMcpService.class);

        AiWorkbenchSkill publicSkill = skill(1L, "docx", "BUILTIN", "PUBLIC", "", "APPROVED");
        AiWorkbenchSkill ownPrivate = skill(2L, "my-private", "IMPORTED", "PRIVATE", "alice", "NONE");
        AiWorkbenchSkill otherPrivate = skill(3L, "other-private", "IMPORTED", "PRIVATE", "bob", "NONE");

        when(adminGuard.isSuperAdmin("alice")).thenReturn(false);
        when(skillMapper.selectList(any())).thenReturn(List.of(publicSkill, ownPrivate, otherPrivate));
        when(skillMapper.selectById(any())).thenAnswer(invocation -> {
            Long id = invocation.getArgument(0);
            return List.of(publicSkill, ownPrivate, otherPrivate).stream()
                .filter(skill -> skill.getId().equals(id))
                .findFirst()
                .orElse(null);
        });
        when(skillMapper.selectCount(any())).thenReturn(0L);
        when(instanceMapper.selectOne(any())).thenReturn(null);
        when(instanceMapper.countVisibleEnabled(anyString())).thenReturn(0L);
        when(instanceMapper.updateById(any(AiWorkbenchSkillInstance.class))).thenReturn(1);
        AtomicLong nextInstanceId = new AtomicLong(1);
        doAnswer(invocation -> {
            AiWorkbenchSkillInstance instance = invocation.getArgument(0);
            instance.setId(nextInstanceId.getAndIncrement());
            return 1;
        }).when(instanceMapper).insert(any(AiWorkbenchSkillInstance.class));
        when(fileMapper.selectList(any())).thenReturn(List.of());
        when(paths.skillDir(anyString(), anyLong())).thenAnswer(invocation ->
            tempDir.resolve("skills/" + invocation.getArgument(1)));
        when(paths.ensureSkillDir(anyString(), anyLong())).thenAnswer(invocation ->
            tempDir.resolve("skills/" + invocation.getArgument(1)));
        when(paths.relativeToProfile(any())).thenReturn("skills/test");

        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, fileMapper, instanceMapper, paths, adminGuard,
            new WorkbenchProperties(), mcpService);

        List<WorkbenchSkillView> views = service.listSkills("alice");

        assertEquals(2, views.size(), "只应返回公开技能和本人私有技能");
        WorkbenchSkillView publicView = views.stream()
            .filter(view -> "docx".equals(view.getName()))
            .findFirst()
            .orElseThrow();
        assertFalse(publicView.isOwner());
        assertEquals("PUBLIC", publicView.getVisibility());
        assertFalse(publicView.isCanApplyPublish());
        assertFalse(publicView.isCanDelete());
        assertFalse(publicView.isCanOffline());

        WorkbenchSkillView privateView = views.stream()
            .filter(view -> "my-private".equals(view.getName()))
            .findFirst()
            .orElseThrow();
        assertTrue(privateView.isOwner());
        assertEquals("PRIVATE", privateView.getVisibility());
        assertTrue(privateView.isCanApplyPublish());
        assertTrue(privateView.isCanDelete());
        assertFalse(privateView.isCanOffline());
        assertFalse(privateView.isNameConflict());

        assertTrue(views.stream().noneMatch(view -> "other-private".equals(view.getName())),
            "他人私有技能不可见");
    }

    private static AiWorkbenchSkill skill(Long id, String name, String source,
            String visibility, String owner, String publishStatus) {
        AiWorkbenchSkill skill = new AiWorkbenchSkill();
        skill.setId(id);
        skill.setName(name);
        skill.setDisplayName(name);
        skill.setDescription("test");
        skill.setSource(source);
        skill.setVisibility(visibility);
        skill.setOwnerUserKey(owner);
        skill.setPublishStatus(publishStatus);
        skill.setStatus("active");
        skill.setDelFlag("0");
        skill.setProducesFiles(0);
        return skill;
    }
}
