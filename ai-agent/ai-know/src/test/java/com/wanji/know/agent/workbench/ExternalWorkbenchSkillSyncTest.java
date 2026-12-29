package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExternalWorkbenchSkillSyncTest {

    @TempDir
    Path tempDir;

    @Test
    void registersExternalSkillFromDirectory() throws Exception {
        Path skillDir = tempDir.resolve("ppt-master");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
            ---
            name: ppt-master
            description: >
              AI-driven presentation workflow for generating editable PPTX decks
              and slides. Use for presentation and slide deck requests.
            metadata:
              version: "6.8.0"
            ---

            # PPT Master
            """);

        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        when(skillMapper.selectOne(any())).thenReturn(null);
        when(skillMapper.selectList(any())).thenReturn(java.util.List.of());

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setExternalSkillsDir(tempDir.toString());
        ExternalWorkbenchSkillSync sync = new ExternalWorkbenchSkillSync(skillMapper, fileMapper, properties);

        assertEquals(1, sync.sync());

        ArgumentCaptor<AiWorkbenchSkill> captor = ArgumentCaptor.forClass(AiWorkbenchSkill.class);
        verify(skillMapper).insert(captor.capture());
        AiWorkbenchSkill saved = captor.getValue();
        assertEquals("ppt-master", saved.getName());
        assertEquals("EXTERNAL", saved.getSource());
        assertEquals("6.8.0", saved.getVersion());
        assertEquals(1, saved.getProducesFiles());
        assertEquals(skillDir.toAbsolutePath().normalize().toString(), saved.getExternalPath());
        assertNotNull(saved.getDescription());
        assertEquals(true, saved.getDescription().contains("editable PPTX"));
        assertEquals(false, saved.getDescription().contains(">"));
    }
}
