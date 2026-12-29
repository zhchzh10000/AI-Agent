package com.wanji.know.model;

import cn.hutool.json.JSONObject;
import com.wanji.know.util.OpenAiApiEndpoint;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Service;

/**
 * vLLM 图生文模型工厂。vLLM 暴露 OpenAI 兼容 API，可复用 OpenAiChatModel 调用视觉模型。
 */
@Service("vllm-image2text")
public class VllmImage2TextModelFactory extends AbstractModelFactory {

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

            if (jsonObject.get(FREQUENCYPENALTY) != null) {
                builder.frequencyPenalty(jsonObject.getDouble(FREQUENCYPENALTY));
            }

            if (jsonObject.get(PRESENCEPENALTY) != null) {
                builder.presencePenalty(jsonObject.getDouble(PRESENCEPENALTY));
            }
        }

        return OpenAiChatModel.builder().openAiApi(getOpenAiApi()).defaultOptions(builder.build()).build();
    }

    protected OpenAiApi getOpenAiApi() {
        OpenAiApi.Builder b = OpenAiApi.builder()
                .apiKey(getApiKey())
                // vLLM 视觉请求若无读超时，模型挂起时会永久阻塞，占死 OCR 并发信号量 → 文档处理全线死锁。
                // 复用可配置的 http-read-timeout-seconds（默认 300s）快速失败、释放并发许可。
                .restClientBuilder(timedRestClientBuilder());
        OpenAiApiEndpoint.applyTo(b, getApiUrl());
        return b.build();
    }
}
