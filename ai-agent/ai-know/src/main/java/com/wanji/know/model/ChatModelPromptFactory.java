package com.wanji.know.model;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.domain.AiModel;
import com.wanji.know.model.openapi.OpenAiVendorConfigExtras;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按模型库 config 为单次 Prompt 注入 vendor extraBody（含 GLM thinking），
 * 避免仅依赖工厂 defaultOptions 且 config 为空/cache 未刷新时上游不返回 reasoning。
 */
public final class ChatModelPromptFactory {

    private ChatModelPromptFactory() {
    }

    public static Prompt buildPrompt(List<Message> messages, AiModel model) {
        if (messages == null) {
            return new Prompt(List.of());
        }
        Map<String, Object> vendorExtras = vendorExtrasForModel(model);
        if (vendorExtras.isEmpty()) {
            return new Prompt(messages);
        }
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .extraBody(vendorExtras)
                .build();
        return Prompt.builder()
                .messages(messages)
                .chatOptions(options)
                .build();
    }

    public static Map<String, Object> vendorExtrasForModel(AiModel model) {
        if (model == null) {
            return Map.of();
        }
        JSONObject cfg = StrUtil.isNotBlank(model.getConfig()) ? JSONUtil.parseObj(model.getConfig()) : null;
        Map<String, Object> vendorExtras = new LinkedHashMap<>(
                OpenAiVendorConfigExtras.mergeForSpringAiExtraBody(cfg));
        OpenAiVendorConfigExtras.ensureGlmThinkingEnabled(model.getModelName(), cfg, vendorExtras);
        return vendorExtras;
    }
}
