package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.domain.AiModel;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.util.RetrievalLog;
import com.wanji.know.util.WebSearchTextSanitizer;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.model.rerank.Rerank;
import com.wanji.know.model.rerank.RerankModel;
import com.wanji.know.model.rerank.RerankRequest;
import com.wanji.know.model.rerank.RerankResponse;
import com.wanji.know.model.rerank.RerankResult;
import com.wanji.know.model.rerank.siliconflow.SiliconflowRerankOptions;
import com.wanji.know.service.IWebSearchQuotaService;
import com.wanji.know.service.IWebSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 联网检索辅助：从 ModelManager 获取已加载的 web_search 模型执行搜索。
 * 与 chat/embedding 相同流程：模型管理配置 → 启动时加载 → 检索时直接使用缓存的单例。
 * 返回条数、搜索引擎等从 ai_model.config（JSON）读取：count、search_engine。
 * 若配置了 Rerank 模型，会对网络搜索结果进行重排序后再返回。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSearchHelper {

    private static final int DEFAULT_COUNT = 5;

    private final ModelManager modelManager;
    private final IWebSearchQuotaService webSearchQuotaService;
    private final AiModelMapper aiModelMapper;

    /**
     * 从 ai_model 的 config 中解析 count，若无或非法则返回默认值
     */
    private int getCountFromConfig() {
        AiModel model = aiModelMapper.selectEnabledByModelType("web_search");
        if (model == null || StrUtil.isBlank(model.getConfig())) {
            return DEFAULT_COUNT;
        }
        try {
            JSONObject cfg = JSONUtil.parseObj(model.getConfig());
            if (cfg != null && cfg.containsKey("count")) {
                int c = cfg.getInt("count");
                if (c >= 1 && c <= 50) {
                    return c;
                }
            }
        } catch (Exception e) {
            log.debug("解析 web_search 模型 config.count 失败，使用默认值: {}", e.getMessage());
        }
        return DEFAULT_COUNT;
    }

    /**
     * 从 ai_model 的 config 中解析 rerank_min_score（Rerank 相似度阈值）。
     * 仅保留 relevanceScore >= 阈值的結果；设为 0 或未配置则不过滤。
     * 常见 Rerank 模型 score 范围：0~1（归一化后）或未归一化的 logits。
     *
     * @return 阈值，默认 0 表示不过滤
     */
    private double getRerankMinScoreFromConfig() {
        AiModel model = aiModelMapper.selectEnabledByModelType("web_search");
        if (model == null || StrUtil.isBlank(model.getConfig())) {
            return 0.0;
        }
        try {
            JSONObject cfg = JSONUtil.parseObj(model.getConfig());
            if (cfg != null && cfg.containsKey("rerank_min_score")) {
                Object v = cfg.get("rerank_min_score");
                if (v instanceof Number) {
                    return ((Number) v).doubleValue();
                }
            }
        } catch (Exception e) {
            log.debug("解析 web_search 模型 config.rerank_min_score 失败: {}", e.getMessage());
        }
        return 0.0;
    }

    /**
     * 执行联网检索（含额度校验），count 从 ai_model.config 读取
     *
     * @param query  搜索关键词
     * @param userId 用户ID，可选；为 null 时跳过额度校验（如公开页游客）
     * @param deptId 部门ID，可选
     * @return 搜索结果，失败返回空列表
     */
    public List<WebSearchResult> search(String query, Long userId, Long deptId) {
        int count = getCountFromConfig();
        return search(query, count, userId, deptId);
    }

    /**
     * 执行联网检索（含额度校验），超时或异常时返回空列表
     *
     * @param query  搜索关键词
     * @param count  返回条数（若 <=0 则从 config 读取）
     * @param userId 用户ID，可选；为 null 时跳过额度校验（如公开页游客）
     * @param deptId 部门ID，可选
     * @return 搜索结果，失败返回空列表
     */
    public List<WebSearchResult> search(String query, int count, Long userId, Long deptId) {
        if (count <= 0) {
            count = getCountFromConfig();
        }
        if (StrUtil.isBlank(query)) {
            return List.of();
        }
        // 未配置联网检索模型时，不执行也不记录
        if (modelManager.getWebSearchService() == null) {
            log.debug("未配置或未开启联网检索模型，跳过");
            return List.of();
        }
        // 登录用户：必须通过 canUse 校验（部门已启用且额度未超）才执行检索并记录额度
        if (userId != null) {
            if (deptId == null || !webSearchQuotaService.canUse(userId, deptId)) {
                log.debug("部门未配置/未启用或额度已用尽，跳过联网检索 userId={} deptId={}", userId, deptId);
                return List.of();
            }
        }
        try {
            List<WebSearchResult> results = doSearch(query, count);
            // 凡是实际执行了联网检索的，必须入库记录；登录用户用 userId，公开页游客用 -1 占位
            Long recordUserId = userId != null ? userId : -1L;
            webSearchQuotaService.recordUsage(recordUserId);
            log.debug("[Web] quota userId={}", recordUserId);
            return results;
        } catch (Exception e) {
            log.error("[Web] 检索失败 query=\"{}\"", RetrievalLog.brief(query), e);
            return List.of();
        }
    }

    /**
     * 执行联网检索（不校验额度，供内部或测试用）。
     * 注意：凡是实际执行了联网检索的，都会入库记录（userId=-1 占位）；未配置模型时不记录。
     */
    public List<WebSearchResult> search(String query, int count) {
        if (modelManager.getWebSearchService() == null) {
            return doSearch(query, count); // 未配置，直接返回，不记录
        }
        List<WebSearchResult> results = doSearch(query, count);
        // 实际调用了联网 API 的，不论结果是否为空，均入库记录
        webSearchQuotaService.recordUsage(-1L);
        log.debug("[Web] quota userId=-1");
        return results;
    }

    /**
     * 剥离搜索引擎返回的「发布时间」等元数据，避免拼入提示词/参考卡片。
     */
    private static void sanitizeWebResults(List<WebSearchResult> results) {
        for (WebSearchResult w : results) {
            if (w == null) {
                continue;
            }
            String title = w.getTitle();
            if (StrUtil.isNotBlank(title)) {
                title = WebSearchTextSanitizer.stripPublishMetadata(title);
                title = WebSearchTextSanitizer.stripTrailingPublishInTitle(title);
                title = WebSearchTextSanitizer.stripTrailingOrphanParen(title);
                w.setTitle(StrUtil.isBlank(title) ? null : title);
            }
            String snippet = w.getSnippet();
            if (StrUtil.isNotBlank(snippet)) {
                snippet = WebSearchTextSanitizer.stripPublishMetadata(snippet);
                w.setSnippet(StrUtil.isBlank(snippet) ? null : snippet);
            }
        }
    }

    private List<WebSearchResult> doSearch(String query, int count) {
        long webStart = System.nanoTime();
        if (StrUtil.isBlank(query)) {
            return List.of();
        }
        IWebSearchService service = modelManager.getWebSearchService();
        if (service == null) {
            log.debug("[Web] 未配置模型，跳过");
            return List.of();
        }
        try {
            int cnt = count > 0 && count <= 50 ? count : DEFAULT_COUNT;
            List<WebSearchResult> rawResults = service.search(query, cnt);
            int raw = CollUtil.size(rawResults);
            if (raw == 0) {
                log.info("[Web] query=\"{}\" raw=0 ms={}", RetrievalLog.brief(query), RetrievalLog.msSince(webStart));
                return rawResults;
            }
            sanitizeWebResults(rawResults);
            List<WebSearchResult> out = rerankIfAvailable(query, rawResults);
            log.info("[Web] query=\"{}\" raw={} out={} ms={}",
                    RetrievalLog.brief(query), raw, out.size(), RetrievalLog.msSince(webStart));
            return out;
        } catch (Exception e) {
            log.error("[Web] 检索失败 query=\"{}\" ms={}", RetrievalLog.brief(query), RetrievalLog.msSince(webStart), e);
            return List.of();
        }
    }

    /**
     * 若配置了 Rerank 模型，对网络搜索结果按与 query 的相关性重排序；否则返回原顺序
     */
    private List<WebSearchResult> rerankIfAvailable(String query, List<WebSearchResult> rawResults) {
        if (rawResults.size() <= 1) {
            return rawResults;
        }
        RerankModel rerankModel = modelManager.getRerankModelIfAvailable();
        if (rerankModel == null) {
            log.debug("未配置 Rerank 模型，网络搜索结果按原顺序返回");
            return rawResults;
        }
        try {
            List<String> documents = rawResults.stream()
                    .map(w -> (StrUtil.isNotBlank(w.getTitle()) ? w.getTitle() : "") + "\n"
                            + (StrUtil.isNotBlank(w.getSnippet()) ? w.getSnippet() : ""))
                    .map(s -> s.length() > 2000 ? s.substring(0, 2000) : s)
                    .collect(Collectors.toList());
            Rerank rerank = Rerank.builder()
                    .query(query)
                    .documents(documents)
                    .topN(Math.min(rawResults.size(), 10))
                    .build();
            RerankRequest request = RerankRequest.builder()
                    .rerank(rerank)
                    .options(SiliconflowRerankOptions.builder().model("").build())
                    .build();
            logRerankInvokeDetail(query, rawResults.size(), request);
            RerankResponse response = rerankModel.call(request);
            List<RerankResult> sorted = response.getResults();
            double minScore = getRerankMinScoreFromConfig();
            List<WebSearchResult> reranked = new ArrayList<>(rawResults.size());
            boolean[] used = new boolean[rawResults.size()];
            for (RerankResult r : sorted) {
                int idx = r.index() != null ? r.index() : -1;
                if (idx < 0 || idx >= rawResults.size() || used[idx]) {
                    continue;
                }
                Double score = r.relevanceScore();
                if (minScore > 0 && score != null && score < minScore) {
                    log.debug("网络结果 index={} relevanceScore={} 低于阈值={}，已过滤", idx, score, minScore);
                    used[idx] = true;
                    continue;
                }
                reranked.add(rawResults.get(idx));
                used[idx] = true;
            }
            if (minScore > 0 && reranked.isEmpty() && !sorted.isEmpty()) {
                int topIdx = sorted.get(0).index() != null ? sorted.get(0).index() : -1;
                if (topIdx >= 0 && topIdx < rawResults.size()) {
                    reranked.add(rawResults.get(topIdx));
                    used[topIdx] = true;
                    log.debug("[Web] rerank 保留 top index={} score={}", topIdx, sorted.get(0).relevanceScore());
                }
            }
            if (minScore <= 0) {
                for (int i = 0; i < rawResults.size(); i++) {
                    if (!used[i]) {
                        reranked.add(rawResults.get(i));
                    }
                }
            }
            log.debug("[Web] rerank {} -> {} minScore={}", rawResults.size(), reranked.size(), minScore);
            return reranked.isEmpty() ? rawResults : reranked;
        } catch (Exception e) {
            log.warn("[Web] rerank 失败，原序返回: {}", e.getMessage());
            return rawResults;
        }
    }

    /**
     * 记录 Reranker 实际调用参数，便于排查模型/路径/请求体问题。
     */
    private void logRerankInvokeDetail(String query, int candidateCount, RerankRequest request) {
        try {
            AiModel rerank = aiModelMapper.selectEnabledByModelType("rerank");
            String q = StrUtil.nullToEmpty(query).replace("\n", "\\n");
            if (q.length() > 120) {
                q = q.substring(0, 120) + "...";
            }
            int topN = request != null && request.getRerank() != null && request.getRerank().getTopN() != null
                    ? request.getRerank().getTopN() : -1;
            if (rerank == null) {
                log.info("[Web] rerank 未配置模型 candidateCount={} query=\"{}\"",
                        candidateCount, RetrievalLog.brief(q, 48));
                return;
            }
            JSONObject cfg = StrUtil.isNotBlank(rerank.getConfig()) ? JSONUtil.parseObj(rerank.getConfig()) : null;
            String rerankPath = "/v1/rerank";
            if (cfg != null) {
                String p = StrUtil.blankToDefault(cfg.getStr("rerankPath"), cfg.getStr("rerank_path"));
                if (StrUtil.isNotBlank(p)) {
                    rerankPath = p.startsWith("/") ? p : "/" + p;
                }
            }
            String modelUrl = StrUtil.blankToDefault(rerank.getModelUrl(), "");
            String endpointHint = StrUtil.isNotBlank(modelUrl) ? modelUrl + rerankPath : rerankPath;
            log.debug(
                    "[Web] rerank请求 provider={} model={} candidates={} topN={} query=\"{}\"",
                    rerank.getProviderName(), rerank.getModelName(), candidateCount, topN, RetrievalLog.brief(q, 48));
        } catch (Exception e) {
            log.warn("[Web] rerank 参数日志失败: {}", e.getMessage());
        }
    }
}
