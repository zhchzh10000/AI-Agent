package com.wanji.know.model.jackson;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * vLLM 新版 Reasoning Outputs 在 SSE delta 中使用 {@code reasoning} 字段（旧版为 {@code reasoning_content}）。
 * Spring AI {@link org.springframework.ai.openai.api.OpenAiApi.ChatCompletionMessage} 仅映射后者，
 * 不补别名会导致思考 token 在反序列化阶段丢失，前端思考区无流式内容。
 */
public abstract class OpenAiChatCompletionMessageMixIn {

    @JsonProperty("reasoning_content")
    @JsonAlias("reasoning")
    abstract String reasoningContent();
}
