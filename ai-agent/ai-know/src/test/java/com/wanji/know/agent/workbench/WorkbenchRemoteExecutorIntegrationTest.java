package com.wanji.know.agent.workbench;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springaicommunity.agent.common.exec.ExecResult;
import org.springaicommunity.agent.common.exec.ExecSpec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 需要真实 agent-office-executor 的可选集成测试。
 *
 * <pre>
 * AI_EXECUTOR_TEST_URL=http://127.0.0.1:18090 \
 * AI_EXECUTOR_TEST_TOKEN=test-token \
 * mvn -pl ai-know -am -Dtest=WorkbenchRemoteExecutorIntegrationTest test
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "AI_EXECUTOR_TEST_URL", matches = ".+")
class WorkbenchRemoteExecutorIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void executesInRealExecutorAndReturnsWorkspaceAndSkill() throws Exception {
        Path sessionDir = tempDir.resolve("session");
        Files.createDirectories(sessionDir);
        Files.writeString(sessionDir.resolve("before.txt"), "before");

        Path skillDir = tempDir.resolve("skills/test-skill");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("hello.txt"), "hello-skill");

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setExecutorUrl(System.getenv("AI_EXECUTOR_TEST_URL"));
        properties.setExecutorToken(System.getenv().getOrDefault("AI_EXECUTOR_TEST_TOKEN", "test-token"));
        WorkbenchRemoteContext context = WorkbenchRemoteContext.create(properties, "admin", sessionDir,
            List.of(new WorkbenchSkillService.EnabledSkill(1L, 2L, "test-skill", "test-skill", "test",
                false, skillDir)));
        WorkbenchRemoteExecBackend backend = new WorkbenchRemoteExecBackend(properties, context);

        String command = "python -c \"from pathlib import Path; "
            + "print(Path('../../skills/test-skill/hello.txt').read_text()); "
            + "Path('after.txt').write_text('after')\"";
        ExecResult result = backend.run(ExecSpec.of(command));

        assertEquals(ExecResult.Status.COMPLETED, result.status(), result.stderr());
        assertEquals(0, result.exitCode());
        assertTrue(result.stdout().contains("hello-skill"), result.stdout());
        assertEquals("after", Files.readString(sessionDir.resolve("after.txt")));

        String secondCommand = "python -c \"from pathlib import Path; "
            + "print(Path('../../skills/test-skill/hello.txt').read_text()); "
            + "Path('second.txt').write_text('second')\"";
        ExecResult second = backend.run(ExecSpec.of(secondCommand));

        assertEquals(ExecResult.Status.COMPLETED, second.status(), second.stderr());
        assertTrue(second.stdout().contains("hello-skill"), second.stdout());
        assertEquals("second", Files.readString(sessionDir.resolve("second.txt")));
    }

    @Test
    void cancelsRealRemoteExecution() throws Exception {
        Path sessionDir = tempDir.resolve("session-cancel");
        Files.createDirectories(sessionDir);

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setExecutorUrl(System.getenv("AI_EXECUTOR_TEST_URL"));
        properties.setExecutorToken(System.getenv().getOrDefault("AI_EXECUTOR_TEST_TOKEN", "test-token"));
        WorkbenchRemoteContext context = WorkbenchRemoteContext.create(properties, "admin", sessionDir, List.of());
        WorkbenchRemoteExecBackend backend = new WorkbenchRemoteExecBackend(properties, context);

        CompletableFuture<ExecResult> future = CompletableFuture.supplyAsync(
            () -> backend.run(ExecSpec.of("python -c \"import time; time.sleep(30)\"")));
        Thread.sleep(1000);
        backend.cancelAll();

        ExecResult result = future.get(15, TimeUnit.SECONDS);
        assertEquals(ExecResult.Status.INTERRUPTED, result.status(), result.stderr());
    }
}
