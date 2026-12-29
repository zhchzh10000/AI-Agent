package com.wanji.know.util;

import com.wanji.know.domain.AiModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OpenAiApiEndpointTest {

    @Test
    void zhipuOfficialV4DoesNotAppendV1() {
        OpenAiApiEndpoint ep = OpenAiApiEndpoint.parse("https://open.bigmodel.cn/api/paas/v4");
        assertEquals("https://open.bigmodel.cn/api/paas/v4", ep.baseUrl());
        assertEquals("/chat/completions", ep.completionsPath());
        assertEquals("https://open.bigmodel.cn/api/paas/v4/chat/completions", ep.chatCompletionsUrl());
    }

    @Test
    void zhipuFullChatUrlIsKept() {
        OpenAiApiEndpoint ep = OpenAiApiEndpoint.parse(
                "https://open.bigmodel.cn/api/paas/v4/chat/completions/");
        assertEquals("https://open.bigmodel.cn/api/paas/v4/chat/completions", ep.chatCompletionsUrl());
    }

    @Test
    void openaiV1DoesNotDoubleV1() {
        OpenAiApiEndpoint ep = OpenAiApiEndpoint.parse("https://api.openai.com/v1");
        assertEquals("https://api.openai.com/v1/chat/completions", ep.chatCompletionsUrl());
    }

    @Test
    void hostWithoutVersionStillGetsV1() {
        OpenAiApiEndpoint ep = OpenAiApiEndpoint.parse("http://localhost:8080");
        assertEquals("/v1/chat/completions", ep.completionsPath());
        assertEquals("http://localhost:8080/v1/chat/completions", ep.chatCompletionsUrl());
    }

    @Test
    void resolveOpenAiChatCompletionsUrlDelegates() {
        AiModel m = new AiModel();
        m.setModelUrl("https://open.bigmodel.cn/api/paas/v4/");
        assertEquals("https://open.bigmodel.cn/api/paas/v4/chat/completions",
                OpenAiCompatSupport.resolveOpenAiChatCompletionsUrl(m));
    }
}
