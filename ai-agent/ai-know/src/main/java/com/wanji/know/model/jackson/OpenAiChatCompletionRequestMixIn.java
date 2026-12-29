package com.wanji.know.model.jackson;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Spring AI 1.1.x 中 ChatCompletionRequest 的 compact 构造会把 extraBody 设为空的 HashMap，
 * Jackson 会序列化出 "extra_body": {}，部分 OpenAI 兼容网关会直接 400。
 * <p>
 * 对空 Map 不序列化，与 Postman 最小请求体行为一致。
 */
public abstract class OpenAiChatCompletionRequestMixIn {

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    abstract Map<String, Object> extraBody();
}
