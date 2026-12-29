package com.wanji.know.model;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import com.wanji.know.model.rerank.siliconflow.SiliconflowAiApi;
import com.wanji.know.model.rerank.siliconflow.SiliconflowRerankModel;
import com.wanji.know.model.rerank.siliconflow.SiliconflowRerankOptions;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * Rerank：默认 POST {apiUrl}{rerankPath}，与 SiliconFlow OpenAPI 一致为 {@code /v1/rerank}。
 * 本地化部署若 404，请在模型 config JSON 中设置 {@code rerankPath} 或 {@code rerank_path}（如 {@code /rerank}），
 * 并与「模型地址」组合核对：若 apiUrl 已含 {@code /v1}，路径一般填 {@code /rerank}，避免 {@code /v1/v1/rerank}。
 */
@Slf4j
@Service("openai-rerank")
public class OpenAiRerankModelFactory extends AbstractModelFactory {

    private static final String DEFAULT_RERANK_PATH = "/v1/rerank";

    @Override
    Object doCreate(CreateModel createModel, JSONObject jsonObject) {
        String rerankPath = resolveRerankPath(jsonObject);
        SiliconflowRerankOptions opts = SiliconflowRerankOptions.builder().model(createModel.getModelName()).build();
        log.info("初始化 Reranker 模型: apiUrl={}, model={}, rerankPath={}",
                StringUtils.defaultIfBlank(getApiUrl(), "https://api.siliconflow.cn"),
                opts.getModel(),
                rerankPath);
        return SiliconflowRerankModel.builder()
                .siliconflowAiApi(getSiliconflowAiApi(jsonObject))
                .defaultOptions(opts)
                .build();
    }

    private static String resolveRerankPath(JSONObject jsonObject) {
        if (jsonObject == null) {
            return DEFAULT_RERANK_PATH;
        }
        String p = StrUtil.nullToEmpty(jsonObject.getStr("rerankPath"));
        if (StringUtils.isBlank(p)) {
            p = StrUtil.nullToEmpty(jsonObject.getStr("rerank_path"));
        }
        if (StringUtils.isBlank(p)) {
            return DEFAULT_RERANK_PATH;
        }
        p = p.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return p;
    }

    protected SiliconflowAiApi getSiliconflowAiApi(JSONObject jsonObject) {
        String path = resolveRerankPath(jsonObject);
        if (!DEFAULT_RERANK_PATH.equals(path)) {
            log.info("Rerank 使用自定义路径: {}", path);
        }
        SiliconflowAiApi.Builder b = SiliconflowAiApi.builder().apiKey(getApiKey()).rerankPath(path);
        if (StringUtils.isNotBlank(getApiUrl())) {
            b.baseUrl(getApiUrl());
        }
        // 从 config 读超时：rerankTimeoutMs（读超时）、rerankConnectTimeoutMs（连接超时）。
        // 不配则用 builder 默认（connect 5s / read 3s）。rerank 正常 1~2s，3s 未回即回退 RRF，防远端抖动尖峰。
        int readTimeout = resolveInt(jsonObject, "rerankTimeoutMs", "rerank_timeout_ms", 0);
        int connectTimeout = resolveInt(jsonObject, "rerankConnectTimeoutMs", "rerank_connect_timeout_ms", 0);
        if (readTimeout > 0 || connectTimeout > 0) {
            b.timeouts(connectTimeout, readTimeout);
            log.info("Rerank 超时配置: connect={}ms read={}ms", connectTimeout, readTimeout);
        }
        return b.build();
    }

    private static int resolveInt(JSONObject jsonObject, String camelKey, String snakeKey, int def) {
        if (jsonObject == null) {
            return def;
        }
        Integer v = jsonObject.getInt(camelKey);
        if (v == null) {
            v = jsonObject.getInt(snakeKey);
        }
        return v != null ? v : def;
    }
}
