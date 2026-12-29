package com.wanji.know.agent.workbench;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchRuntimeSupportTest {

    @Test
    void auditTruncateHandlesBoundaryAndMultibyte() {
        assertEquals(2000, WorkbenchRunAuditService.truncate("x".repeat(2000), 2000).length());

        String truncated = WorkbenchRunAuditService.truncate("x".repeat(2001), 2000);
        assertEquals(2000, truncated.length(), "截断后总长度不能超过列上限");
        assertTrue(truncated.endsWith("..."));

        String chinese = WorkbenchRunAuditService.truncate("中".repeat(2001), 2000);
        assertEquals(2000, chinese.length());
        assertTrue(chinese.endsWith("..."));

        assertNull(WorkbenchRunAuditService.truncate(null, 2000));
    }

    @Test
    void minimalEnvUsesSessionTempDirectory(@TempDir Path sessionDir) throws Exception {
        Map<String, String> env = WorkbenchStreamService.minimalEnv(sessionDir);

        Path tmp = sessionDir.resolve("tmp");
        assertTrue(Files.isDirectory(tmp), "应创建会话内 tmp 目录");
        assertEquals(tmp.toString(), env.get("TMPDIR"));
        assertEquals(tmp.toString(), env.get("TMP"));
        assertEquals(tmp.toString(), env.get("TEMP"));
        assertEquals(sessionDir.toString(), env.get("HOME"));
        assertEquals("utf-8", env.get("PYTHONIOENCODING"));
    }
}
