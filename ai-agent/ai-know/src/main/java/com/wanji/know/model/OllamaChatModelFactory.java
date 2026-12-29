package com.wanji.know.model;

import cn.hutool.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.stereotype.Service;

/**
 * ollama
 */
@Service("ollama-chat")
public class OllamaChatModelFactory extends AbstractModelFactory {
    private static final Logger log = LoggerFactory.getLogger(OllamaChatModelFactory.class);

    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        OllamaApi ollamaApi = OllamaApi.builder()
                .baseUrl(getApiUrl())
                .restClientBuilder(timedRestClientBuilder())
                .build();
        OllamaChatOptions options = OllamaChatOptions.builder()
                .model(getModelName())
                // 模型温度 0-1，用于控制模型生成文本的“随机性”或“创造性”。
                // 低温度（如 0.1～0.3）：
                //模型更“保守”，倾向于选择概率最高的词。
                //输出更确定、重复性高、逻辑性强，适合问答、事实性任务。
                //高温度（如 0.7～1.0）：
                //模型更“随机”或“有创意”，会考虑更多低概率的词。
                //输出更具多样性、创造性，但也可能不连贯或偏离事实。
                //temperature = 0：
                //模型总是选择最可能的下一个词（贪心解码），结果完全确定（相同输入 → 相同输出）。
                .temperature(0.5)
                .build();
        log.info("初始化 Ollama 对话模型: apiUrl={}, model={}, temperature={}",
                getApiUrl(), options.getModel(), options.getTemperature());
        return OllamaChatModel.builder()
                .ollamaApi(ollamaApi)
                .defaultOptions(options)
                .build();
    }

}
