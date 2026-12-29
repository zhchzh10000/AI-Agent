package com.wanji.know.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.know.model.jackson.OpenAiSerializationCompat;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.api.OpenAiApi;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 用真实 vLLM SSE 原文，验证经 MixIn ObjectMapper 反序列化后 reasoningContent 是否非空。
 * 不联网，直接喂 curl 抓到的 delta.reasoning 原文。
 */
class GlmReasoningSseParseTest {

    @Test
    void deltaReasoningPopulatesReasoningContent() throws Exception {
        ObjectMapper om = OpenAiSerializationCompat.createOpenAiApiObjectMapper();
        // 取自真实 vLLM SSE：delta.reasoning="1"
        String json = """
                {"id":"chatcmpl-x","object":"chat.completion.chunk","created":1,"model":"glm-5.2",
                 "choices":[{"index":0,"delta":{"reasoning":"分析请求"},"logprobs":null,"finish_reason":null}]}
                """;
        OpenAiApi.ChatCompletionChunk chunk = om.readValue(json, OpenAiApi.ChatCompletionChunk.class);
        String rc = chunk.choices().get(0).delta().reasoningContent();
        System.out.println("[ParseTest] reasoningContent = [" + rc + "]");
        assertNotNull(rc, "reasoningContent 不应为 null");
        assertFalse(rc.isEmpty(), "reasoningContent 不应为空");
        assertEquals("分析请求", rc);
    }
}
