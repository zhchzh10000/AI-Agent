package com.wanji.know.model;

import cn.hutool.json.JSONObject;
import com.wanji.know.util.OpenAiApiEndpoint;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Service;

@Service("openai-image2text")
public class OpenAiImage2TextModelFactory extends AbstractModelFactory {
    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        OpenAiChatOptions.Builder builder = OpenAiChatOptions.builder().model(createModel.getModelName());

        if (jsonObject != null) {
            if (jsonObject.get(TEMPERATURE) != null) {
                builder.temperature(jsonObject.getDouble(TEMPERATURE));
            }
            if (jsonObject.get(TOPP) != null) {
                builder.topP(jsonObject.getDouble(TOPP));
            }
            if (jsonObject.get(MAXTOKENS) != null) {
                builder.maxTokens(jsonObject.getInt(MAXTOKENS));
            }
        }

        return OpenAiChatModel.builder().openAiApi(getOpenAiApi()).defaultOptions(builder.build()).build();
    }

    protected OpenAiApi getOpenAiApi() {
        OpenAiApi.Builder b = OpenAiApi.builder()
                .apiKey(getApiKey())
                // 视觉请求若无读超时，模型挂起会永久阻塞，占死 OCR 并发信号量 → 文档处理死锁。
                // 复用可配置 http-read-timeout-seconds 快速失败、释放并发许可。
                .restClientBuilder(timedRestClientBuilder());
        OpenAiApiEndpoint.applyTo(b, getApiUrl());
        return b.build();
    }
}
