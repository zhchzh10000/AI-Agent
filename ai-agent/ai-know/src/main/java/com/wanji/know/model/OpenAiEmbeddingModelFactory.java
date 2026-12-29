package com.wanji.know.model;

import cn.hutool.json.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.stereotype.Service;

@Service("openai-embedding")
public class OpenAiEmbeddingModelFactory extends OpenAiChatModelFactory {
    private static final Logger log = LoggerFactory.getLogger(OpenAiEmbeddingModelFactory.class);

    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder().model(createModel.getModelName()).build();
        log.info("初始化 OpenAI 向量模型: apiUrl={}, model={}",
                StringUtils.defaultIfBlank(getApiUrl(), "https://api.openai.com"), options.getModel());
        return new OpenAiEmbeddingModel(getOpenAiApi(), MetadataMode.EMBED, options);
    }

}
