package com.wanji.know.model;

import cn.hutool.json.JSONObject;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.know.model.jackson.OpenAiSerializationCompat;
import com.wanji.know.agent.workbench.ContextCompactionToolCallingManager;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.model.openapi.OpenAiVendorConfigExtras;
import com.wanji.know.util.OpenAiApiEndpoint;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.http.codec.json.Jackson2JsonDecoder;
import org.springframework.http.codec.json.Jackson2JsonEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.Map;

/**
 * open ai
 */
@Service("openai-chat")
public class OpenAiChatModelFactory extends AbstractModelFactory {
    private static final Logger log = LoggerFactory.getLogger(OpenAiChatModelFactory.class);

    @Autowired(required = false)
    private WorkbenchProperties workbenchProperties;

    @Autowired(required = false)
    private ContextCompactionToolCallingManager contextCompactionToolCallingManager;

    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        String rawModelName = createModel.getModelName();
        OpenAiChatOptions.Builder builder = OpenAiChatOptions.builder().model(rawModelName);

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

        Map<String, Object> vendorExtras = OpenAiVendorConfigExtras.mergeForSpringAiExtraBody(jsonObject);
        OpenAiVendorConfigExtras.ensureGlmThinkingEnabled(rawModelName, jsonObject, vendorExtras);
        if (!vendorExtras.isEmpty()) {
            builder.extraBody(vendorExtras);
        }

        OpenAiChatOptions options = builder.build();
        boolean visionCaller = jsonObject != null && Boolean.TRUE.equals(jsonObject.getBool("__visionCaller"));
        OpenAiApi api = visionCaller ? getVisionOpenAiApi() : getOpenAiApi();
        log.info(
                "初始化 OpenAI 对话模型: apiUrl={}, modelRaw={}, model={}, temperature={}, topP={}, maxTokens={}, frequencyPenalty={}, presencePenalty={}, vendorExtraKeys={}",
                StringUtils.defaultIfBlank(getApiUrl(), "https://api.openai.com"),
                rawModelName,
                options.getModel(),
                options.getTemperature(),
                options.getTopP(),
                options.getMaxTokens(),
                options.getFrequencyPenalty(),
                options.getPresencePenalty(),
                options.getExtraBody() != null && !options.getExtraBody().isEmpty()
                        ? options.getExtraBody().keySet().toString()
                        : "[]");
        OpenAiChatModel.Builder modelBuilder = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options);
        if (contextCompactionToolCallingManager != null) {
            modelBuilder.toolCallingManager(contextCompactionToolCallingManager);
        }
        if (visionCaller) {
            int attempts = workbenchProperties == null ? 1
                    : Math.max(1, workbenchProperties.getVisionMaxAttempts());
            modelBuilder.retryTemplate(RetryTemplate.builder()
                    .maxAttempts(attempts)
                    .noBackoff()
                    .build());
        }
        return modelBuilder.build();
    }

    protected OpenAiApi getOpenAiApi() {
        return buildOpenAiApi(30, 110);
    }

    protected OpenAiApi getVisionOpenAiApi() {
        int readTimeout = workbenchProperties == null ? 90
                : Math.max(1, workbenchProperties.getVisionResponseTimeoutSeconds());
        return buildOpenAiApi(10, readTimeout);
    }

    private OpenAiApi buildOpenAiApi(int connectSeconds, int responseSeconds) {
        ObjectMapper om = OpenAiSerializationCompat.createOpenAiApiObjectMapper();
        Jackson2JsonEncoder encoder = new Jackson2JsonEncoder(om);
        Jackson2JsonDecoder decoder = new Jackson2JsonDecoder(om);
        WebClient.Builder webClientBuilder = WebClient.builder().codecs(configurer -> {
            configurer.defaultCodecs().jackson2JsonEncoder(encoder);
            configurer.defaultCodecs().jackson2JsonDecoder(decoder);
        });
        // 非流式 call() 走 RestClient(HttpClient5)，默认无 read timeout：模型端点慢/挂起时会一直阻塞，
        // 叠加 Spring AI RetryTemplate 自动重试（默认3次），单次失败被拖到数分钟，撑爆压缩等同步调用的前端超时。
        // 这里给连接/读取设上限：读 110s 容纳 GLM 摘要生成（长文档摘要常 30~90s）；与上层附件摘要外层超时
        // 120s 配合，单次调用能在预算内真正返回而非 60s 就超时回退、白等。重试最坏 110s×3=330s，
        // 由 compactSession 的 historyTimeoutSec=300 + 附件并发等待(总120s)在外层兜住。
        org.apache.hc.client5.http.config.RequestConfig hcConfig = org.apache.hc.client5.http.config.RequestConfig
                .custom()
                .setConnectTimeout(org.apache.hc.core5.util.Timeout.ofSeconds(connectSeconds))
                .setResponseTimeout(org.apache.hc.core5.util.Timeout.ofSeconds(responseSeconds))
                .build();
        org.apache.hc.client5.http.impl.classic.CloseableHttpClient httpClient = org.apache.hc.client5.http.impl.classic.HttpClientBuilder
                .create()
                .setDefaultRequestConfig(hcConfig)
                .build();
        org.springframework.http.client.HttpComponentsClientHttpRequestFactory requestFactory =
                new org.springframework.http.client.HttpComponentsClientHttpRequestFactory(httpClient);
        RestClient.Builder restClientBuilder = RestClient.builder()
                .requestFactory(requestFactory)
                .messageConverters(converters -> {
                    converters.removeIf(c -> c instanceof MappingJackson2HttpMessageConverter);
                    converters.add(new MappingJackson2HttpMessageConverter(om));
                });

        OpenAiApi.Builder b = OpenAiApi.builder()
                .apiKey(getApiKey())
                .webClientBuilder(webClientBuilder)
                .restClientBuilder(restClientBuilder);
        OpenAiApiEndpoint.applyTo(b, getApiUrl());
        return b.build();
    }

}
