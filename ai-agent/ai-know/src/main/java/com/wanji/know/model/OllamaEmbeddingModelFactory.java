package com.wanji.know.model;

import cn.hutool.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.stereotype.Service;

@Service("ollama-embedding")
public class OllamaEmbeddingModelFactory extends AbstractModelFactory {
    private static final Logger log = LoggerFactory.getLogger(OllamaEmbeddingModelFactory.class);

    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        OllamaEmbeddingOptions options = OllamaEmbeddingOptions.builder()
                .model(getModelName())
                .build();
        log.info("初始化 Ollama 向量模型: apiUrl={}, model={}", getApiUrl(), options.getModel());
        return OllamaEmbeddingModel.builder()
                .ollamaApi(OllamaApi.builder()
                        .baseUrl(getApiUrl())
                        .restClientBuilder(timedRestClientBuilder())
                        .build())
                .defaultOptions(options)
                .build();
    }

}
