package com.wanji.know.model.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.openai.api.OpenAiApi;

/**
 * 仅用于 OpenAI 兼容 HTTP 客户端（{@link OpenAiApi} 的 WebClient / RestClient）编解码，
 * 避免影响全局 Spring Boot ObjectMapper。
 */
public final class OpenAiSerializationCompat {

    private OpenAiSerializationCompat() {
    }

    /**
     * 用于 chat/completions 与 embeddings 共用的 OpenAiApi 客户端；
     * 仅对 {@link OpenAiApi.ChatCompletionRequest} 做了兼容处理。
     */
    public static ObjectMapper createOpenAiApiObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.addMixIn(OpenAiApi.ChatCompletionRequest.class, OpenAiChatCompletionRequestMixIn.class);
        mapper.addMixIn(OpenAiApi.ChatCompletionMessage.class, OpenAiChatCompletionMessageMixIn.class);
        return mapper;
    }
}
