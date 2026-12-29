package com.wanji.know.agent.workbench;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkbenchToolCallGuardTest {

    @Test
    void rejectsWhenSingleToolLimitExceeded() {
        ToolCallback callback = callback("Bash");
        List<Map<String, String>> events = new ArrayList<>();
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            2, 10, 10, "run-1", 1L, mock(WorkbenchRunAuditService.class), events::add);

        ToolCallback guarded = guard.wrap(List.of(callback)).get(0);
        assertEquals("ok", guarded.call("a"));
        assertEquals("ok", guarded.call("b"));
        String rejection = guarded.call("c");

        assertTrue(rejection.contains("单轮上限"), rejection);
        verify(callback, times(2)).call(anyString());
        assertEquals(3, guard.totalCalls());
    }

    @Test
    void rejectsWhenTotalLimitExceeded() {
        ToolCallback callback = callback("Bash");
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            10, 2, 10, "run-2", 1L, mock(WorkbenchRunAuditService.class), event -> { });

        ToolCallback guarded = guard.wrap(List.of(callback)).get(0);
        assertEquals("ok", guarded.call("a"));
        assertEquals("ok", guarded.call("b"));
        String rejection = guarded.call("c");

        assertTrue(rejection.contains("总上限"), rejection);
        verify(callback, times(2)).call(anyString());
    }

    @Test
    void rejectsWhenIdenticalCallLimitExceeded() {
        ToolCallback callback = callback("Bash");
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            10, 10, 2, "run-3", 1L, mock(WorkbenchRunAuditService.class), event -> { });

        ToolCallback guarded = guard.wrap(List.of(callback)).get(0);
        assertEquals("ok", guarded.call("same-input"));
        assertEquals("ok", guarded.call("same-input"));
        String rejection = guarded.call("same-input");

        assertTrue(rejection.contains("相同工具与参数"), rejection);
        verify(callback, times(2)).call(anyString());
    }

    @Test
    void emitsRunningAndFinishedStepEvents() {
        ToolCallback callback = callback("Bash");
        List<Map<String, String>> events = new ArrayList<>();
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            10, 10, 10, "run-4", 1L, mock(WorkbenchRunAuditService.class), events::add);

        guard.wrap(List.of(callback)).get(0).call("echo ok");

        assertEquals(2, events.size());
        assertTrue(events.get(0).get("data").contains("\"status\":\"RUNNING\""));
        assertTrue(events.get(1).get("data").contains("\"status\":\"DONE\""));
    }

    @Test
    void truncatesAndPersistsFullOutput(@TempDir Path sessionDir) throws Exception {
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.getToolOutput().setMaxCharsPerResult(20);
        properties.getToolOutput().setKeepHeadChars(5);
        properties.getToolOutput().setKeepTailChars(5);
        properties.getToolOutput().setMaxCharsPerRun(1000);

        ToolCallback callback = callback("Bash", "x".repeat(100));
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            10, 10, 10, "run-truncate", 1L, mock(WorkbenchRunAuditService.class),
            event -> { }, properties, sessionDir, Long.MAX_VALUE);

        String result = guard.wrap(List.of(callback)).get(0).call("echo");

        assertTrue(result.length() < 300, result);
        assertTrue(result.contains("已截断"), result);
        assertTrue(result.contains("完整输出"), result);
        assertTrue(Files.exists(sessionDir.resolve(".tool_cache").resolve("run-truncate")), result);
    }

    @Test
    void rejectsAfterRunDeadline() {
        ToolCallback callback = callback("Bash");
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            10, 10, 10, "run-deadline", 1L, mock(WorkbenchRunAuditService.class),
            event -> { }, new WorkbenchProperties(), null, System.currentTimeMillis() - 1);

        String rejection = guard.wrap(List.of(callback)).get(0).call("echo");

        assertTrue(rejection.contains("接近最大时长"), rejection);
        verify(callback, times(0)).call(anyString());
    }

    @Test
    void limitsAnalyzeImageCallsPerRun() {
        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setMaxAnalyzeImagePerRun(1);
        ToolCallback callback = callback("analyze_image");
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            10, 10, 10, "run-image", 1L, mock(WorkbenchRunAuditService.class),
            event -> { }, properties, null, Long.MAX_VALUE);

        ToolCallback guarded = guard.wrap(List.of(callback)).get(0);
        assertEquals("ok", guarded.call("a"));
        String rejection = guarded.call("b");

        assertTrue(rejection.contains("图片识别调用次数"), rejection);
        verify(callback, times(1)).call(anyString());
    }

    @Test
    void truncateNeverExceedsLimit() {
        assertEquals(200, WorkbenchToolCallGuard.truncate("x".repeat(200), 200).length());
        String truncated = WorkbenchToolCallGuard.truncate("x".repeat(201), 200);
        assertEquals(200, truncated.length());
        assertTrue(truncated.endsWith("..."));
        assertEquals("", WorkbenchToolCallGuard.truncate(null, 200));
    }

    @Test
    void softDegradesInsteadOfRejectingWhenRunBudgetReached(@TempDir Path sessionDir) {
        WorkbenchProperties properties = new WorkbenchProperties();
        WorkbenchModelConfig.ToolOutput budget = new WorkbenchModelConfig.ToolOutput(
            100, 20, 10, 1_000L, 0.10, 0.30, 0.10, 50, 0.01);
        ToolCallback callback = callback("Bash", "x".repeat(100));
        WorkbenchToolCallGuard guard = new WorkbenchToolCallGuard(
            10, 10, 10, "run-soft", 1L, mock(WorkbenchRunAuditService.class),
            event -> { }, properties, sessionDir, Long.MAX_VALUE, null, 100_000, budget);

        ToolCallback guarded = guard.wrap(List.of(callback)).get(0);
        String first = guarded.call("echo-1");
        String second = guarded.call("echo-2");
        String third = guarded.call("echo-3");

        assertTrue(first.length() <= 100, first);
        assertTrue(second.contains("已截断"), second);
        assertTrue(third.contains("完整输出"), third);
        assertTrue(!second.contains("预算已用尽"), second);
        verify(callback, times(3)).call(anyString());
    }

    private static ToolCallback callback(String toolName) {
        return callback(toolName, "ok");
    }

    private static ToolCallback callback(String toolName, String result) {
        ToolDefinition definition = mock(ToolDefinition.class);
        when(definition.name()).thenReturn(toolName);
        ToolCallback callback = mock(ToolCallback.class);
        when(callback.getToolDefinition()).thenReturn(definition);
        when(callback.call(anyString())).thenReturn(result);
        when(callback.call(anyString(), org.mockito.ArgumentMatchers.any(ToolContext.class))).thenReturn(result);
        return callback;
    }
}
