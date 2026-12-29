package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkbenchExternalSkillMaterializeTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesExternalSkillIntoUserWorkspace() throws Exception {
        Path externalRoot = tempDir.resolve("external");
        Path skillDir = externalRoot.resolve("ppt-master");
        Files.createDirectories(skillDir.resolve("scripts"));
        Files.writeString(skillDir.resolve("SKILL.md"), """
            ---
            name: ppt-master
            description: 生成高质量可编辑 PPTX。
            metadata:
              version: "6.8.0"
            ---
            """);
        Files.writeString(skillDir.resolve("scripts/run.py"), "print('ok')\n");

        Path target = tempDir.resolve("users/admin/skills/1");

        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        WorkbenchPaths paths = mock(WorkbenchPaths.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        WorkbenchMcpService mcpService = mock(WorkbenchMcpService.class);

        AiWorkbenchSkill skill = new AiWorkbenchSkill();
        skill.setId(10L);
        skill.setName("ppt-master");
        skill.setDisplayName("ppt-master");
        skill.setDescription("生成高质量可编辑 PPTX。");
        skill.setSource("EXTERNAL");
        skill.setVisibility("PUBLIC");
        skill.setOwnerUserKey("");
        skill.setExternalPath(skillDir.toAbsolutePath().normalize().toString());
        skill.setProducesFiles(1);
        skill.setStatus("active");

        AiWorkbenchSkillInstance instance = new AiWorkbenchSkillInstance();
        instance.setId(1L);
        instance.setUserKey("admin");
        instance.setSkillId(10L);
        instance.setEnabled(1);
        instance.setStatus("active");

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setExternalSkillsDir(externalRoot.toString());

        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(instanceMapper.selectById(1L)).thenReturn(instance);
        when(skillMapper.selectById(10L)).thenReturn(skill);
        when(paths.skillDir("admin", 1L)).thenReturn(target);
        when(adminGuard.isSuperAdmin("admin")).thenReturn(false);

        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, fileMapper, instanceMapper, paths, adminGuard, properties, mcpService);

        List<WorkbenchSkillService.EnabledSkill> enabled = service.resolveEnabledSkills("admin", List.of(1L));

        assertEquals(1, enabled.size());
        assertEquals("ppt-master", enabled.get(0).name());
        assertEquals("生成高质量可编辑 PPTX。", enabled.get(0).description());
        assertTrue(Files.exists(target.resolve("SKILL.md")), "外部技能应物化到用户技能目录");
        assertTrue(Files.exists(target.resolve("scripts/run.py")));

        var detail = service.userDetail("admin", 1L);
        assertTrue(detail.getFileList().stream().anyMatch(file -> "/SKILL.md".equals(file.getPath())));
        assertTrue(detail.getFileList().stream().anyMatch(file -> "/scripts/run.py".equals(file.getPath())));
        var content = service.fileContent(10L, "/scripts/run.py");
        assertEquals("print('ok')\n", content.getContent());
        assertTrue(content.getSha256() != null && !content.getSha256().isBlank());
    }
}
