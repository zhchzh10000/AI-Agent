package com.wanji.know.agent.workbench;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchRunHandleTest {

    @Test
    void assignsIncreasingSequenceAndReplaysAfterSeq() {
        WorkbenchRunHandle handle = new WorkbenchRunHandle("run-1", 1L, "admin");

        long first = handle.appendEvent("start", "{\"runId\":\"run-1\"}");
        long second = handle.appendEvent("tool_step", "{\"toolName\":\"bash\"}");
        long third = handle.appendEvent("complete", "{\"elapsedMs\":1234}");

        assertEquals(1L, first);
        assertEquals(2L, second);
        assertEquals(3L, third);

        List<WorkbenchRunHandle.RunEvent> replay = handle.eventsAfter(1L);
        assertEquals(2, replay.size());
        assertEquals("tool_step", replay.get(0).eventType());
        assertEquals("complete", replay.get(1).eventType());
        assertEquals(3L, replay.get(1).seq());
    }

    @Test
    void persistsDraftOnIntervalOrCharThreshold() {
        WorkbenchRunHandle handle = new WorkbenchRunHandle("run-2", 1L, "admin");
        handle.assistantMessageId(10L);
        handle.markDraftPersisted(1_000L);

        assertTrue(!handle.shouldPersistDraft(1_100L, 1_000L, 200));
        handle.content().append("x".repeat(200));
        assertTrue(handle.shouldPersistDraft(1_100L, 1_000L, 200));
        assertTrue(handle.shouldPersistDraft(2_000L, 1_000L, 200));
    }
}
