package com.wanji.know.model.rerank.siliconflow;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.wanji.know.model.rerank.*;
import lombok.Getter;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.model.ApiKey;
import org.springframework.ai.model.NoopApiKey;
import org.springframework.ai.model.SimpleApiKey;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

@Slf4j
public class SiliconflowAiApi {

    private final RestClient restClient;

    private final String rerankPath;

    private final ApiKey apiKey;

    /**
     *
     *
     * @param baseUrl
     * @param apiKey
     * @param rerankPath
     * @param builderCustomizer
     */
    private SiliconflowAiApi(String baseUrl, ApiKey apiKey, String rerankPath,
            Consumer<RestClient.Builder> builderCustomizer, int connectTimeoutMs, int readTimeoutMs) {
        this.rerankPath = rerankPath;
        this.apiKey = apiKey;

        // 必须设置超时：SimpleClientHttpRequestFactory 默认无超时，rerank 服务无响应时会无限挂起
        // （生产曾出现 rerank 调用卡 128s 拖垮检索 35s 总超时）。超时后由 Hybrid 层回退 RRF。
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        if (connectTimeoutMs > 0) {
            requestFactory.setConnectTimeout(connectTimeoutMs);
        }
        if (readTimeoutMs > 0) {
            requestFactory.setReadTimeout(readTimeoutMs);
        }

        RestClient.Builder builder = RestClient.builder().baseUrl(baseUrl)
                .defaultHeaders(this::addDefaultHeadersIfMissing).requestFactory(requestFactory);

        if (builderCustomizer != null) {
            builderCustomizer.accept(builder);
        }

        this.restClient = builder.build();

    }

    public SiliconflowAiApi.SiliconflowRerankResponse rerank(SiliconflowAiApi.SiliconflowRerankRequest request) {
        log.info("SiliconFlow rerank POST {} ", this.rerankPath);

        SiliconflowAiApi.SiliconflowRerankResponse response = this.restClient.post().uri(this.rerankPath).body(request)
                .retrieve().toEntity(SiliconflowAiApi.SiliconflowRerankResponse.class).getBody();
        if (response == null) {
            throw new RuntimeException("RerankResponse is null");
        }
        log.debug("RerankResponse: {}", JSONUtil.toJsonStr(response));
        return response;
    }

    private void addDefaultHeadersIfMissing(HttpHeaders headers) {
        if (!headers.containsKey(HttpHeaders.AUTHORIZATION) && !(this.apiKey instanceof NoopApiKey)) {
            headers.setBearerAuth(this.apiKey.getValue());
        }
        headers.setContentType(MediaType.APPLICATION_JSON);
    }

    /** 仅用于日志，避免打印过长 query/documents 撑爆日志 */
    private static final int RERANK_LOG_QUERY_MAX = 500;
    private static final int RERANK_LOG_DOC_MAX = 400;

    /**
     * 与 HTTP 体字段一致的可读 JSON（query/documents 截断），便于对照 400/20015。
     */
    private static String rerankRequestBodyForLog(SiliconflowRerankRequest request) {
        if (request == null) {
            return "null";
        }
        String q = request.getQuery();
        String qLog = q == null ? null : StrUtil.maxLength(q, RERANK_LOG_QUERY_MAX);
        List<String> docs = request.getDocuments();
        List<String> docsLog = docs == null ? null
                : docs.stream()
                        .map(s -> s == null ? null : StrUtil.maxLength(s, RERANK_LOG_DOC_MAX))
                        .toList();
        var copy = SiliconflowRerankRequest.builder()
                .model(request.getModel())
                .query(qLog)
                .documents(docsLog != null ? docsLog : request.getDocuments())
                .topN(request.getTopN())
                .returnDocuments(request.getReturnDocuments())
                .maxChunksPerDoc(request.getMaxChunksPerDoc())
                .overlapTokens(request.getOverlapTokens())
                .instruction(request.getInstruction())
                .build();
        return JSONUtil.toJsonStr(copy);
    }

    /**
     * SiliconFlow Rerank API 请求体模型（POST /v1/rerank）。
     * <p>
     * 官方最小请求体仅三字段：<code>model</code>、<code>query</code>、<code>documents</code>（数组）。
     * 其余为可选：<code>top_n</code>、<code>return_documents</code>、<code>max_chunks_per_doc</code>、<code>overlap_tokens</code>、<code>instruction</code>；
     * 未设置的字段序列化时省略，与文档示例一致，避免 <code>null</code> 触发网关校验错误。
     */
    @Getter
    @lombok.Builder
    @RequiredArgsConstructor
    public static class SiliconflowRerankRequest {

        /**
         * 模型名称 (required)
         * 例如: "BAAI/bge-reranker-v2-m3", "Qwen/Qwen3-Reranker-8B"
         */
        @NonNull
        private final String model;

        /**
         * 搜索查询语句 (required)
         */
        @NonNull
        private final String query;

        /**
         * 待重排序的文档列表 (required)
         */
        @NonNull
        private final List<String> documents;

        /**
         * 返回最相关文档的数量 (optional)
         * JSON 字段名通常为 top_n
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("top_n")
        private final Integer topN;

        /**
         * 是否返回文档原文 (optional)
         * JSON 字段名通常为 return_documents
         */
        @JsonProperty("return_documents")
        private final Boolean returnDocuments;

        /**
         * 每个文档生成的最大分块数 (optional)
         * JSON 字段名通常为 max_chunks_per_doc
         * 仅部分模型支持
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("max_chunks_per_doc")
        private final Integer maxChunksPerDoc;

        /**
         * 分块间的 Token 重叠数 (optional)
         * JSON 字段名通常为 overlap_tokens
         * 仅部分模型支持
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("overlap_tokens")
        private final Integer overlapTokens;

        /**
         * 重排序指令 (optional)
         * 仅部分模型支持 (如 Qwen 系列)
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final String instruction;

        /**
         * 将内部的 {@link RerankRequest} 转换为 SiliconFlow API 请求对象
         *
         * @param sourceRequest 内部封装的请求对象，包含 {@link Rerank} 和 {@link RerankOptions}
         * @return 构建好的 {@link SiliconflowRerankRequest}
         */
        public static SiliconflowRerankRequest from(RerankRequest sourceRequest, RerankOptions options) {
            if (sourceRequest == null) {
                throw new IllegalArgumentException("Source RerankRequest cannot be null");
            }

            Rerank rerank = sourceRequest.getInstructions();

            if (options.getModel() == null || options.getModel().isBlank()) {
                throw new IllegalArgumentException("RerankOptions and model name must be provided");
            }

            // SiliconFlow 要求 return_documents 为 boolean；序列化 null 会得到 JSON null，服务端校验会报「Input should be a valid boolean」
            Boolean returnDocs = rerank.getReturnDocuments();
            if (returnDocs == null) {
                returnDocs = Boolean.FALSE;
            }

            // 可选整数字段：0、超范围或与文档数不一致时，SiliconFlow 网关可能返回 20015「Input should be a valid integer」
            // —— 对 <=0 的 max_chunks_per_doc / overlap_tokens 省略（与「仅正整数」语义一致）；overlap_tokens 官方 maximum=80
            List<String> docList = rerank.getDocuments();
            int docCount = docList != null ? docList.size() : 0;

            Integer topN = rerank.getTopN();
            if (topN != null && topN <= 0) {
                topN = null;
            }
            if (topN != null && docCount > 0 && topN > docCount) {
                topN = docCount;
            }

            Integer maxChunksPerDoc = rerank.getMaxChunksPerDoc();
            if (maxChunksPerDoc != null && maxChunksPerDoc <= 0) {
                maxChunksPerDoc = null;
            }

            Integer overlapTokens = rerank.getOverlapTokens();
            if (overlapTokens != null && overlapTokens <= 0) {
                overlapTokens = null;
            } else if (overlapTokens != null && overlapTokens > 80) {
                overlapTokens = 80;
            }

            // 使用全参构造，避免与外层 SiliconflowAiApi.builder() 同名静态方法在部分工具链下解析歧义
            return new SiliconflowRerankRequest(
                    options.getModel(),
                    rerank.getQuery(),
                    rerank.getDocuments(),
                    topN,
                    returnDocs,
                    maxChunksPerDoc,
                    overlapTokens,
                    rerank.getInstruction());
        }
    }

    /**
     * SiliconFlow Rerank API 响应体 (Record 版本)
     * <p>
     * 对应 SiliconFlow /v1/rerank 接口的返回 JSON 结构。
     *
     * @param id      请求 ID
     * @param results 重排序结果列表
     * @param meta    元数据信息（包含 Token 消耗等）
     */
    public record SiliconflowRerankResponse(@JsonProperty("id") String id,
            @JsonProperty("results") List<Result> results,
            @JsonProperty("meta") Meta meta,
            @JsonProperty("usage") Usage usage) {

        public record Result(
                @JsonProperty("index") @JsonAlias({ "document_index", "doc_index", "documentIndex" }) Integer index,
                @JsonProperty("relevance_score") @JsonAlias({ "score", "relevanceScore" }) Double relevanceScore) {
        }

        public record Meta(@JsonProperty("tokens") Tokens tokens,
                @JsonProperty("billed_units") BilledUnits billedUnits) {
        }

        public record Tokens(@JsonProperty("input_tokens") Integer inputTokens,
                @JsonProperty("output_tokens") Integer outputTokens) {
        }

        public record BilledUnits(@JsonProperty("input_tokens") Integer inputTokens,
                @JsonProperty("output_tokens") Integer outputTokens,
                @JsonProperty("search_units") Integer searchUnits,
                @JsonProperty("classifications") Integer classifications) {
        }

        /** 兼容部分网关返回 usage.prompt_tokens / usage.total_tokens（无 meta.tokens） */
        public record Usage(@JsonProperty("prompt_tokens") Integer promptTokens,
                @JsonProperty("total_tokens") Integer totalTokens) {
        }

        /**
         * 将 SiliconFlow 原生响应转换为 Spring AI 标准的 {@link RerankResponse}
         *
         * @return 标准化的 {@link RerankResponse}
         */
        public RerankResponse toRerankResponse(RerankRequest sourceRequest) {
            // 1. 转换 Results
            List<RerankResult> rerankResults = Collections.emptyList();
            // 获取请求中的文档列表
            List<String> documents = sourceRequest.getInstructions().getDocuments();
            if (CollUtil.isNotEmpty(this.results)) {
                rerankResults = this.results.stream().map(item -> toRerankResult(item, documents)).toList();
            }

            // 2. 转换 Metadata (Usage)
            RerankResponseMetadata responseMetadata = extractMetadata();

            // 3. 构建并返回标准响应
            return new RerankResponse(this.id, rerankResults, responseMetadata);
        }

        /**
         * 将单个 SiliconFlow 结果项转换为 {@link RerankResult}
         */
        private RerankResult toRerankResult(Result sfResult, List<String> documents) {
            if (sfResult == null) {
                return null;
            }
            if (sfResult.index() == null || sfResult.index() < 0 || sfResult.index() >= documents.size()) {
                return null;
            }

            String document = documents.get(sfResult.index());

            Document springAiDocument = Document.builder().score(sfResult.relevanceScore()).text(document).build();

            return new RerankResult(springAiDocument, sfResult.index(), sfResult.relevanceScore(), null);
        }

        /**
         * 提取并转换元数据 (Token Usage)
         */
        private RerankResponseMetadata extractMetadata() {
            Integer inputTokens = null;
            Integer outputTokens = null;

            if (this.meta() != null && this.meta().tokens() != null) {
                inputTokens = this.meta().tokens().inputTokens();
                outputTokens = this.meta().tokens().outputTokens();
            } else if (this.usage() != null) {
                inputTokens = this.usage().promptTokens();
                Integer total = this.usage().totalTokens();
                if (total != null && inputTokens != null) {
                    outputTokens = Math.max(0, total - inputTokens);
                }
            }

            return new RerankResponseMetadata(
                    new RerankResponseMetadata.Usage(
                            inputTokens != null ? inputTokens : 0,
                            outputTokens != null ? outputTokens : 0));
        }
    }
    // ==========================================
    // 客户端构建器 (Builder Pattern)
    // ==========================================

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String baseUrl = "https://api.siliconflow.cn";
        private ApiKey apiKey = new NoopApiKey();
        private String rerankPath = "/v1/rerank";
        private Consumer<RestClient.Builder> builderCustomizer;
        /** 连接超时（ms），默认 5000 */
        private int connectTimeoutMs = 5000;
        /** 读超时（ms），默认 3000。rerank 正常 1~2s 即返回；远端抖动时偶发 5~8s 尖峰，
         *  3s 超时即切断并由 Hybrid 层回退 RRF，避免拖累首字（实测尖峰均出现在 rerank 全过滤场景，回退无损）。 */
        private int readTimeoutMs = 3000;

        public Builder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        public Builder apiKey(String apiKey) {
            this.apiKey = new SimpleApiKey(apiKey);
            return this;
        }

        // 允许直接传入 ApiKey 对象
        public Builder apiKey(ApiKey apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public Builder rerankPath(String path) {
            this.rerankPath = path;
            return this;
        }

        /** 设置 HTTP 连接/读超时；≤0 表示不设（不推荐，会无限挂起）。 */
        public Builder timeouts(int connectTimeoutMs, int readTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
            this.readTimeoutMs = readTimeoutMs;
            return this;
        }

        public Builder defaultHeader(String header, String value) {
            // 累加 customizer，而不是覆盖，以防多次调用
            Consumer<RestClient.Builder> current = this.builderCustomizer;
            this.builderCustomizer = b -> {
                if (current != null) {
                    current.accept(b);
                }
                b.defaultHeader(header, value);
            };
            return this;
        }

        // 允许传入更复杂的 customizer
        public Builder requestCustomizer(Consumer<RestClient.Builder> customizer) {
            this.builderCustomizer = customizer;
            return this;
        }

        public SiliconflowAiApi build() {
            // 【修复点】：按照构造函数的定义顺序传递参数
            // 构造函数需要：(String baseUrl, ApiKey apiKey, String rerankPath, Consumer<...>, int, int)
            return new SiliconflowAiApi(this.baseUrl, this.apiKey, this.rerankPath, this.builderCustomizer,
                    this.connectTimeoutMs, this.readTimeoutMs);
        }
    }
}
