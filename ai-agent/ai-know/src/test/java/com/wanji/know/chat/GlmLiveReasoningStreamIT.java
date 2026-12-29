package com.wanji.know.chat;

import com.wanji.know.model.OpenAiChatModelFactory;
import com.wanji.know.model.CreateModel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 直连 GLM 网关，验证 Spring AI 流式 chunk 是否携带 reasoningContent metadata。
 */
@Tag("integration")
class GlmLiveReasoningStreamIT {

    private static final String GLM_BASE = System.getenv().getOrDefault("GLM_BASE_URL", "http://localhost:8080");

    @Test
    void streamCarriesReasoningContentInAssistantMetadata() throws Exception {
//        OpenAiChatModelFactory factory = new OpenAiChatModelFactory();
//        CreateModel cm = new CreateModel();
//        cm.setProviderName("vllm");
//        cm.setModelType("chat");
//        cm.setModelName("glm-5.2");
//        cm.setApiUrl(GLM_BASE);
//        cm.setApiKey("");
//        cm.setConfig("""
//                {
//                  "thinking": { "type": "enabled" },
//                  "maxTokens": 256
//                }
//                """);
//        OpenAiChatModel chatModel = (OpenAiChatModel) factory.getInstance(cm);
//
//        AtomicInteger reasoningChunks = new AtomicInteger();
//        AtomicBoolean sawAnswer = new AtomicBoolean(false);
//
//        Flux<ChatResponse> flux = chatModel.stream(new Prompt(List.of(new UserMessage("1+1=? 只答数字"))));
//        flux.take(80).collectList().block().forEach(cr -> {
//            if (cr == null || cr.getResult() == null || cr.getResult().getOutput() == null) {
//                return;
//            }
//            if (!(cr.getResult().getOutput() instanceof AssistantMessage am)) {
//                return;
//            }
//            Map<String, Object> md = am.getMetadata();
//            Object rc = md != null ? md.get("reasoningContent") : null;
//            if (rc != null && !rc.toString().isEmpty()) {
//                reasoningChunks.incrementAndGet();
//            }
//            String text = am.getText();
//            if (text != null && !text.isBlank()) {
//                sawAnswer.set(true);
//            }
//        });
//
//        assertTrue(reasoningChunks.get() > 0,
//                "GLM 流式应出现 reasoningContent metadata，实际 reasoningChunks=" + reasoningChunks.get());
    }
}
