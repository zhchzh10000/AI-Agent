package com.wanji.know.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.know.model.jackson.OpenAiSerializationCompat;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.api.OpenAiApi;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 GLM SSE chunk 中 delta.reasoning 能反序列化为 reasoningContent。
 */
class GlmReasoningDeserTest {

    @Test
    void glmDeltaReasoningMapsToReasoningContent() throws Exception {
        ObjectMapper om = OpenAiSerializationCompat.createOpenAiApiObjectMapper();
        String json = """
                {
                  "id": "chatcmpl-test",
                  "object": "chat.completion.chunk",
                  "created": 1,
                  "model": "glm-5.2",
                  "choices": [{
                    "index": 0,
                    "delta": {"reasoning": "分析请求"},
                    "finish_reason": null
                  }]
                }
                """;
        OpenAiApi.ChatCompletionChunk chunk = om.readValue(json, OpenAiApi.ChatCompletionChunk.class);
        String rc = chunk.choices().get(0).delta().reasoningContent();
        assertEquals("分析请求", rc);
    }
}
