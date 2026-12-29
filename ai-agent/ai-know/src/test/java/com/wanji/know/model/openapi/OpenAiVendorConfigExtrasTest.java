package com.wanji.know.model.openapi;

import cn.hutool.json.JSONObject;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OpenAiVendorConfigExtrasTest {

    @Test
    void ensureGlmThinkingEnabledInjectsWhenNotDisabled() {
        Map<String, Object> merged = new LinkedHashMap<>();
        OpenAiVendorConfigExtras.ensureGlmThinkingEnabled("glm-5.2", new JSONObject(), merged);
        assertTrue(merged.containsKey("thinking"));
        assertTrue(merged.containsKey("chat_template_kwargs"));
    }

    @Test
    void ensureGlmThinkingEnabledSkipsWhenExplicitlyDisabled() {
        JSONObject cfg = new JSONObject();
        cfg.set("thinking", new JSONObject().set("type", "disabled"));
        Map<String, Object> merged = OpenAiVendorConfigExtras.mergeForSpringAiExtraBody(cfg);
        OpenAiVendorConfigExtras.ensureGlmThinkingEnabled("glm-5.2", cfg, merged);
        assertEquals("disabled", ((Map<?, ?>) merged.get("thinking")).get("type"));
    }
}
