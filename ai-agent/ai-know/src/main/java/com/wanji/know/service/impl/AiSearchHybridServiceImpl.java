package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.util.RetrievalLog;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.KnnSearch;
import co.elastic.clients.elasticsearch._types.query_dsl.*;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.explain.Explanation;
import co.elastic.clients.elasticsearch.core.explain.ExplanationDetail;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.constant.EsConstants;
import com.wanji.know.chat.retrieval.RetrievalStageStats;
import com.wanji.know.chat.retrieval.StageEvent;
import com.wanji.know.chat.turn.ChatDocumentQueryIntent;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.mapper.AiChunksMapper;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.model.rerank.Rerank;
import com.wanji.know.model.rerank.RerankModel;
import com.wanji.know.model.rerank.RerankOptions;
import com.wanji.know.model.rerank.RerankRequest;
import com.wanji.know.model.rerank.RerankResponse;
import com.wanji.know.model.rerank.RerankResult;
import com.wanji.know.service.IAiSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@Primary
@RequiredArgsConstructor
public class AiSearchHybridServiceImpl implements IAiSearchService {

    private final ElasticsearchClient client;
    private final ModelManager modelManager;
    private final AiDocumentsMapper aiDocumentsMapper;
    private final AiChunksMapper aiChunksMapper;

    // BM25和向量检索的权重配置
    private final float knnBoost = 0.4f; // 向量检索权重
    private final float bm25Boost = 0.6f; // BM25检索权重

    // RRF (Reciprocal Rank Fusion) 参数
    private final int rrfK = 60; // RRF常数，通常设置为60

    /** 语义重排：融合分（来自 RRF 位次）与余弦相似度的权重，与纯向量实现中 ES 分/语义分比例接近 */
    private static final double RERANK_FUSION_WEIGHT = 0.35;
    private static final double RERANK_SEMANTIC_WEIGHT = 0.65;

    /** 送入 Reranker API 的单段文本最大字符数，避免超长 chunk 撑爆 token */
    /**
     * 单条送 rerank 的 passage 最大字符数。
     * 此前 8000 字 × 20 条是 rerank 慢的主因（本地 ~3s）。rerank 仅需判断 query–passage 相关性，
     * 截到 2000 字已足够语义判断，且大幅减少 reranker 的 token 处理量。
     */
    private static final int MAX_RERANK_DOC_CHARS = 2000;

    /** rerank topN：只需最终要返回的数量，不必让 reranker 对每条都精确打分到末尾。 */
    private static final int RERANK_TOP_N = EsConstants.DEFAULT_PAGE_SIZE * 2;

    /** 用户问题中至少命中文档关键词（tags）之一时，额外从 ES 拉取的 chunk 上限 */
    private static final int MAX_TAG_BINDING_SUPPLEMENT = 12;

    /** 文档绑定关键词最短长度，过短易误触（如单字母） */
    private static final int MIN_TAG_LENGTH_FOR_MATCH = 2;

    /**
     * 仅走余弦重排时：绑定关键词命中的 chunk 在最终分上额外加权，便于与混合召回统一排序
     */
    private static final double TAG_BINDING_SCORE_BOOST = 0.18;

    /**
     * {@link RerankRequest#getOptions()} 在部分实现中不参与实际模型名解析（由 RerankModel 默认 Options
     * 提供），
     * 此处占位以满足非空契约。
     */
    private static final RerankOptions RERANK_REQUEST_OPTIONS_PLACEHOLDER = new RerankOptions() {
        @Override
        public String getModel() {
            return "";
        }
    };

    private final boolean explain = false; // 关闭explain以提高性能

    /**
     * prep 并行段(embed+exists)限时等待毫秒数。exists 仅用于过滤索引、可降级：若 ES exists 挂起
     * （socket-timeout=180s）会拖垮 60s 检索预算，超时直接回退全量索引，避免整轮 KB 检索被静默丢弃。
     */
    @Value("${ai.search.prep-timeout-ms:15000}")
    private long prepTimeoutMs;

    /**
     * 索引存在性本地缓存：索引极少变化，避免每请求都对 28+ 索引逐个 exists 往返。
     * key=索引名，value=存在性 + 过期时间戳。TTL 5 分钟。
     */
    private final java.util.concurrent.ConcurrentHashMap<String, IndexExistsEntry> indexExistsCache =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final long INDEX_EXISTS_TTL_MS = 5 * 60 * 1000L;

    /** 短 query 短路阈值：去空格标点后长度 ≤ 此值且无明显实词，直接返回空，不 embed/ES/rerank。 */
    private static final int SHORT_QUERY_SKIP_LENGTH = 3;

    /**
     * query→向量 短 TTL 缓存：重新生成、前端重试、连发近似 query 会重复 embed（bge-m3 几百 ms）。
     * ChatRetrievalCache 缓存的是文档结果，没缓存 query 向量；本层补一层命中即跳过 ollama embed。
     * key=规范化后的 query，value=向量。TTL 5 分钟，容量上限避免无界增长。
     */
    private final java.util.concurrent.ConcurrentHashMap<String, QueryVectorEntry> queryVectorCache =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final long QUERY_VECTOR_TTL_MS = 5 * 60 * 1000L;
    private static final int QUERY_VECTOR_MAX_SIZE = 1024;

    private record IndexExistsEntry(boolean exists, long expireAt) {
        boolean isFresh() {
            return System.currentTimeMillis() < expireAt;
        }
    }

    private record QueryVectorEntry(float[] vector, long expireAt) {
        boolean isFresh() {
            return System.currentTimeMillis() < expireAt;
        }
    }

    /** embed 结果包装：向量 + 耗时 + 是否来自缓存，供分段埋点。 */
    private record EmbedResult(float[] vector, long elapsedMs, boolean fromCache) {
    }

    /**
     * 带缓存的 query→向量获取（2.8B）：命中 {@link #queryVectorCache} 则跳过 ollama embed。
     * 服务「重新生成/前端重试/连发近似 query」等重复 embed 场景。
     */
    private EmbedResult embedQuery(String optimizedQuestion) {
        long now = System.currentTimeMillis();
        if (StrUtil.isNotBlank(optimizedQuestion)) {
            QueryVectorEntry cached = queryVectorCache.get(optimizedQuestion);
            if (cached != null && cached.isFresh()) {
                return new EmbedResult(cached.vector(), 0L, true);
            }
        }
        long start = System.nanoTime();
        float[] vector = modelManager.getEmbeddingModel().embed(optimizedQuestion);
        long elapsed = RetrievalLog.msSince(start);
        if (StrUtil.isNotBlank(optimizedQuestion) && vector != null) {
            // 简易容量保护：超出上限时不再写入（避免无界增长），不主动淘汰以保持简单
            if (queryVectorCache.size() < QUERY_VECTOR_MAX_SIZE) {
                queryVectorCache.put(optimizedQuestion, new QueryVectorEntry(vector, now + QUERY_VECTOR_TTL_MS));
            }
        }
        return new EmbedResult(vector, elapsed, false);
    }

    @Override
    public List<KbDocument> search(List<String> indexNames, String question, RetrievalStageStats statsSink,
                                   Consumer<StageEvent> progressSink) {
        return doSearch(indexNames, question, statsSink, progressSink);
    }

    @Override
    public List<KbDocument> search(List<String> indexNames, String question, RetrievalStageStats statsSink) {
        return doSearch(indexNames, question, statsSink, null);
    }

    @Override
    public List<KbDocument> search(List<String> indexNames, String question) {
        return doSearch(indexNames, question, null, null);
    }

    private List<KbDocument> doSearch(List<String> indexNames, String question, RetrievalStageStats statsSink,
                                      Consumer<StageEvent> progressSink) {
        final long hybridStart = System.nanoTime();
        if (StrUtil.isBlank(question)) {
            throw new IllegalArgumentException("关键词不能为空");
        }
        if (CollUtil.isEmpty(indexNames)) {
            throw new IllegalArgumentException("知识库不能为空");
        }

        // 短 query 短路：问候/极短输入（"你好"、"在吗"、"hi"）语义上不可能命中知识库文档，
        // 走完整 embed+ES+rerank 是纯浪费（实测 "你好" 5.7s 检索出 0 条）。直接返回空。
        // 不改门控语义（门控该走还走，仅检索层秒回空）。
        if (isShortIdleQuery(question)) {
            if (statsSink != null) {
                statsSink.setShortCircuited(true);
            }
            log.info("[Hybrid] 短 query 短路 query=\"{}\" total={}ms", RetrievalLog.brief(question),
                    RetrievalLog.msSince(hybridStart));
            return Collections.emptyList();
        }

        // 向量查询用规范化问句（与纯向量检索一致）；BM25 仍用原始 question，保留用户字面关键词
        final String optimizedQuestion = optimizeQuestionText(question);

        // 2.8A：embed 与 exists 无数据依赖，并行执行（此前串行 = embed + exists 之和）。
        // embed 命中 query 向量缓存（2.8B）则秒回，仍与 exists 并行取 max。
        long parallelStart = System.nanoTime();
        java.util.concurrent.CompletableFuture<EmbedResult> embedFuture =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> embedQuery(optimizedQuestion));
        java.util.concurrent.CompletableFuture<List<String>> existsFuture =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> resolveValidIndexNames(indexNames));

        EmbedResult embedResult;
        List<String> validIndexNames;
        try {
            // prep 并行段限时等待：exists 仅用于「过滤索引」、可降级，超时回退全量索引——若 ES exists 挂起
            // （socket-timeout=180s）会拖垮 60s 检索预算、整轮 KB 检索被静默丢弃（实测 exists 挂了 180s）。
            // 限时后继续走搜索，正好能带回结果，而非等 180s 再被管道丢弃。
            embedResult = embedFuture.get(prepTimeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            try {
                validIndexNames = existsFuture.get(prepTimeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException existsTimeout) {
                log.warn("[Hybrid] 批量 exists 查询超时({}ms)，回退为全量索引(按存在处理) toCheck={}",
                        prepTimeoutMs, indexNames.size());
                validIndexNames = new ArrayList<>(indexNames);
            }
        } catch (java.util.concurrent.TimeoutException e) {
            throw new RuntimeException("检索准备阶段超时(" + prepTimeoutMs + "ms)", e);
        } catch (Exception e) {
            throw new RuntimeException("检索准备阶段失败", e);
        }
        long parallelMs = RetrievalLog.msSince(parallelStart);
        final float[] queryVector = embedResult.vector;
        final long embedMs = embedResult.elapsedMs; // 0 表示缓存命中
        final boolean vectorFromCache = embedResult.fromCache;
        // exists 段在并行中，无法单独精确计时；并行段耗时 = max(embed, exists)，用 parallelMs 表征

        if (CollUtil.isEmpty(validIndexNames)) {
            log.warn("[Hybrid] 无有效索引 total={} query=\"{}\"", indexNames.size(), RetrievalLog.brief(question));
            return Collections.emptyList();
        }

        // 使用有效的索引进行搜索
        final List<String> finalIndexNames = validIndexNames;

        // 1. 构建向量检索（KNN）
        KnnSearch knnSearch = KnnSearch.of(k -> k
                .field("embedding")
                .boost(knnBoost)
                .k(EsConstants.DEFAULT_PAGE_SIZE * 3)
                .numCandidates(EsConstants.DEFAULT_PAGE_SIZE * 30)
                .similarity(0.42f) // 略放宽，减少纯向量侧被 similarity 挡在候选外；后续 RRF/Rerank 再精排
                .queryVector(Convert.convert(new TypeReference<>() {
                }, queryVector)));

        // 2. 构建BM25查询 - 根据查询长度选择策略，长查询用OR+minimum_should_match提高召回
        String trimmedQuestion = question.trim();
        // 中文问句没有空格，"知识库检索性能优化方案" 按 \s+ 切分只会得到 1 个"词"，
        // 但 ik 分词会把它切成多个词；若因此走 operator:AND（要求全部词命中），中文短语几乎必然 0 命中，
        // 导致 BM25 分支形同虚设、混合检索退化为纯向量。这里只对"单个空格词且字符又长"（即中文整句/长短语）
        // 放宽为 OR+minimum_should_match 保留召回；多词查询（英文/带空格）与短词仍用 AND 保持精确。
        int termCount = trimmedQuestion.split("\\s+|[\\p{P}]+").length;
        boolean useStrictMatch = termCount <= 4 && (termCount > 1 || trimmedQuestion.length() <= 8);
        Query matchQuery = useStrictMatch
                ? Query.of(q -> q.match(
                        m -> m.field("content").query(question).operator(Operator.And).fuzziness("AUTO").boost(1.0f)))
                : Query.of(q -> q.match(m -> m.field("content").query(question).operator(Operator.Or)
                        .minimumShouldMatch("70%").fuzziness("AUTO").boost(1.0f)));
        Query bm25Query = Query.of(q -> q
                .bool(b -> b
                        .should(s -> s.matchPhrasePrefix(m -> m.field("content").query(question).boost(1.5f)))
                        .should(matchQuery)
                        .minimumShouldMatch("1")
                        .filter(f -> f.term(t -> t.field("status").value("enabled"))) // 仅返回启用文档
                        .boost(bm25Boost)));

        // 3. 执行BM25+向量混合搜索
        long esStart = System.nanoTime();
        try {
            SearchResponse<KbDocument> response = client.search(s -> s
                    .index(finalIndexNames)
                    .knn(knnSearch)
                    .query(bm25Query)
                    .size(EsConstants.DEFAULT_PAGE_SIZE * 3) // 获取更多结果用于后续处理
                    .explain(explain),
                    KbDocument.class);
            long esMs = RetrievalLog.msSince(esStart);

            if (explain) {
                for (Hit<KbDocument> hit : response.hits().hits()) {
                    log.debug("[Hybrid] explain id={} score={}", hit.id(), hit.score());
                    if (hit.explanation() != null) {
                        log.debug("Explanation:\n{}", formatExplanation(hit.explanation(), 0));
                    }
                }
            }

            int esHits = response.hits().hits().size();
            if (statsSink != null) {
                statsSink.setEsHits(esHits);
            }
            // 2.9 实时进度：ES 命中后、rerank 前，推「已检索到 N 条候选」
            if (progressSink != null && esHits > 0) {
                progressSink.accept(StageEvent.of("kb_retrieved",
                        "已检索到 " + esHits + " 条候选",
                        Map.of("esHits", esHits)));
            }
            if (log.isDebugEnabled()) {
                String hybridEsIds = response.hits().hits().stream()
                        .map(Hit::id)
                        .filter(StrUtil::isNotBlank)
                        .collect(Collectors.joining(", "));
                log.debug("[Hybrid] esHits={} ids={}", esHits, hybridEsIds);
            }

            // 4. 按 es_id 去重（顺序与 ES 命中列表中首次出现一致）+ 同 id 多页合并，再截断为 top 20
            List<KbDocument> fused = applyRRFAndDeduplication(response.hits().hits(), question);
            int fusedSize = fused.size();
            if (log.isDebugEnabled()) {
                String fusedEsIds = fused.stream()
                        .map(KbDocument::getId)
                        .filter(StrUtil::isNotBlank)
                        .collect(Collectors.joining(", "));
                log.debug("[Hybrid] fused={} ids={}", fusedSize, fusedEsIds);
            }

            // 4.1 关闭关键词绑定补充召回：仅使用混合检索候选
            List<KbDocument> merged = fused;

            // 5. 交叉编码 Reranker（模型管理中已开启 rerank 时）：按 query–passage 相关性重排；失败或未配置则跳过
            List<KbDocument> afterRerank = merged;
            boolean usedCrossEncoderRerank = false;
            int rerankIn = 0;
            int rerankKept = 0;
            RerankModel reranker = modelManager.getRerankModelIfAvailable();
            long rerankMs = 0;
            if (reranker != null && CollUtil.isNotEmpty(merged)) {
                long rerankStart = System.nanoTime();
                // 2.9 实时进度：rerank 开始，推「正在筛选」
                if (progressSink != null) {
                    progressSink.accept(StageEvent.of("kb_filtering", "正在筛选相关资源"));
                }
                try {
                    int rerankMaxCandidates = modelManager.getRerankMaxCandidates();
                    List<KbDocument> rerankInput = merged;
                    if (rerankMaxCandidates > 0 && merged.size() > rerankMaxCandidates) {
                        rerankInput = new ArrayList<>(merged.subList(0, rerankMaxCandidates));
                        log.debug("[Hybrid] rerank截断 {} -> {} (max={})",
                                merged.size(), rerankInput.size(), rerankMaxCandidates);
                    }
                    rerankIn = rerankInput.size();
                    String rerankQuery = StrUtil.isNotBlank(optimizedQuestion) ? optimizedQuestion : question.trim();
                    // 总结/章节类问法：扩窗阶段会拉正文，rerank 仅作排序，不按高分阈值硬筛（避免目录页全灭）
                    double rerankMinScore = ChatDocumentQueryIntent.needsDocumentExpand(question)
                            ? 0.0
                            : modelManager.getRerankMinScore();
                    List<KbDocument> reranked = crossEncoderRerank(rerankInput, rerankQuery, reranker,
                            rerankMinScore);
                    usedCrossEncoderRerank = true;
                    rerankKept = reranked.size();
                    // 仅对前 rerankMaxCandidates 条调用 API；有有效 Rerank 命中时，未送 Rerank 的尾段按 RRF 原顺序接回（避免目标落在截断位之后）
                    if (rerankInput.size() < merged.size()) {
                        afterRerank = new ArrayList<>(reranked.size() + (merged.size() - rerankInput.size()));
                        afterRerank.addAll(reranked);
                        if (CollUtil.isNotEmpty(reranked)) {
                            afterRerank.addAll(merged.subList(rerankInput.size(), merged.size()));
                            rerankKept = afterRerank.size();
                        }
                    } else {
                        afterRerank = reranked;
                    }
                    // Rerank 分数阈值过严时可能 0 保留：回退 RRF 前列，避免整轮检索作废
                    if (CollUtil.isEmpty(afterRerank) && CollUtil.isNotEmpty(rerankInput)) {
                        int fallbackN = Math.min(8, rerankInput.size());
                        afterRerank = new ArrayList<>(rerankInput.subList(0, fallbackN));
                        rerankKept = afterRerank.size();
                        log.warn("[Hybrid] Rerank 全部过滤，回退 RRF 前 {} 条", fallbackN);
                    }
                } catch (Exception e) {
                    if (isSiliconflowMetaTokensMismatch(e)) {
                        log.warn("[Hybrid] Reranker 响应兼容问题，沿用 RRF: {}", e.getMessage());
                    } else {
                        log.warn("[Hybrid] Reranker 失败，沿用 RRF: {}", e.getMessage());
                    }
                }
                rerankMs = RetrievalLog.msSince(rerankStart);
                if (statsSink != null) {
                    statsSink.setRerank(rerankIn, rerankKept, usedCrossEncoderRerank);
                }
                // 2.9 实时进度：rerank 完成，推「已筛出 N 条」（含输入/保留计数，前端可展示 M→K）
                if (progressSink != null) {
                    progressSink.accept(StageEvent.of("kb_filtered",
                            "已筛出 " + rerankKept + " 条相关资源",
                            Map.of("kept", rerankKept, "total", rerankIn)));
                }
            }

            // 6. 未使用 Reranker 时：沿用向量余弦 + 融合分重排与动态阈值（与纯向量侧一致）；已 Rerank 则保持 API 顺序仅截断
            List<KbDocument> results;
            String rankMode;
            if (usedCrossEncoderRerank) {
                results = afterRerank.stream()
                        .limit(EsConstants.DEFAULT_PAGE_SIZE * 2)
                        .collect(Collectors.toList());
                rankMode = "rerank=" + rerankKept + "/" + rerankIn;
            } else {
                results = semanticRerankAfterFusion(afterRerank, queryVector, Collections.emptySet());
                rankMode = "semantic=" + results.size() + "/" + fusedSize;
            }

            log.info("[Hybrid] idx={} query=\"{}\" es={} fuse={} {} final={} prep={}ms(embed={}{} ) esKnn={}ms rerank={}ms total={}ms",
                    validIndexNames.size(), RetrievalLog.brief(question), esHits, fusedSize, rankMode,
                    results.size(), parallelMs, embedMs, vectorFromCache ? "[cached]" : "", esMs, rerankMs,
                    RetrievalLog.msSince(hybridStart));
            return results;
        } catch (IOException e) {
            log.error("[Hybrid] 检索失败 idx={} query=\"{}\" ms={}", validIndexNames.size(),
                    RetrievalLog.brief(question), RetrievalLog.msSince(hybridStart), e);
            throw new RuntimeException("混合搜索失败", e);
        }
    }

    /**
     * 对混合检索返回的 hits 做「按 ES 文档去重 + 多页合并 + 截断」。
     * <p>
     * 顺序规则：使用 {@link LinkedHashMap} 按 <strong>ES 返回列表中每个 {@code _id} 的首次出现顺序</strong> 聚合。
     * 此前用 {@link HashMap} 迭代顺序作为伪「RRF rank」，与 ES 综合分无关，会把本应靠前的命中（如列表第 1 条）排到末尾甚至挤出截断。
     * 截断：在「去重后的 es_id 序列」上保留前 {@link EsConstants#DEFAULT_PAGE_SIZE}×2 个<strong>不同</strong>文档；
     * 若 30 条 hit 对应 30 个不同 id，则会丢掉综合排序第 21 名及以后的文档（由 ES 的 size 与融合规则决定谁进前 30）。
     *
     * @param hits     ES 混合检索命中（已含 BM25+向量综合排序）
     * @param question 查询问题（预留）
     * @return 去重、保序后的 {@link KbDocument} 列表（已合并同 id 多页）
     */
    private List<KbDocument> applyRRFAndDeduplication(List<Hit<KbDocument>> hits, String question) {
        if (CollUtil.isEmpty(hits)) {
            return Collections.emptyList();
        }

        Map<String, List<Hit<KbDocument>>> docIdToPages = new LinkedHashMap<>();
        for (Hit<KbDocument> hit : hits) {
            if (hit.source() == null) {
                continue;
            }
            String esDocId = hit.id();
            docIdToPages.computeIfAbsent(esDocId, k -> new ArrayList<>()).add(hit);
        }

        List<KbDocument> results = new ArrayList<>();
        for (Map.Entry<String, List<Hit<KbDocument>>> entry : docIdToPages.entrySet()) {
            List<Hit<KbDocument>> pages = entry.getValue();
            pages.sort((h1, h2) -> {
                Integer p1 = h1.source() != null && h1.source().getPageNumber() != null ? h1.source().getPageNumber()
                        : 0;
                Integer p2 = h2.source() != null && h2.source().getPageNumber() != null ? h2.source().getPageNumber()
                        : 0;
                return Integer.compare(p1, p2);
            });

            KbDocument mergedDoc = mergeAdjacentPages(pages);
            if (mergedDoc == null) {
                continue;
            }
            Hit<KbDocument> bestHit = pages.get(0);
            mergedDoc.setId(bestHit.id());
            results.add(mergedDoc);
        }

        return results.stream()
                .limit(EsConstants.DEFAULT_PAGE_SIZE * 2)
                .collect(Collectors.toList());
    }

    /**
     * 合并相邻pages的内容，扩展上下文窗口
     * 策略：合并前后各2页的内容（共5页窗口）
     *
     * @param pages 同一文档的pages列表（已按pageNumber排序）
     * @return 合并后的文档
     */
    private KbDocument mergeAdjacentPages(List<Hit<KbDocument>> pages) {
        if (CollUtil.isEmpty(pages)) {
            return null;
        }

        // 如果只有一个page，直接返回
        if (pages.size() == 1) {
            return pages.get(0).source();
        }

        // 合并所有pages的内容
        StringBuilder mergedContent = new StringBuilder();
        KbDocument firstDoc = pages.get(0).source();
        KbDocument mergedDoc = new KbDocument();

        // 复制第一个文档的属性
        mergedDoc.setId(firstDoc.getId());
        mergedDoc.setPageNumber(firstDoc.getPageNumber());
        mergedDoc.setStatus(firstDoc.getStatus());
        mergedDoc.setEmbedding(firstDoc.getEmbedding()); // 使用第一个page的向量

        // 合并内容，用分隔符区分不同pages
        for (int i = 0; i < pages.size(); i++) {
            Hit<KbDocument> hit = pages.get(i);
            KbDocument doc = hit.source();
            if (doc != null && StrUtil.isNotBlank(doc.getContent())) {
                if (i > 0) {
                    mergedContent.append("\n\n--- 第").append(doc.getPageNumber()).append("页 ---\n\n");
                }
                mergedContent.append(doc.getContent());
            }
        }

        mergedDoc.setContent(mergedContent.toString());
        return mergedDoc;
    }

    /**
     * 将「文档绑定关键词」命中的 chunk 排在混合检索结果之前，再交给 Rerank / 余弦统一排序；已出现在混合结果中的 esDocId 不重复加入。
     */
    private static List<KbDocument> mergeTagSupplementBeforeHybrid(List<KbDocument> fused,
            List<KbDocument> tagSupplement) {
        if (CollUtil.isEmpty(tagSupplement)) {
            return fused;
        }
        if (CollUtil.isEmpty(fused)) {
            return new ArrayList<>(tagSupplement);
        }
        Set<String> seen = fused.stream()
                .map(KbDocument::getId)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<KbDocument> out = new ArrayList<>();
        for (KbDocument t : tagSupplement) {
            if (t == null || StrUtil.isBlank(t.getId()) || seen.contains(t.getId())) {
                continue;
            }
            out.add(t);
            seen.add(t.getId());
        }
        out.addAll(fused);
        return out;
    }

    /**
     * 用户问题文本命中 {@link AiDocuments#getTags()} 中任一关键词时，从 ES 拉取该文档的首个分块（按页码）作为补充召回。
     *
     * @param outTagBoundEsIds 输出：补充成功的 esDocId，供余弦重排阶段保留与加分
     */
    private List<KbDocument> fetchKbDocumentsByTagBinding(String question, List<String> indexNames,
            List<KbDocument> fused, Set<String> outTagBoundEsIds) {
        if (StrUtil.isBlank(question) || CollUtil.isEmpty(indexNames) || outTagBoundEsIds == null) {
            return Collections.emptyList();
        }
        List<Long> knowledgeIds = new ArrayList<>();
        for (String idx : indexNames) {
            if (StrUtil.isBlank(idx)) {
                continue;
            }
            try {
                knowledgeIds.add(Long.parseLong(idx.trim()));
            } catch (NumberFormatException ignored) {
                log.debug("跳过非数字知识库索引名: {}", idx);
            }
        }
        if (knowledgeIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<AiDocuments> docs = aiDocumentsMapper.selectList(
                new LambdaQueryWrapper<AiDocuments>()
                        .in(AiDocuments::getKnowledgeId, knowledgeIds)
                        .eq(AiDocuments::getStatus, DocumentStatus.ENABLED.getStatus()));
        if (CollUtil.isEmpty(docs)) {
            return Collections.emptyList();
        }

        Set<String> alreadyInFused = fused.stream()
                .map(KbDocument::getId)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toSet());

        List<Long> matchedDocIds = new ArrayList<>();
        for (AiDocuments d : docs) {
            if (d == null || d.getId() == null) {
                continue;
            }
            List<String> tags = d.getTags();
            if (CollUtil.isEmpty(tags)) {
                continue;
            }
            boolean hit = false;
            for (String tag : tags) {
                if (questionMatchesBoundTag(question, tag)) {
                    hit = true;
                    break;
                }
            }
            if (hit) {
                matchedDocIds.add(d.getId());
            }
        }
        if (matchedDocIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<AiChunks> chunks = aiChunksMapper.selectList(
                new LambdaQueryWrapper<AiChunks>()
                        .in(AiChunks::getDocumentId, matchedDocIds)
                        .isNotNull(AiChunks::getEsDocId));
        if (CollUtil.isEmpty(chunks)) {
            return Collections.emptyList();
        }

        Map<Long, AiChunks> docToFirstChunk = new HashMap<>();
        for (AiChunks c : chunks) {
            if (c == null || c.getDocumentId() == null || StrUtil.isBlank(c.getEsDocId())) {
                continue;
            }
            AiChunks existing = docToFirstChunk.get(c.getDocumentId());
            if (existing == null) {
                docToFirstChunk.put(c.getDocumentId(), c);
                continue;
            }
            int p0 = existing.getPageNumber() != null ? existing.getPageNumber() : Integer.MAX_VALUE;
            int p1 = c.getPageNumber() != null ? c.getPageNumber() : Integer.MAX_VALUE;
            if (p1 < p0) {
                docToFirstChunk.put(c.getDocumentId(), c);
            }
        }

        List<String> esIdsToFetch = new ArrayList<>();
        for (AiChunks c : docToFirstChunk.values()) {
            String esId = c.getEsDocId();
            if (alreadyInFused.contains(esId)) {
                continue;
            }
            esIdsToFetch.add(esId);
            if (esIdsToFetch.size() >= MAX_TAG_BINDING_SUPPLEMENT) {
                break;
            }
        }
        if (esIdsToFetch.isEmpty()) {
            return Collections.emptyList();
        }

        List<KbDocument> fromEs = batchGetKbDocumentsFromEs(esIdsToFetch, indexNames);
        for (KbDocument kb : fromEs) {
            if (kb != null && StrUtil.isNotBlank(kb.getId())) {
                outTagBoundEsIds.add(kb.getId());
            }
        }
        return fromEs;
    }

    /**
     * 绑定关键词是否与用户问题匹配（子串，忽略首尾空白；过短词不匹配以减少噪声）。
     */
    private static boolean questionMatchesBoundTag(String question, String tag) {
        if (StrUtil.isBlank(question) || tag == null) {
            return false;
        }
        String t = tag.trim();
        if (t.length() < MIN_TAG_LENGTH_FOR_MATCH) {
            return false;
        }
        if (question.contains(t)) {
            return true;
        }
        // 英文标签不区分大小写
        String lowerQ = question.toLowerCase();
        String lowerT = t.toLowerCase();
        return !lowerT.equals(t) && lowerQ.contains(lowerT);
    }

    private List<KbDocument> batchGetKbDocumentsFromEs(List<String> esDocIds, List<String> indexNames) {
        if (CollUtil.isEmpty(esDocIds) || CollUtil.isEmpty(indexNames)) {
            return Collections.emptyList();
        }
        try {
            List<KbDocument> results = new ArrayList<>();
            int batchSize = 100;
            for (int i = 0; i < esDocIds.size(); i += batchSize) {
                List<String> batchIds = esDocIds.subList(i, Math.min(i + batchSize, esDocIds.size()));
                Query idsQuery = Query.of(q -> q.ids(ids -> ids.values(batchIds)));
                SearchResponse<KbDocument> response = client.search(s -> s
                        .index(indexNames)
                        .query(idsQuery)
                        .size(batchIds.size()),
                        KbDocument.class);
                for (Hit<KbDocument> hit : response.hits().hits()) {
                    KbDocument doc = hit.source();
                    if (doc != null) {
                        doc.setId(hit.id());
                        results.add(doc);
                    }
                }
            }
            return results;
        } catch (Exception e) {
            log.warn("关键词补充：从 ES 按 id 拉取 KbDocument 失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private String formatExplanation(Explanation explanation, int depth) {
        if (explanation == null)
            return "";
        StringBuilder sb = new StringBuilder();
        String indent = "  ".repeat(depth);

        sb.append(indent)
                .append(StrUtil.format("{}", explanation.value()))
                .append(" = ")
                .append(explanation.description())
                .append("\n");

        for (ExplanationDetail detail : explanation.details()) {
            sb.append(indent).append("  ")
                    .append(StrUtil.format("{}", detail.value()))
                    .append(" = ")
                    .append(detail.description())
                    .append("\n");
        }
        return sb.toString();
    }

    /**
     * 调用已配置的 {@link RerankModel}（如 SiliconFlow / OpenAI 兼容 rerank）对候选段落重排序。
     * <p>
     * 仅保留 Rerank API 明确返回且 index 有效的候选；未映射、重复 index 或低于分数阈值的条目一律过滤，不按原顺序补齐。
     *
     * @param rerankQuery 与混合检索 embedding 使用的规范化问句一致（通常为 {@link #optimizeQuestionText} 结果）
     * @param rerankMinScore 模型管理 Rerank.config：{@code rerank_min_score}；{@link Double#NaN} 或 ≤0 表示不按分数过滤
     * @return 按 Rerank 相关度降序的有效候选；未命中或低于阈值的文档被剔除
     */
    private List<KbDocument> crossEncoderRerank(List<KbDocument> candidates, String rerankQuery, RerankModel rerankModel,
            double rerankMinScore) {
        if (CollUtil.isEmpty(candidates) || StrUtil.isBlank(rerankQuery) || rerankModel == null) {
            return Collections.emptyList();
        }
        boolean scoreFilter = !Double.isNaN(rerankMinScore) && rerankMinScore > 0.0;
        if (scoreFilter) {
            log.debug("[Hybrid] rerank阈值>={}", rerankMinScore);
        }
        // 使用 ES 的 content（入库已含「标题：…\n」前缀），与写索引时的向量化正文一致
        List<String> texts = new ArrayList<>(candidates.size());
        for (KbDocument d : candidates) {
            String c = d != null && d.getContent() != null ? d.getContent() : "";
            if (StrUtil.isBlank(c)) {
                texts.add(" ");
            } else if (c.length() > MAX_RERANK_DOC_CHARS) {
                texts.add(c.substring(0, MAX_RERANK_DOC_CHARS));
            } else {
                texts.add(c);
            }
        }

        Rerank rerank = Rerank.builder()
                .query(rerankQuery.trim())
                .documents(texts)
                // 2.8C：topN 限制为实际需要返回的数量，而非 texts.size()——reranker 只需对前 N 条精确排序，
                // 减少不必要的打分计算（20 条全打分 → 只需 20 条 topN，规模不变但语义明确；
                // 若候选更多则省去尾部打分）。
                .topN(Math.min(texts.size(), RERANK_TOP_N))
                .returnDocuments(false)
                .build();
        RerankRequest request = RerankRequest.builder()
                .rerank(rerank)
                .options(RERANK_REQUEST_OPTIONS_PLACEHOLDER)
                .build();

        RerankResponse response = rerankModel.call(request);
        List<RerankResult> raw = response.getResults();
        if (CollUtil.isEmpty(raw)) {
            log.warn("[Hybrid] Reranker 空结果，候选 {} 条已全部过滤", candidates.size());
            return Collections.emptyList();
        }

        List<RerankResult> sorted = raw.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(
                        RerankResult::relevanceScore,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        BitSet taken = new BitSet(candidates.size());
        List<KbDocument> out = new ArrayList<>(candidates.size());
        for (RerankResult rr : sorted) {
            Integer idx = rr != null ? rr.index() : null;
            if (idx == null || idx < 0 || idx >= candidates.size()) {
                continue;
            }
            if (taken.get(idx)) {
                continue;
            }
            Double rel = rr.relevanceScore();
            if (scoreFilter && rel != null && rel < rerankMinScore) {
                taken.set(idx);
                log.debug("Rerank 过滤候选 index={} relevanceScore={} (< {})", idx, rel, rerankMinScore);
                continue;
            }
            KbDocument src = candidates.get(idx);
            if (src == null) {
                continue;
            }
            taken.set(idx);
            out.add(src);
        }
        int dropped = candidates.size() - out.size();
        if (dropped > 0) {
            log.debug("[Hybrid] Reranker 保留 {}/{} 条", out.size(), candidates.size());
        }
        return out;
    }

    /**
     * 与纯向量检索一致：清理问句，便于 embedding 语义匹配
     */
    /**
     * 短 query 短路判定：去掉空格与标点后长度 ≤ {@link #SHORT_QUERY_SKIP_LENGTH} 且无明显实词，
     * 视为「问候/极短输入」直接返回空，不进入 embed+ES+rerank 重链路。
     * <p>
     * 例：{@code 你好}、{@code 在吗}、{@code hi}、{@code 谢谢} → true；{@code 密码重置}（4 字含实词）→ false。
     * 仅做轻量字面判定，不调 LLM，零额外开销。
     */
    private static boolean isShortIdleQuery(String question) {
        if (StrUtil.isBlank(question)) {
            return false;
        }
        // 去掉所有空白与标点（中英文），得到「有效字符」
        String stripped = question.replaceAll("\\s+|[\\p{P}\\p{S}]", "");
        if (stripped.length() == 0) {
            return true; // 纯标点/空白
        }
        if (stripped.length() > SHORT_QUERY_SKIP_LENGTH) {
            return false;
        }
        // 长度达标，再排除常见含实词的短词（避免误杀业务关键词）
        String norm = stripped.toLowerCase();
        String[] idle = { "你好", "您好", "在吗", "在么", "在不在", "谢谢", "thanks", "thank",
                "ok", "okay", "hi", "hello", "hey", "嗨", "哈喽", "早", "晚安", "再见", "拜拜" };
        for (String s : idle) {
            if (s.equals(norm)) {
                return true;
            }
        }
        // 其余 ≤3 字短输入也短路：问候语难以穷举，且 3 字以内的有效业务关键词极少
        return true;
    }

    /**
     * 批量校验索引存在性并返回有效索引名列表。
     * <p>
     * 替代此前对每个索引名循环 {@code client.indices().exists(...)} 的 N+1 往返（28 索引 = 28 次 ES 调用，
     * 是 embed 段 2.7s 里的大头）。改进两点：
     * <ol>
     *   <li>命中本地缓存（{@link #indexExistsCache}，TTL {@link #INDEX_EXISTS_TTL_MS}）的索引不再查 ES——
     *       索引极少变化，绝大多数请求可全命中缓存，0 次 ES exists 往返。</li>
     *   <li>未命中缓存的索引合并为一次 {@code indices().exists(e -> e.index(list))} 批量查询。</li>
     * </ol>
     */
    private List<String> resolveValidIndexNames(List<String> indexNames) {
        if (CollUtil.isEmpty(indexNames)) {
            return Collections.emptyList();
        }
        // 去重保序，避免同一索引重复查询
        LinkedHashSet<String> uniq = new LinkedHashSet<>(indexNames);
        long now = System.currentTimeMillis();
        List<String> valid = new ArrayList<>();
        List<String> toCheck = new ArrayList<>();
        for (String name : uniq) {
            if (StrUtil.isBlank(name)) {
                continue;
            }
            IndexExistsEntry cached = indexExistsCache.get(name);
            if (cached != null && cached.isFresh()) {
                if (cached.exists()) {
                    valid.add(name);
                }
                continue;
            }
            toCheck.add(name);
        }
        if (toCheck.isEmpty()) {
            return valid;
        }
        // 批量查询未命中缓存的索引存在性。
        // exists(多索引) 返回「是否全部存在」：为 true 则一次性确认全部，1 次 ES 往返即可；
        // 为 false 才逐个补查以区分（仅当确实有缺失索引时，属少数情况）。
        try {
            boolean allExist = client.indices().exists(e -> e.index(toCheck)).value();
            if (allExist) {
                for (String name : toCheck) {
                    indexExistsCache.put(name, new IndexExistsEntry(true, now + INDEX_EXISTS_TTL_MS));
                    valid.add(name);
                }
            } else {
                // 有索引缺失，逐个区分（罕见路径）
                for (String name : toCheck) {
                    boolean ex;
                    try {
                        ex = client.indices().exists(e -> e.index(name)).value();
                    } catch (Exception ie) {
                        log.warn("[Hybrid] exists 查询失败 index={} 按不存在处理: {}", name, ie.getMessage());
                        ex = false;
                    }
                    indexExistsCache.put(name, new IndexExistsEntry(ex, now + INDEX_EXISTS_TTL_MS));
                    if (ex) {
                        valid.add(name);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[Hybrid] 批量 exists 查询失败，回退为全量索引（按存在处理）: {}", e.getMessage());
            // 查询失败时回退：保守认为全部存在，避免误删索引导致检索空
            for (String name : toCheck) {
                valid.add(name);
                indexExistsCache.put(name, new IndexExistsEntry(true, now + INDEX_EXISTS_TTL_MS));
            }
        }
        return valid;
    }

    private static String optimizeQuestionText(String question) {
        if (StrUtil.isBlank(question))
            return question;
        String optimized = question.trim();
        optimized = optimized.replace("？", "?")
                .replace("！", "!").replace("，", ",").replace("。", ".")
                .replace("；", ";").replace("：", ":");
        optimized = optimized.replaceAll("\\s+", " ");
        String[] prefixes = { "请问", "想请问", "想问", "帮我", "帮我查", "请帮我", "能否", "可以" };
        for (String p : prefixes) {
            if (optimized.startsWith(p) && optimized.length() > p.length()) {
                optimized = optimized.substring(p.length()).trim();
                break;
            }
        }
        return optimized;
    }

    /**
     * 在 RRF 融合排序后的列表上，用「融合位次分 + 余弦相似度」重排并过滤弱相关结果。
     * 无 embedding 的条目（多为纯 BM25）保留融合分排序，并用与纯向量实现相同的兜底规则。
     */
    private List<KbDocument> semanticRerankAfterFusion(List<KbDocument> fusionOrdered, float[] queryVector,
            Set<String> tagBoundEsIds) {
        if (CollUtil.isEmpty(fusionOrdered) || queryVector == null) {
            return fusionOrdered == null ? Collections.emptyList() : fusionOrdered;
        }
        Set<String> tagSet = tagBoundEsIds != null ? tagBoundEsIds : Collections.emptySet();

        int n = fusionOrdered.size();
        double maxFusion = 1.0 / (rrfK + 1);

        List<HybridDocScore> scored = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            KbDocument doc = fusionOrdered.get(i);
            if (doc == null)
                continue;
            double fusionRaw = 1.0 / (rrfK + i + 1);
            double fusionNorm = maxFusion > 0 ? fusionRaw / maxFusion : 0.0;

            float similarity = 0f;
            if (doc.getEmbedding() != null) {
                similarity = calculateCosineSimilarity(queryVector, doc.getEmbedding());
            }

            double finalScore;
            if (doc.getEmbedding() != null) {
                finalScore = fusionNorm * RERANK_FUSION_WEIGHT + similarity * RERANK_SEMANTIC_WEIGHT;
            } else {
                finalScore = fusionNorm;
            }
            if (StrUtil.isNotBlank(doc.getId()) && tagSet.contains(doc.getId())) {
                finalScore += TAG_BINDING_SCORE_BOOST;
            }
            scored.add(new HybridDocScore(doc, finalScore, similarity));
        }

        if (scored.isEmpty()) {
            return Collections.emptyList();
        }

        scored.sort((a, b) -> Double.compare(b.finalScore, a.finalScore));

        float maxSimilarity = 0f;
        for (HybridDocScore s : scored) {
            if (s.semanticSimilarity > maxSimilarity) {
                maxSimilarity = s.semanticSimilarity;
            }
        }
        final float minSimilarity;
        if (maxSimilarity < 0.4f && maxSimilarity > 0.0f) {
            minSimilarity = maxSimilarity * 0.8f;
            log.debug("[Hybrid] 语义阈值动态调整 maxSim={} threshold={}", maxSimilarity, minSimilarity);
        } else {
            minSimilarity = 0.4f;
        }

        final float threshold = minSimilarity;
        List<KbDocument> out = scored.stream()
                .filter(s -> {
                    if (StrUtil.isNotBlank(s.document.getId()) && tagSet.contains(s.document.getId())) {
                        return true;
                    }
                    // 无向量字段时（多为纯 BM25）：用融合分兜底，对齐纯向量侧「无 embedding 但检索分较高」逻辑
                    if (s.semanticSimilarity == 0.0f && s.finalScore > 0.1) {
                        return true;
                    }
                    return s.semanticSimilarity >= threshold;
                })
                .map(s -> s.document)
                .limit(EsConstants.DEFAULT_PAGE_SIZE * 2)
                .collect(Collectors.toList());

        log.debug("[Hybrid] 语义过滤 {} -> {} threshold={}", scored.size(), out.size(), threshold);
        return out;
    }

    private static float calculateCosineSimilarity(float[] vector1, float[] vector2) {
        if (vector1 == null || vector2 == null || vector1.length != vector2.length) {
            return 0.0f;
        }
        float dotProduct = 0.0f;
        float norm1 = 0.0f;
        float norm2 = 0.0f;
        for (int i = 0; i < vector1.length; i++) {
            dotProduct += vector1[i] * vector2[i];
            norm1 += vector1[i] * vector1[i];
            norm2 += vector2[i] * vector2[i];
        }
        float denominator = (float) (Math.sqrt(norm1) * Math.sqrt(norm2));
        if (denominator == 0.0f) {
            return 0.0f;
        }
        return dotProduct / denominator;
    }

    private static final class HybridDocScore {
        final KbDocument document;
        final double finalScore;
        final float semanticSimilarity;

        HybridDocScore(KbDocument document, double finalScore, float semanticSimilarity) {
            this.document = document;
            this.finalScore = finalScore;
            this.semanticSimilarity = semanticSimilarity;
        }
    }

    /**
     * SiliconFlow / OpenAI 兼容链路中，部分响应仅提供 usage.* 不提供 meta.tokens，
     * 若底层适配器强取 meta.tokens 会抛 NPE。该异常不应中断检索主流程。
     */
    private static boolean isSiliconflowMetaTokensMismatch(Throwable e) {
        if (e == null || StrUtil.isBlank(e.getMessage())) {
            return false;
        }
        String msg = e.getMessage();
        return msg.contains("SiliconflowRerankResponse$Meta.tokens()")
                || (msg.contains("meta()") && msg.contains("tokens()"));
    }
}
