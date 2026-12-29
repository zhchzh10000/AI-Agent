package com.wanji.know.model;

import com.wanji.know.domain.AiModel;
import com.wanji.know.model.openapi.OpenAiVendorConfigExtras;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ChatModelPromptFactoryTest {

    @Test
    void vendorExtrasForGlmWithEmptyConfigEnablesThinking() {
        AiModel model = new AiModel();
        model.setModelName("glm-5.2");
        model.setConfig("");
        Map<String, Object> extras = ChatModelPromptFactory.vendorExtrasForModel(model);
        assertTrue(extras.containsKey("thinking"), "empty config should still enable thinking for glm");
        assertTrue(extras.containsKey("chat_template_kwargs"));
    }

    @Test
    void vendorExtrasRespectsExplicitDisable() {
        AiModel model = new AiModel();
        model.setModelName("glm-5.2");
        model.setConfig("{\"thinking\":{\"type\":\"disabled\"}}");
        Map<String, Object> extras = ChatModelPromptFactory.vendorExtrasForModel(model);
        assertEquals("disabled", ((Map<?, ?>) extras.get("thinking")).get("type"));
    }
}
