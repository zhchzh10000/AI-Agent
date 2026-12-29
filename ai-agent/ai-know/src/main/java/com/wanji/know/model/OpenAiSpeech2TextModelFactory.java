package com.wanji.know.model;

import cn.hutool.json.JSONObject;
import com.wanji.know.model.speech.OpenAiCompatibleSpeechToTextModel;
import org.springframework.stereotype.Service;

/**
 * OpenAI 兼容语音转写（模型管理 {@code provider_name=openai}, {@code model_type=speech2text}）。
 */
@Service("openai-speech2text")
public class OpenAiSpeech2TextModelFactory extends AbstractModelFactory {

    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        String language = null;
        if (jsonObject != null) {
            language = jsonObject.getStr("language");
            if (language == null) {
                language = jsonObject.getStr("lang");
            }
        }
        return new OpenAiCompatibleSpeechToTextModel(getApiKey(), getApiUrl(), getModelName(), language);
    }
}
