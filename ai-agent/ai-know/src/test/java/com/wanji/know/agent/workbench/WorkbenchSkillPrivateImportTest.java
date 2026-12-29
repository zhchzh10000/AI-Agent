package com.wanji.know.agent.workbench;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillFile;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkbenchSkillPrivateImportTest {

    @TempDir
    Path tempDir;

    @Test
    void importCreatesPrivateSkillOwnedByUploader() throws Exception {
        Fixture fixture = fixture(true);
        MockMultipartFile zip = zip("private-import-test");

        assertEquals(10L, fixture.service.importSkill("admin", zip));

        ArgumentCaptor<AiWorkbenchSkill> captor = ArgumentCaptor.forClass(AiWorkbenchSkill.class);
        verify(fixture.skillMapper).insert(captor.capture());
        AiWorkbenchSkill saved = captor.getValue();
        assertEquals("private-import-test", saved.getName());
        assertEquals("IMPORTED", saved.getSource());
        assertEquals("PRIVATE", saved.getVisibility());
        assertEquals("admin", saved.getOwnerUserKey());
        assertEquals("NONE", saved.getPublishStatus());
    }

    @Test
    void importIsRejectedWhenLocalExecutorIsNotAllowed() throws Exception {
        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        when(adminGuard.isSuperAdmin("admin")).thenReturn(true);
        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, fileMapper, instanceMapper, mock(WorkbenchPaths.class),
            adminGuard, new WorkbenchProperties(), mock(WorkbenchMcpService.class));
        MockMultipartFile zip = zip("private-import-rejected");

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.importSkill("admin", zip));
        assertEquals(true, exception.getMessage().contains("不允许上传技能"));
    }

    @Test
    void deleteOwnSkillRemovesDatabaseRowsAndWorkspace() throws Exception {
        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        WorkbenchPaths paths = mock(WorkbenchPaths.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        WorkbenchMcpService mcpService = mock(WorkbenchMcpService.class);

        AiWorkbenchSkillInstance instance = new AiWorkbenchSkillInstance();
        instance.setId(1L);
        instance.setUserKey("alice");
        instance.setSkillId(10L);
        instance.setStatus("active");
        when(instanceMapper.selectById(1L)).thenReturn(instance);

        AiWorkbenchSkill skill = new AiWorkbenchSkill();
        skill.setId(10L);
        skill.setName("private-delete");
        skill.setVisibility("PRIVATE");
        skill.setOwnerUserKey("alice");
        skill.setStatus("active");
        skill.setPublishStatus("NONE");
        skill.setScopeKey("alice");
        when(skillMapper.selectById(10L)).thenReturn(skill);

        Path dir = tempDir.resolve("skills/1");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("SKILL.md"), "hello");
        when(paths.skillDir("alice", 1L)).thenReturn(dir);

        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, fileMapper, instanceMapper, paths, adminGuard,
            new WorkbenchProperties(), mcpService);

        service.deleteOwnSkill("alice", 1L);

        assertFalse(Files.exists(dir), "删除私有技能应清理物化目录");
        verify(instanceMapper).hardDeleteBySkillId(10L);
        verify(skillMapper).hardDeleteById(10L);
        verify(skillMapper).purgeDeletedByScopeName("alice", "private-delete");
    }

    @Test
    void importRejectsWhenPrivateQuotaExceeded() throws Exception {
        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        when(adminGuard.isSuperAdmin("admin")).thenReturn(true);
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.getSkill().setSuperAdminLocalImportEnabled(true);
        properties.getSkill().setMaxPrivateSkillsPerUser(1);
        when(skillMapper.selectOne(any())).thenReturn(null);
        when(skillMapper.selectCount(any())).thenReturn(0L);
        when(skillMapper.countPrivateByOwner("admin")).thenReturn(1L);

        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, fileMapper, instanceMapper, mock(WorkbenchPaths.class),
            adminGuard, properties, mock(WorkbenchMcpService.class));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.importSkill("admin", zip("quota-test")));
        assertEquals(true, exception.getMessage().contains("数量已达上限"));
    }

    @Test
    void setEnabledRejectsPrivateSkillWhenPublicNameExists() {
        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        AiWorkbenchSkillInstance instance = new AiWorkbenchSkillInstance();
        instance.setId(1L);
        instance.setUserKey("alice");
        instance.setSkillId(10L);
        instance.setStatus("active");
        when(instanceMapper.selectById(1L)).thenReturn(instance);
        AiWorkbenchSkill skill = new AiWorkbenchSkill();
        skill.setId(10L);
        skill.setName("conflict");
        skill.setVisibility("PRIVATE");
        skill.setOwnerUserKey("alice");
        skill.setStatus("active");
        when(skillMapper.selectById(10L)).thenReturn(skill);
        when(skillMapper.selectCount(any())).thenReturn(1L);

        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, mock(AiWorkbenchSkillFileMapper.class), instanceMapper,
            mock(WorkbenchPaths.class), mock(WorkbenchAdminGuard.class),
            new WorkbenchProperties(), mock(WorkbenchMcpService.class));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.setEnabled(1L, true, "alice"));
        assertEquals(true, exception.getMessage().contains("同名公开技能"));
    }

    private Fixture fixture(boolean allowLocalImport) throws Exception {
        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        WorkbenchPaths paths = mock(WorkbenchPaths.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        WorkbenchMcpService mcpService = mock(WorkbenchMcpService.class);

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.getSkill().setSuperAdminLocalImportEnabled(allowLocalImport);
        when(adminGuard.isSuperAdmin("admin")).thenReturn(true);
        when(skillMapper.selectOne(any())).thenReturn(null);
        when(skillMapper.selectCount(any())).thenReturn(0L);
        when(skillMapper.countPrivateByOwner("admin")).thenReturn(0L);
        when(skillMapper.sumPrivateBytesByOwner("admin")).thenReturn(0L);
        doAnswer(invocation -> {
            AiWorkbenchSkill skill = invocation.getArgument(0);
            skill.setId(10L);
            return 1;
        }).when(skillMapper).insert(any(AiWorkbenchSkill.class));

        AiWorkbenchSkillInstance instance = new AiWorkbenchSkillInstance();
        instance.setId(1L);
        instance.setUserKey("admin");
        instance.setSkillId(10L);
        instance.setEnabled(1);
        instance.setStatus("active");
        when(instanceMapper.selectOne(any())).thenReturn(instance);
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));
        when(paths.ensureSkillDir(anyString(), anyLong())).thenAnswer(invocation ->
            tempDir.resolve("skills/" + invocation.getArgument(1)));

        List<AiWorkbenchSkillFile> savedFiles = new ArrayList<>();
        doAnswer(invocation -> {
            savedFiles.add(invocation.getArgument(0));
            return 1;
        }).when(fileMapper).insert(any(AiWorkbenchSkillFile.class));
        when(fileMapper.selectList(any())).thenAnswer(invocation -> new ArrayList<>(savedFiles));

        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, fileMapper, instanceMapper, paths, adminGuard, properties, mcpService);
        return new Fixture(service, skillMapper);
    }

    private static MockMultipartFile zip(String name) throws Exception {
        String skillMd = """
            ---
            name: %s
            description: 私有导入测试技能
            produces-files: false
            ---

            # Test
            """.formatted(name);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put(name + "/SKILL.md", skillMd.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return new MockMultipartFile("file", "skill.zip", "application/zip", out.toByteArray());
    }

    private record Fixture(WorkbenchSkillService service, AiWorkbenchSkillMapper skillMapper) {
    }
}
