package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillFile;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkbenchSkillDocxImportTest {

    @TempDir
    Path tempDir;

    @Test
    void importsDocxAsBinaryAndMaterializesOriginalBytes() throws Exception {
        byte[] docx = new byte[] {
            0x50, 0x4B, 0x03, 0x04, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
        };
        String skillMd = """
            ---
            name: ppt-master
            description: 测试技能包允许 docx
            produces-files: true
            ---

            # Test
            """;
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("ppt-master/SKILL.md", skillMd.getBytes(StandardCharsets.UTF_8));
        entries.put("ppt-master/templates/report.docx", docx);
        MockMultipartFile zip = new MockMultipartFile("file", "skill.zip", "application/zip", zip(entries));

        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        WorkbenchPaths paths = mock(WorkbenchPaths.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        WorkbenchMcpService mcpService = mock(WorkbenchMcpService.class);

        when(adminGuard.isSuperAdmin("admin")).thenReturn(true);
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.getSkill().setSuperAdminLocalImportEnabled(true);
        when(skillMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            AiWorkbenchSkill skill = invocation.getArgument(0);
            skill.setId(10L);
            return 1;
        }).when(skillMapper).insert((AiWorkbenchSkill) any());

        AiWorkbenchSkillInstance instance = new AiWorkbenchSkillInstance();
        instance.setId(1L);
        instance.setUserKey("admin");
        instance.setSkillId(10L);
        instance.setEnabled(1);
        instance.setStatus("active");
        when(instanceMapper.selectOne(any())).thenReturn(instance);
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance));

        Path skillDir = tempDir.resolve("skills/1");
        when(paths.ensureSkillDir("admin", 1L)).thenReturn(skillDir);

        List<AiWorkbenchSkillFile> savedFiles = new ArrayList<>();
        doAnswer(invocation -> {
            savedFiles.add(invocation.getArgument(0));
            return 1;
        }).when(fileMapper).insert((AiWorkbenchSkillFile) any());
        when(fileMapper.selectList(any())).thenAnswer(invocation -> new ArrayList<>(savedFiles));

        WorkbenchSkillService service = new WorkbenchSkillService(
            skillMapper, fileMapper, instanceMapper, paths, adminGuard, properties, mcpService);

        assertEquals(10L, service.importSkill("admin", zip));

        AiWorkbenchSkillFile docxFile = savedFiles.stream()
            .filter(file -> file.getFilePath().endsWith(".docx"))
            .findFirst()
            .orElseThrow();
        assertNotNull(docxFile.getFileData());
        assertArrayEquals(docx, docxFile.getFileData());

        Path materialized = skillDir.resolve("templates/report.docx");
        assertArrayEquals(docx, Files.readAllBytes(materialized));
    }

    private static byte[] zip(Map<String, byte[]> entries) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
