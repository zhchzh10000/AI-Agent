package com.wanji.know.chat;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AiChatServiceImpl.extractStreamReasoningDelta 累积/增量 SSE 差分逻辑。
 */
class ReasoningDeltaExtractTest {

    @Test
    void cumulativeReasoningYieldsSuffixOnly() throws Exception {
        AtomicReference<String> last = new AtomicReference<>("");
        assertEquals("hel", delta(Map.of("reasoning_content", "hel"), last));
        assertEquals("lo", delta(Map.of("reasoning_content", "hello"), last));
        assertNull(delta(Map.of("reasoning_content", "hello"), last));
    }

    @Test
    void incrementalReasoningConcatenates() throws Exception {
        AtomicReference<String> last = new AtomicReference<>("");
        assertEquals("a", delta(Map.of("reasoning", "a"), last));
        assertEquals("b", delta(Map.of("reasoning", "b"), last));
        assertEquals("ab", last.get());
    }

    private static String delta(Map<String, Object> md, AtomicReference<String> last) throws Exception {
        Method m = Class.forName("com.wanji.know.service.impl.AiChatServiceImpl")
                .getDeclaredMethod("extractStreamReasoningDelta", Map.class, AtomicReference.class);
        m.setAccessible(true);
        return (String) m.invoke(null, md, last);
    }
}
