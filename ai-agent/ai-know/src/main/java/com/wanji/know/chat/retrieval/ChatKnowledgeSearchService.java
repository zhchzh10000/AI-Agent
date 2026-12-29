package com.wanji.know.chat.retrieval;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.chat.retrieval.device.DeviceAwareRetrievalPolicy;
import com.wanji.know.chat.retrieval.device.DeviceDocumentFilter;
import com.wanji.know.chat.retrieval.device.DeviceIntent;
import com.wanji.know.chat.retrieval.device.DeviceIntentResolver;
import com.wanji.know.chat.retrieval.device.DeviceQueryExpander;
import com.wanji.know.chat.turn.ChatDocumentQueryIntent;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.chat.retrieval.RetrievalStageStats;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.mapper.AiChunksMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.mapper.AiKnowledgeShareDeptMapper;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IAiSearchService;
import com.wanji.know.util.AgentKnowledgeIdResolver;
import com.wanji.know.util.KnowledgeShareAccessHelper;
import com.wanji.know.util.RetrievalLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 知识库检索与 Working Set 补拉（从 AiChatServiceImpl 抽取，供多轮 Pipeline 复用）。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChatKnowledgeSearchService {

    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final AiKnowledgeShareDeptMapper knowledgeShareDeptMapper;
    private final IAiSearchService aiSearchService;
    private final IAiDocumentsService aiDocumentsService;
    private final AiChunksMapper aiChunksMapper;
    private final ElasticsearchClient elasticsearchClient;
    private final ChatTurnConfig turnConfig;
    private final DeviceAwareRetrievalPolicy deviceAwareRetrievalPolicy;
    private final DeviceIntentResolver deviceIntentResolver;
    private final DeviceQueryExpander deviceQueryExpander;
    private final DeviceDocumentFilter deviceDocumentFilter;

    public List<KbDocumentResponse> search(AiAgent agent, String question, List<Long> selectedKnowledgeIds) {
        return search(agent, question, selectedKnowledgeIds, null, null, null);
    }

    public List<KbDocumentResponse> search(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries) {
        return search(agent, question, selectedKnowledgeIds, fallbackQueries, null, null);
    }

    public List<KbDocumentResponse> search(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries,
            RetrievalStageStats statsSink) {
        return search(agent, question, selectedKnowledgeIds, fallbackQueries, statsSink, null);
    }

    /**
     * @param statsSink     非空时，检索过程中的 ES 命中数 / rerank 输入保留数 / 是否短路 会写入其中，
     *                      供上层 SSE retrieval_done 事件回显「检索 N 条 → 筛出 M 条」。
     * @param progressSink  非空时，检索各段边界（ES 命中、rerank 前后）emit {@link StageEvent}，边检索边推 SSE。
     */
    public List<KbDocumentResponse> search(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries,
            RetrievalStageStats statsSink, Consumer<StageEvent> progressSink) {
        return doSearch(agent, question, selectedKnowledgeIds, fallbackQueries, statsSink, progressSink, true, true);
    }

    /** 带“知识库范围已校验”标记的检索入口；GENERAL 预授权分支失败关闭用。 */
    public List<KbDocumentResponse> search(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries,
            RetrievalStageStats statsSink, Consumer<StageEvent> progressSink, boolean scopeValidated) {
        return doSearch(agent, question, selectedKnowledgeIds, fallbackQueries, statsSink, progressSink, true,
                scopeValidated);
    }

    public List<KbDocumentResponse> search(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, boolean scopeValidated) {
        return doSearch(agent, question, selectedKnowledgeIds, null, null, null, true, scopeValidated);
    }

    public List<KbDocumentResponse> search(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries,
            boolean scopeValidated) {
        return doSearch(agent, question, selectedKnowledgeIds, fallbackQueries, null, null, true, scopeValidated);
    }

    /**
     * 不启用设备感知检索的检索入口。
     * <p>模板字段逐字段检索默认走这里，避免字段文本（如「生产日期」）被设备词误过滤。
     */
    public List<KbDocumentResponse> searchWithoutDeviceAwareness(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds) {
        return doSearch(agent, question, selectedKnowledgeIds, null, null, null, false, true);
    }

    public List<KbDocumentResponse> searchWithoutDeviceAwareness(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, boolean scopeValidated) {
        return doSearch(agent, question, selectedKnowledgeIds, null, null, null, false, scopeValidated);
    }

    /**
     * 不启用设备感知检索的检索入口（带 fallback / 统计）。
     */
    public List<KbDocumentResponse> searchWithoutDeviceAwareness(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries,
            RetrievalStageStats statsSink, Consumer<StageEvent> progressSink) {
        return doSearch(agent, question, selectedKnowledgeIds, fallbackQueries, statsSink, progressSink, false, true);
    }

    public List<KbDocumentResponse> searchWithoutDeviceAwareness(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries,
            RetrievalStageStats statsSink, Consumer<StageEvent> progressSink, boolean scopeValidated) {
        return doSearch(agent, question, selectedKnowledgeIds, fallbackQueries, statsSink, progressSink, false,
                scopeValidated);
    }

    private List<KbDocumentResponse> doSearch(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds, List<String> fallbackQueries,
            RetrievalStageStats statsSink, Consumer<StageEvent> progressSink, boolean deviceAwareAllowed,
            boolean scopeValidated) {
        final long kbTotalStart = System.nanoTime();
        try {
            if (StrUtil.isBlank(question)) {
                return new ArrayList<>();
            }
            List<String> indexNames = resolveIndexNames(agent, selectedKnowledgeIds, scopeValidated);
            if (CollUtil.isEmpty(indexNames)) {
                log.info("[KB] 跳过 ES 检索：解析索引为空 agentId={} selectedIds={} knowIds={}",
                        agent != null ? agent.getId() : null, selectedKnowledgeIds,
                        agent != null ? StrUtil.blankToDefault(agent.getKnowIds(), "(empty)") : "(no agent)");
                return new ArrayList<>();
            }

            if (statsSink != null) {
                statsSink.reset();
            }
            List<Long> resolvedKnowledgeIds = toKnowledgeIds(indexNames);
            boolean deviceAware = deviceAwareAllowed
                    && deviceAwareRetrievalPolicy.isEnabled(agent, resolvedKnowledgeIds);
            DeviceIntent deviceIntent = DeviceIntent.none();
            String originalQuery = question.trim();
            String usedQuery = originalQuery;
            if (deviceAware) {
                deviceIntent = deviceIntentResolver.resolve(originalQuery, resolvedKnowledgeIds);
                usedQuery = deviceQueryExpander.expand(originalQuery, deviceIntent);
            }
            // 扩展检索无命中时回退原问题，避免设备词扩展把召回打没
            List<String> effectiveFallbackQueries = new ArrayList<>();
            if (!usedQuery.equals(originalQuery)) {
                effectiveFallbackQueries.add(originalQuery);
            }
            if (CollUtil.isNotEmpty(fallbackQueries)) {
                effectiveFallbackQueries.addAll(fallbackQueries);
            }

            List<KbDocument> kbDocuments = aiSearchService.search(indexNames, usedQuery, statsSink, progressSink);
            int esHits = CollUtil.size(kbDocuments);
            int fallbackUsed = 0;

            if (CollUtil.isEmpty(kbDocuments) && CollUtil.isNotEmpty(effectiveFallbackQueries)) {
                int tried = 0;
                for (String fallback : effectiveFallbackQueries) {
                    if (StrUtil.isBlank(fallback) || fallback.trim().equals(usedQuery)) {
                        continue;
                    }
                    tried++;
                    String fb = fallback.trim();
                    if (statsSink != null) {
                        statsSink.reset();
                    }
                    kbDocuments = aiSearchService.search(indexNames, fb, statsSink, progressSink);
                    if (CollUtil.isNotEmpty(kbDocuments)) {
                        usedQuery = fb;
                        esHits = kbDocuments.size();
                        fallbackUsed = tried;
                        break;
                    }
                }
            }

            if (CollUtil.isEmpty(kbDocuments)) {
                logKbSearchSummary(indexNames.size(), usedQuery, 0, 0,
                        msSince(kbTotalStart, kbTotalStart), fallbackUsed, effectiveFallbackQueries);
                return new ArrayList<>();
            }
            List<KbDocumentResponse> out = assembleSearchResults(kbDocuments, indexNames);
            if (deviceAware && deviceIntent.hasDevice()) {
                int before = out.size();
                out = deviceDocumentFilter.filter(out, deviceIntent);
                log.info("[DeviceAware] agentId={} kb={} query=\"{}\" devices={} expanded={} before={} after={}",
                        agent == null ? null : agent.getId(), resolvedKnowledgeIds,
                        RetrievalLog.brief(usedQuery), deviceIntent.devices(),
                        !usedQuery.equals(originalQuery), before, out.size());
            }
            logKbSearchSummary(indexNames.size(), usedQuery, esHits, out.size(),
                    msSince(kbTotalStart, kbTotalStart), fallbackUsed, effectiveFallbackQueries);
            return out;
        } catch (Exception e) {
            log.error("[KB] 检索失败 ms={}", msSince(kbTotalStart, kbTotalStart), e);
            return new ArrayList<>();
        }
    }

    /**
     * 按文档 ID 补拉上一轮命中的 chunk（追问 Working Set，走 DB+ES ids 查询，不走向量检索）。
     */
    public List<KbDocumentResponse> fetchWorkingSet(
            AiAgent agent, List<Long> selectedKnowledgeIds, List<Long> documentIds, int maxDocs) {
        return fetchWorkingSet(agent, selectedKnowledgeIds, documentIds, maxDocs, null);
    }

    /**
     * @param query 非空且为章节/总结类问法时，按关键词或概览策略扩窗，而非仅取前 3 页
     */
    public List<KbDocumentResponse> fetchWorkingSet(
            AiAgent agent, List<Long> selectedKnowledgeIds, List<Long> documentIds, int maxDocs, String query) {
        if (CollUtil.isEmpty(documentIds)) {
            return List.of();
        }
        List<String> indexNames = resolveIndexNames(agent, selectedKnowledgeIds, true);
        if (CollUtil.isEmpty(indexNames)) {
            return List.of();
        }
        List<Long> limited = documentIds.stream().filter(id -> id != null && id > 0).distinct()
                .limit(Math.max(1, maxDocs))
                .collect(Collectors.toList());

        Map<Long, AiDocuments> docMeta = aiDocumentsService.listByIds(limited).stream()
                .filter(d -> DocumentStatus.ENABLED.getStatus().equals(d.getStatus()))
                .collect(Collectors.toMap(AiDocuments::getId, d -> d, (a, b) -> a));
        if (docMeta.isEmpty()) {
            return List.of();
        }

        if (StrUtil.isNotBlank(query) && ChatDocumentQueryIntent.needsDocumentExpand(query)) {
            List<KbDocumentResponse> stubs = new ArrayList<>();
            for (Long docId : limited) {
                AiDocuments meta = docMeta.get(docId);
                if (meta == null) {
                    continue;
                }
                KbDocumentResponse stub = newStubResponse(docId, meta.getTitle());
                stubs.add(stub);
            }
            List<KbDocumentResponse> expanded = expandDocumentContext(stubs, indexNames, query);
            log.info("[WorkingSet] chapterExpand req={} out={}", limited.size(), expanded.size());
            return expanded;
        }

        Set<String> esDocIds = new LinkedHashSet<>();
        Map<Long, List<Integer>> docPages = new HashMap<>();
        for (Long docId : limited) {
            if (!docMeta.containsKey(docId)) {
                continue;
            }
            List<AiChunks> chunks = aiChunksMapper.selectList(
                    new LambdaQueryWrapper<AiChunks>()
                            .eq(AiChunks::getDocumentId, docId)
                            .isNotNull(AiChunks::getEsDocId)
                            .orderByAsc(AiChunks::getPageNumber)
                            .last("LIMIT 3"));
            List<Integer> pages = new ArrayList<>();
            for (AiChunks c : chunks) {
                if (StrUtil.isNotBlank(c.getEsDocId())) {
                    esDocIds.add(c.getEsDocId());
                    pages.add(c.getPageNumber() != null ? c.getPageNumber() : 1);
                }
            }
            if (!pages.isEmpty()) {
                docPages.put(docId, pages);
            }
        }
        if (esDocIds.isEmpty()) {
            return List.of();
        }

        List<KbDocument> fromEs = batchGetKbDocumentsFromEs(new ArrayList<>(esDocIds), indexNames);
        Map<String, KbDocument> esMap = fromEs.stream()
                .filter(d -> d != null && StrUtil.isNotBlank(d.getId()))
                .collect(Collectors.toMap(KbDocument::getId, d -> d, (a, b) -> a));

        List<KbDocumentResponse> out = new ArrayList<>();
        for (Long docId : limited) {
            AiDocuments meta = docMeta.get(docId);
            if (meta == null) {
                continue;
            }
            List<AiChunks> chunks = aiChunksMapper.selectList(
                    new LambdaQueryWrapper<AiChunks>()
                            .eq(AiChunks::getDocumentId, docId)
                            .isNotNull(AiChunks::getEsDocId)
                            .orderByAsc(AiChunks::getPageNumber)
                            .last("LIMIT 3"));
            List<KbDocumentResponse> pagesForMerge = new ArrayList<>();
            for (AiChunks c : chunks) {
                KbDocument kb = esMap.get(c.getEsDocId());
                if (kb == null) {
                    continue;
                }
                enrichPageNumber(kb, c);
                KbDocumentResponse resp = new KbDocumentResponse(kb);
                resp.setTitle(meta.getTitle());
                resp.setDocumentId(docId);
                pagesForMerge.add(resp);
            }
            KbDocumentResponse merged = CollUtil.isNotEmpty(pagesForMerge) ? mergePagesContent(pagesForMerge) : null;
            if (merged != null) {
                out.add(merged);
            }
        }
        log.info("[WorkingSet] req={} out={}", limited.size(), out.size());
        return out;
    }

    private static List<Long> toKnowledgeIds(List<String> indexNames) {
        if (CollUtil.isEmpty(indexNames)) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String name : indexNames) {
            if (StrUtil.isBlank(name)) {
                continue;
            }
            try {
                ids.add(Long.parseLong(name.trim()));
            } catch (NumberFormatException ignored) {
                // ES 索引名不是知识库 id 时忽略，不影响原检索
            }
        }
        return ids;
    }

    private void logKbSearchSummary(
            int indexCount, String query, int esHits, int docs, long ms,
            int fallbackUsed, List<String> fallbackQueries) {
        String fb = "";
        if (fallbackUsed > 0) {
            fb = " fallback#" + fallbackUsed;
        } else if (esHits == 0 && CollUtil.isNotEmpty(fallbackQueries)) {
            fb = " fallback=0/" + fallbackQueries.size();
        }
        log.info("[KB] indices={} query=\"{}\" esHits={} docs={} ms={}{}",
                indexCount, RetrievalLog.brief(query), esHits, docs, ms, fb);
    }

    private List<KbDocumentResponse> assembleSearchResults(
            List<KbDocument> kbDocuments, List<String> indexNames) {
        List<String> esDocIds = kbDocuments.stream()
                .map(KbDocument::getId)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .collect(Collectors.toList());

        Map<String, AiDocuments> documentsMap = aiDocumentsService.getDocumentsByEsIds(esDocIds);
        documentsMap = documentsMap.entrySet().stream()
                .filter(e -> DocumentStatus.ENABLED.getStatus().equals(e.getValue().getStatus()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        Map<String, Integer> esIdToPage = lookupPageNumbersByEsIds(esDocIds);

        // 同文档：累积所有命中页及其邻页（p±2），供后续一次合并
        Map<Long, Set<Integer>> documentIdToPageNumbers = new HashMap<>();
        LinkedHashSet<Long> docOrder = new LinkedHashSet<>();
        Map<Long, AiDocuments> docIdToMeta = new HashMap<>();
        for (KbDocument kbDoc : kbDocuments) {
            AiDocuments doc = documentsMap.get(kbDoc.getId());
            if (doc == null) {
                continue;
            }
            Integer pageNum = kbDoc.getPageNumber();
            if (pageNum == null && StrUtil.isNotBlank(kbDoc.getId())) {
                pageNum = esIdToPage.get(kbDoc.getId());
                if (pageNum != null) {
                    kbDoc.setPageNumber(pageNum);
                }
            }
            if (pageNum == null) {
                continue;
            }
            Long docId = doc.getId();
            docOrder.add(docId);
            docIdToMeta.put(docId, doc);
            int p = pageNum;
            documentIdToPageNumbers
                    .computeIfAbsent(docId, k -> new HashSet<>())
                    .addAll(Arrays.asList(Math.max(1, p - 2), Math.max(1, p - 1), p, p + 1, p + 2));
        }

        if (documentIdToPageNumbers.isEmpty()) {
            List<KbDocumentResponse> fallback = new ArrayList<>();
            for (KbDocument kbDoc : kbDocuments) {
                AiDocuments doc = documentsMap.get(kbDoc.getId());
                if (doc == null) {
                    continue;
                }
                KbDocumentResponse r = new KbDocumentResponse(kbDoc);
                r.setTitle(doc.getTitle());
                r.setDocumentId(doc.getId());
                fallback.add(r);
            }
            Set<Long> seen = new LinkedHashSet<>();
            return fallback.stream()
                    .filter(r -> r.getDocumentId() != null && seen.add(r.getDocumentId()))
                    .limit(10)
                    .collect(Collectors.toList());
        }

        int maxPages = Math.max(3, turnConfig.getMaxPagesPerDocumentMerge());
        for (Map.Entry<Long, Set<Integer>> e : documentIdToPageNumbers.entrySet()) {
            if (e.getValue().size() <= maxPages) {
                continue;
            }
            List<Integer> sorted = new ArrayList<>(e.getValue());
            Collections.sort(sorted);
            e.setValue(new HashSet<>(sorted.subList(0, maxPages)));
        }

        Map<String, long[]> esDocIdToDocPage = new HashMap<>();
        Set<String> allNeededEsIds = new HashSet<>();
        for (Map.Entry<Long, Set<Integer>> e : documentIdToPageNumbers.entrySet()) {
            Long docId = e.getKey();
            List<Integer> pages = new ArrayList<>(e.getValue());
            List<AiChunks> chunks = aiChunksMapper.selectList(
                    new LambdaQueryWrapper<AiChunks>()
                            .eq(AiChunks::getDocumentId, docId)
                            .in(AiChunks::getPageNumber, pages)
                            .isNotNull(AiChunks::getEsDocId)
                            .orderByAsc(AiChunks::getId));
            for (AiChunks c : chunks) {
                if (StrUtil.isNotBlank(c.getEsDocId())) {
                    esDocIdToDocPage.put(c.getEsDocId(),
                            new long[] { docId, c.getPageNumber() != null ? c.getPageNumber() : 0 });
                    allNeededEsIds.add(c.getEsDocId());
                }
            }
        }

        Map<String, KbDocument> esDocIdToKbDoc = new HashMap<>();
        for (KbDocument kbDoc : kbDocuments) {
            if (StrUtil.isNotBlank(kbDoc.getId())) {
                esDocIdToKbDoc.put(kbDoc.getId(), kbDoc);
            }
        }
        List<String> missingEsIds = allNeededEsIds.stream()
                .filter(id -> !esDocIdToKbDoc.containsKey(id))
                .collect(Collectors.toList());
        if (CollUtil.isNotEmpty(missingEsIds)) {
            for (KbDocument d : batchGetKbDocumentsFromEs(missingEsIds, indexNames)) {
                if (d != null && StrUtil.isNotBlank(d.getId())) {
                    esDocIdToKbDoc.put(d.getId(), d);
                }
            }
        }

        // 本次检索真正命中的 chunk（rerank 最终结果）。同一 (doc,page) 可能汇聚到多个 chunk——
        // 典型场景：POI 解析的 docx 不带真实页码、所有 chunk 都是 page=1，整篇会聚到同一个 key。
        // 旧逻辑按 key 只保留 1 块（命中覆盖），会把大量命中/正文块折叠成单块（常是空标题/封面），
        // 导致「检索命中了但模型看不到正文」。改为在 key 内累积全部块（命中块优先，其余按序补），
        // 再合并；用 maxPagesPerDocumentMerge 作单篇块数上限防上下文爆炸。
        Set<String> hitEsIds = kbDocuments.stream()
                .map(KbDocument::getId)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toSet());
        Map<String, List<KbDocument>> docPageToKbDocs = new LinkedHashMap<>();
        for (Map.Entry<String, long[]> entry : esDocIdToDocPage.entrySet()) {
            KbDocument kbDoc = esDocIdToKbDoc.get(entry.getKey());
            if (kbDoc == null) {
                continue;
            }
            long[] dp = entry.getValue();
            String key = dp[0] + "_" + dp[1];
            List<KbDocument> bucket = docPageToKbDocs.computeIfAbsent(key, k -> new ArrayList<>());
            if (hitEsIds.contains(entry.getKey())) {
                bucket.add(0, kbDoc); // 命中块排首，避免被后续填充块挤出块数上限
            } else {
                bucket.add(kbDoc);
            }
        }

        int maxBlocks = Math.max(1, turnConfig.getMaxPagesPerDocumentMerge());
        // 按首次命中顺序，每篇文档合并其全部累积页（同一页内多块一并合并）
        List<KbDocumentResponse> out = new ArrayList<>();
        for (Long docId : docOrder) {
            AiDocuments doc = docIdToMeta.get(docId);
            Set<Integer> pageSet = documentIdToPageNumbers.get(docId);
            if (doc == null || CollUtil.isEmpty(pageSet)) {
                continue;
            }
            List<Integer> sortedPages = new ArrayList<>(pageSet);
            Collections.sort(sortedPages);
            List<KbDocumentResponse> pagesForMerge = new ArrayList<>();
            for (int page : sortedPages) {
                List<KbDocument> pageKbs = docPageToKbDocs.get(docId + "_" + page);
                if (pageKbs == null) {
                    continue;
                }
                for (KbDocument pageKb : pageKbs) {
                    if (pagesForMerge.size() >= maxBlocks) {
                        break;
                    }
                    KbDocumentResponse resp = new KbDocumentResponse(pageKb);
                    resp.setTitle(doc.getTitle());
                    resp.setDocumentId(docId);
                    pagesForMerge.add(resp);
                }
            }
            KbDocumentResponse merged = CollUtil.isNotEmpty(pagesForMerge)
                    ? mergePagesContent(pagesForMerge) : null;
            if (merged != null) {
                out.add(merged);
            }
            log.info("[KB] doc={} blocks={} chars={}", docId, pagesForMerge.size(),
                    merged != null ? merged.getContent().length() : 0);
        }
        return out;
    }

    /**
     * 总结/章节类问法：对 Top 命中文档扩窗（概览、关键词定向或顺序拉取）。
     */
    public List<KbDocumentResponse> expandDocumentsForSummary(
            List<KbDocumentResponse> hits, List<String> indexNames) {
        return expandDocumentContext(hits, indexNames, null);
    }

    /**
     * 按问法对命中文档扩窗：章节概览拉 substantive 页；含章节名/详细说明则关键词定向；纯总结从第 1 页顺序拉。
     */
    public List<KbDocumentResponse> expandDocumentContext(
            List<KbDocumentResponse> hits, List<String> indexNames, String question) {
        ChatTurnConfig.DocSummaryExpand cfg = turnConfig.getDocSummaryExpand();
        if (cfg == null || !cfg.isEnabled() || CollUtil.isEmpty(hits)) {
            return hits;
        }
        if (StrUtil.isNotBlank(question) && !ChatDocumentQueryIntent.needsDocumentExpand(question)) {
            return hits;
        }
        int maxDocs = Math.max(1, cfg.getMaxDocs());
        int maxPages = Math.max(1, cfg.getMaxPagesPerDoc());
        int maxChars = Math.max(2000, cfg.getMaxCharsPerDoc());
        List<String> idxs = indexNames != null ? indexNames : List.of();

        List<String> chapterKeywords = StrUtil.isNotBlank(question)
                ? ChatDocumentQueryIntent.extractChapterKeywords(question) : List.of();
        boolean overview = StrUtil.isNotBlank(question)
                && ChatDocumentQueryIntent.isChapterOverviewQuery(question);
        boolean summaryOnly = StrUtil.isNotBlank(question)
                && ChatDocumentQueryIntent.isSummaryQuery(question)
                && !overview
                && chapterKeywords.isEmpty();

        List<KbDocumentResponse> out = new ArrayList<>(hits);
        int expanded = 0;
        for (int i = 0; i < out.size() && expanded < maxDocs; i++) {
            KbDocumentResponse hit = out.get(i);
            if (hit == null || hit.getDocumentId() == null) {
                continue;
            }
            KbDocumentResponse full;
            if (CollUtil.isNotEmpty(chapterKeywords)) {
                full = loadDocumentWindowByKeywords(
                        hit.getDocumentId(), hit.getTitle(), idxs, chapterKeywords, maxPages, maxChars);
            } else if (overview) {
                full = loadDocumentOverviewWindow(hit.getDocumentId(), hit.getTitle(), idxs, maxPages, maxChars);
            } else if (summaryOnly || StrUtil.isBlank(question)) {
                full = loadDocumentWindow(hit.getDocumentId(), hit.getTitle(), idxs, maxPages, maxChars);
            } else {
                full = loadDocumentOverviewWindow(hit.getDocumentId(), hit.getTitle(), idxs, maxPages, maxChars);
            }
            if (full != null && StrUtil.isNotBlank(full.getContent())
                    && full.getContent().length() > StrUtil.length(hit.getContent())) {
                out.set(i, full);
                expanded++;
                log.info("[KB] 文档扩窗 docId={} title=\"{}\" mode={} chars={}",
                        hit.getDocumentId(), RetrievalLog.brief(hit.getTitle()),
                        CollUtil.isNotEmpty(chapterKeywords) ? "keyword"
                                : (overview ? "overview" : "sequential"),
                        full.getContent().length());
            }
        }
        return out;
    }

    private static final int MIN_SUBSTANTIVE_BODY_CHARS = 40;
    private static final int KEYWORD_NEIGHBOR_PAGES = 2;

    /**
     * 章节概览：保留目录页 + 所有正文页（跳过仅含章节扉页的短块），按页序合并。
     */
    public KbDocumentResponse loadDocumentOverviewWindow(
            Long documentId, String title, List<String> indexNames, int maxPages, int maxChars) {
        if (documentId == null) {
            return null;
        }
        List<AiChunks> allChunks = aiChunksMapper.selectList(
                new LambdaQueryWrapper<AiChunks>()
                        .eq(AiChunks::getDocumentId, documentId)
                        .isNotNull(AiChunks::getEsDocId)
                        .orderByAsc(AiChunks::getPageNumber));
        if (CollUtil.isEmpty(allChunks)) {
            return null;
        }
        LinkedHashSet<Integer> targetPages = new LinkedHashSet<>();
        for (AiChunks c : allChunks) {
            int page = c.getPageNumber() != null ? c.getPageNumber() : 1;
            String body = stripTitlePrefix(resolveChunkPlain(c, null));
            if (body.contains("目录") || (body.contains("第一章") && body.contains("第二章"))) {
                targetPages.add(page);
            } else if (body.length() >= MIN_SUBSTANTIVE_BODY_CHARS) {
                targetPages.add(page);
            }
            if (targetPages.size() >= maxPages) {
                break;
            }
        }
        if (targetPages.isEmpty()) {
            return loadDocumentWindow(documentId, title, indexNames, maxPages, maxChars);
        }
        return loadDocumentPages(documentId, title, indexNames, new ArrayList<>(targetPages), maxChars);
    }

    /**
     * 按章节关键词定向拉页：命中页 ± 邻页。
     */
    public KbDocumentResponse loadDocumentWindowByKeywords(
            Long documentId, String title, List<String> indexNames, List<String> keywords,
            int maxPages, int maxChars) {
        if (documentId == null || CollUtil.isEmpty(keywords)) {
            return null;
        }
        List<AiChunks> allChunks = aiChunksMapper.selectList(
                new LambdaQueryWrapper<AiChunks>()
                        .eq(AiChunks::getDocumentId, documentId)
                        .isNotNull(AiChunks::getEsDocId)
                        .orderByAsc(AiChunks::getPageNumber));
        if (CollUtil.isEmpty(allChunks)) {
            return null;
        }
        LinkedHashSet<Integer> targetPages = new LinkedHashSet<>();
        for (AiChunks c : allChunks) {
            String plain = resolveChunkPlain(c, null);
            String body = stripTitlePrefix(plain);
            boolean matched = false;
            for (String kw : keywords) {
                if (StrUtil.isBlank(kw)) {
                    continue;
                }
                if (plain.contains(kw) || body.contains(kw)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                continue;
            }
            int page = c.getPageNumber() != null ? c.getPageNumber() : 1;
            for (int d = -KEYWORD_NEIGHBOR_PAGES; d <= KEYWORD_NEIGHBOR_PAGES; d++) {
                targetPages.add(Math.max(1, page + d));
            }
        }
        if (targetPages.isEmpty()) {
            return loadDocumentOverviewWindow(documentId, title, indexNames, maxPages, maxChars);
        }
        List<Integer> sorted = new ArrayList<>(targetPages);
        Collections.sort(sorted);
        if (sorted.size() > maxPages) {
            sorted = sorted.subList(0, maxPages);
        }
        return loadDocumentPages(documentId, title, indexNames, sorted, maxChars);
    }

    private KbDocumentResponse loadDocumentPages(
            Long documentId, String title, List<String> indexNames, List<Integer> pages, int maxChars) {
        if (documentId == null || CollUtil.isEmpty(pages)) {
            return null;
        }
        List<AiChunks> chunks = aiChunksMapper.selectList(
                new LambdaQueryWrapper<AiChunks>()
                        .eq(AiChunks::getDocumentId, documentId)
                        .in(AiChunks::getPageNumber, pages)
                        .isNotNull(AiChunks::getEsDocId)
                        .orderByAsc(AiChunks::getPageNumber));
        if (CollUtil.isEmpty(chunks)) {
            return null;
        }
        List<String> esIds = chunks.stream()
                .map(AiChunks::getEsDocId)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toList());
        Map<String, KbDocument> byEsId = loadEsDocumentsByIds(esIds, indexNames);
        List<KbDocumentResponse> pageResponses = new ArrayList<>();
        int used = 0;
        for (AiChunks c : chunks) {
            String body = resolveChunkPlain(c, byEsId.get(c.getEsDocId()));
            if (StrUtil.isBlank(body)) {
                continue;
            }
            if (used > 0 && used + body.length() > maxChars) {
                break;
            }
            KbDocument kb = byEsId.getOrDefault(c.getEsDocId(), new KbDocument());
            if (StrUtil.isBlank(kb.getContent())) {
                kb.setId(c.getEsDocId());
                kb.setContent(body);
                kb.setPageNumber(c.getPageNumber());
                kb.setStatus(DocumentStatus.ENABLED.getStatus());
            }
            KbDocumentResponse resp = new KbDocumentResponse(kb);
            resp.setDocumentId(documentId);
            resp.setTitle(title);
            pageResponses.add(resp);
            used += body.length();
        }
        return mergePagesContent(pageResponses);
    }

    private Map<String, KbDocument> loadEsDocumentsByIds(List<String> esIds, List<String> indexNames) {
        Map<String, KbDocument> byEsId = new HashMap<>();
        if (CollUtil.isNotEmpty(indexNames) && CollUtil.isNotEmpty(esIds)) {
            for (KbDocument d : batchGetKbDocumentsFromEs(esIds, indexNames)) {
                if (d != null && StrUtil.isNotBlank(d.getId())) {
                    byEsId.put(d.getId(), d);
                }
            }
        }
        return byEsId;
    }

    private Map<String, Integer> lookupPageNumbersByEsIds(List<String> esDocIds) {
        if (CollUtil.isEmpty(esDocIds)) {
            return Map.of();
        }
        List<AiChunks> rows = aiChunksMapper.selectList(
                new LambdaQueryWrapper<AiChunks>()
                        .in(AiChunks::getEsDocId, esDocIds)
                        .select(AiChunks::getEsDocId, AiChunks::getPageNumber));
        Map<String, Integer> out = new HashMap<>();
        for (AiChunks c : rows) {
            if (StrUtil.isNotBlank(c.getEsDocId()) && c.getPageNumber() != null) {
                out.put(c.getEsDocId(), c.getPageNumber());
            }
        }
        return out;
    }

    private static void enrichPageNumber(KbDocument kb, AiChunks chunk) {
        if (kb == null || kb.getPageNumber() != null) {
            return;
        }
        if (chunk != null && chunk.getPageNumber() != null) {
            kb.setPageNumber(chunk.getPageNumber());
        }
    }

    private static KbDocumentResponse newStubResponse(Long documentId, String title) {
        KbDocumentResponse stub = new KbDocumentResponse();
        stub.setDocumentId(documentId);
        stub.setTitle(title);
        return stub;
    }

    private static String resolveChunkPlain(AiChunks chunk, KbDocument esDoc) {
        if (esDoc != null && StrUtil.isNotBlank(esDoc.getContent())) {
            return esDoc.getContent();
        }
        return chunk != null ? chunk.getContentPlain() : "";
    }

    private static String stripTitlePrefix(String content) {
        if (StrUtil.isBlank(content)) {
            return "";
        }
        String s = content.trim();
        if (!s.startsWith("标题：")) {
            return s;
        }
        int nl = s.indexOf('\n');
        if (nl > 0) {
            return s.substring(nl + 1).trim();
        }
        int space = s.indexOf(' ', 3);
        if (space > 0 && space + 1 < s.length()) {
            return s.substring(space + 1).trim();
        }
        return s;
    }

    /**
     * 按页序加载文档窗口（用于总结扩窗）。优先用 ai_chunks + ES 正文。
     */
    public KbDocumentResponse loadDocumentWindow(
            Long documentId, String title, List<String> indexNames, int maxPages, int maxChars) {
        if (documentId == null) {
            return null;
        }
        List<AiChunks> chunks = aiChunksMapper.selectList(
                new LambdaQueryWrapper<AiChunks>()
                        .eq(AiChunks::getDocumentId, documentId)
                        .isNotNull(AiChunks::getEsDocId)
                        .orderByAsc(AiChunks::getPageNumber)
                        .last("LIMIT " + Math.max(1, maxPages)));
        if (CollUtil.isEmpty(chunks)) {
            return null;
        }
        List<String> esIds = chunks.stream()
                .map(AiChunks::getEsDocId)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toList());
        Map<String, KbDocument> byEsId = loadEsDocumentsByIds(esIds, indexNames);
        List<KbDocumentResponse> pages = new ArrayList<>();
        int used = 0;
        for (AiChunks c : chunks) {
            String body = resolveChunkPlain(c, byEsId.get(c.getEsDocId()));
            if (StrUtil.isBlank(body)) {
                continue;
            }
            if (used > 0 && used + body.length() > maxChars) {
                break;
            }
            KbDocument kb = byEsId.get(c.getEsDocId());
            if (kb == null) {
                kb = new KbDocument();
                kb.setId(c.getEsDocId());
                kb.setContent(body);
                kb.setPageNumber(c.getPageNumber());
                kb.setStatus(DocumentStatus.ENABLED.getStatus());
            }
            KbDocumentResponse resp = new KbDocumentResponse(kb);
            resp.setDocumentId(documentId);
            resp.setTitle(title);
            pages.add(resp);
            used += body.length();
        }
        return mergePagesContent(pages);
    }

    /** 解析当前智能体勾选知识库对应的 ES 索引名（供扩窗批量取正文）。 */
    public List<String> resolveIndexNamesPublic(AiAgent agent, List<Long> selectedKnowledgeIds) {
        return resolveIndexNames(agent, selectedKnowledgeIds, true);
    }

    public List<String> resolveIndexNamesPublic(AiAgent agent, List<Long> selectedKnowledgeIds,
            boolean scopeValidated) {
        return resolveIndexNames(agent, selectedKnowledgeIds, scopeValidated);
    }

    private List<String> resolveIndexNames(AiAgent agent, List<Long> selectedKnowledgeIds, boolean scopeValidated) {
        if (CollUtil.isEmpty(selectedKnowledgeIds)) {
            return Collections.emptyList();
        }
        // GENERAL 预授权 ID 分支：selectedKnowledgeIds 已由 AccessibleKnowledgeResolver 校验，
        // 此处不再按 agent.dept_id 判定共享权限，只校验库存在、level=2、未删除。
        if (agent != null
                && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())
                && com.wanji.know.constant.AgentScopeMode.DYNAMIC.equals(agent.getScopeMode())) {
            if (!scopeValidated) {
                log.error("[KB] GENERAL 预授权分支缺少范围校验标记，拒绝检索 agentId={} selectedIds={}",
                        agent.getId(), selectedKnowledgeIds);
                return Collections.emptyList();
            }
            return resolvePreauthorizedGeneralIndexes(selectedKnowledgeIds);
        }
        List<Long> requestedIds = new ArrayList<>(selectedKnowledgeIds);
        Set<Long> agentBoundIds = AgentKnowledgeIdResolver.resolveAgentBoundKnowIdSet(aiKnowledgeMapper, agent);

        List<Long> knowIdList;
        if (agent != null && StrUtil.isNotBlank(agent.getKnowIds())) {
            List<Long> allKnowIdList = new ArrayList<>(AgentKnowledgeIdResolver.parseBoundKnowIdSet(agent));
            List<Long> expanded = expandSelectedKnowIdsToBoundLeaves(agent, selectedKnowledgeIds, allKnowIdList);
            knowIdList = expanded.stream()
                    .filter(id -> id != null && id > 0)
                    .distinct()
                    .collect(Collectors.toList());
            if (CollUtil.isEmpty(knowIdList)) {
                knowIdList = new ArrayList<>(agentBoundIds);
            }
            if (CollUtil.isEmpty(knowIdList)) {
                knowIdList = AgentKnowledgeIdResolver.resolveRetrievalLeafIds(aiKnowledgeMapper, agent);
                if (CollUtil.isNotEmpty(knowIdList)) {
                    log.info("[KB] 请求的 selectedIds 未匹配绑定范围，已回退智能体全部二级库 agentId={} reqIds={} fallbackCount={}",
                            agent.getId(), requestedIds, knowIdList.size());
                }
            }
        } else {
            knowIdList = AgentKnowledgeIdResolver.filterValidLevel2Ids(aiKnowledgeMapper, requestedIds);
        }
        if (CollUtil.isEmpty(knowIdList)) {
            knowIdList = AgentKnowledgeIdResolver.filterValidLevel2Ids(aiKnowledgeMapper, requestedIds);
        }
        if (CollUtil.isEmpty(knowIdList)) {
            log.info("[KB] 跳过 ES 检索：无有效二级库 agentId={} selectedIds={} knowIds={}",
                    agent != null ? agent.getId() : null, requestedIds,
                    agent != null ? StrUtil.blankToDefault(agent.getKnowIds(), "(empty)") : "(no agent)");
            return Collections.emptyList();
        }
        List<AiKnowledge> existingKnowledges = aiKnowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, knowIdList));
        if (CollUtil.isEmpty(existingKnowledges)) {
            log.info("[KB] 跳过 ES 检索：库 ID 在 DB 不存在 agentId={} knowIdList={}",
                    agent != null ? agent.getId() : null, knowIdList);
            return Collections.emptyList();
        }
        Long agentDeptId = agent != null ? agent.getDeptId() : null;
        final List<Long> knowIdListFinal = knowIdList;
        final Set<Long> agentBoundIdsFinal = agentBoundIds;
        List<String> indexNames = existingKnowledges.stream()
                .filter(k -> KnowledgeShareAccessHelper.allowsAgentRetrieval(
                        k,
                        agentDeptId,
                        selectShareDeptIdsSafe(k.getId()),
                        CollUtil.isNotEmpty(agentBoundIdsFinal)
                                ? agentBoundIdsFinal.contains(k.getId())
                                : knowIdListFinal.contains(k.getId())))
                .map(AiKnowledge::getId)
                .filter(id -> id != null)
                .map(String::valueOf)
                .collect(Collectors.toList());
        if (CollUtil.isEmpty(indexNames) && CollUtil.isNotEmpty(knowIdList)) {
            log.info("[KB] 绑定库均无检索权限 agentId={} deptId={} knowIdList={} agentBound={}",
                    agent != null ? agent.getId() : null, agentDeptId, knowIdList, agentBoundIds);
        } else if (CollUtil.isNotEmpty(indexNames)) {
            log.info("[KB] 解析 ES 索引 agentId={} indexCount={} selectedCount={}",
                    agent != null ? agent.getId() : null, indexNames.size(), requestedIds.size());
        }
        return indexNames;
    }

    /**
     * GENERAL 预授权 ID 分支：ID 必须已由 AccessibleKnowledgeResolver 按当前用户校验，
     * 这里只做存在性、二级库和逻辑删除过滤，不按 agent.dept_id 二次判定共享权限。
     */
    private List<String> resolvePreauthorizedGeneralIndexes(List<Long> selectedKnowledgeIds) {
        List<Long> ids = selectedKnowledgeIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Collections.emptyList();
        }
        List<AiKnowledge> existing = aiKnowledgeMapper.selectList(new LambdaQueryWrapper<AiKnowledge>()
                .in(AiKnowledge::getId, ids)
                .eq(AiKnowledge::getLevel, 2));
        return existing.stream()
                .map(AiKnowledge::getId)
                .filter(id -> id != null)
                .map(String::valueOf)
                .distinct()
                .toList();
    }

    private List<Long> selectShareDeptIdsSafe(Long knowledgeId) {
        try {
            return knowledgeShareDeptMapper.selectDeptIdsByKnowledgeId(knowledgeId);
        } catch (Exception e) {
            log.warn("[KB] 读取共享部门失败 knowledgeId={}: {}", knowledgeId, e.getMessage());
            return List.of();
        }
    }

    private List<Long> expandSelectedKnowIdsToBoundLeaves(
            AiAgent agent, List<Long> selectedIds, List<Long> allKnowIdList) {
        if (CollUtil.isEmpty(selectedIds) || CollUtil.isEmpty(allKnowIdList)) {
            return selectedIds;
        }
        List<AiKnowledge> boundRows = aiKnowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, allKnowIdList));
        Map<Long, AiKnowledge> byId = boundRows.stream()
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toMap(AiKnowledge::getId, k -> k, (a, b) -> a));

        LinkedHashSet<Long> out = new LinkedHashSet<>();
        for (Long sel : selectedIds) {
            if (sel == null || sel <= 0) {
                continue;
            }
            AiKnowledge node = aiKnowledgeMapper.selectById(sel);
            if (node == null) {
                continue;
            }
            if (Integer.valueOf(1).equals(node.getLevel())) {
                for (Long leafId : allKnowIdList) {
                    AiKnowledge leaf = byId.get(leafId);
                    if (leaf != null && Integer.valueOf(2).equals(leaf.getLevel()) && sel.equals(leaf.getParentId())) {
                        out.add(leafId);
                    }
                }
            } else if (Integer.valueOf(2).equals(node.getLevel())) {
                if (allKnowIdList.contains(sel)) {
                    out.add(sel);
                } else if (node.getParentId() != null && allKnowIdList.contains(node.getParentId())) {
                    // 智能体绑定一级库、检索范围是二级叶子库（ensureKnowledgeSelection 补全）时仍算命中
                    out.add(sel);
                }
            } else if (allKnowIdList.contains(sel)) {
                out.add(sel);
            }
        }
        return new ArrayList<>(out);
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
                co.elastic.clients.elasticsearch._types.query_dsl.Query idsQuery = co.elastic.clients.elasticsearch._types.query_dsl.Query
                        .of(q -> q.ids(ids -> ids.values(batchIds)));
                SearchResponse<KbDocument> response = elasticsearchClient.search(s -> s
                        .index(indexNames)
                        .query(idsQuery)
                        .size(batchIds.size()),
                        KbDocument.class);
                for (co.elastic.clients.elasticsearch.core.search.Hit<KbDocument> hit : response.hits().hits()) {
                    KbDocument doc = hit.source();
                    if (doc != null) {
                        doc.setId(hit.id());
                        results.add(doc);
                    }
                }
            }
            enrichPageNumbersFromDb(results);
            return results;
        } catch (Exception e) {
            log.error("从ES批量查询KbDocument失败", e);
            return Collections.emptyList();
        }
    }

    private void enrichPageNumbersFromDb(List<KbDocument> docs) {
        if (CollUtil.isEmpty(docs)) {
            return;
        }
        List<String> needIds = docs.stream()
                .filter(d -> d != null && d.getPageNumber() == null && StrUtil.isNotBlank(d.getId()))
                .map(KbDocument::getId)
                .distinct()
                .collect(Collectors.toList());
        if (CollUtil.isEmpty(needIds)) {
            return;
        }
        Map<String, Integer> pages = lookupPageNumbersByEsIds(needIds);
        for (KbDocument d : docs) {
            if (d != null && d.getPageNumber() == null && StrUtil.isNotBlank(d.getId())) {
                Integer page = pages.get(d.getId());
                if (page != null) {
                    d.setPageNumber(page);
                }
            }
        }
    }

    private KbDocumentResponse mergePagesContent(List<KbDocumentResponse> pages) {
        if (CollUtil.isEmpty(pages)) {
            return null;
        }
        KbDocumentResponse first = pages.get(0);
        StringBuilder content = new StringBuilder();
        // 仅在页码变化时打印「第N页」分隔，避免单页 docx（全 chunk 同页）在每块间重复刷「第1页」噪音；
        // 同页多块之间用空行分隔即可。
        Integer lastPage = null;
        boolean firstBlock = true;
        for (KbDocumentResponse page : pages) {
            if (StrUtil.isBlank(page.getContent())) {
                continue;
            }
            Integer thisPage = page.getPageNumber();
            boolean samePage = lastPage != null && thisPage != null && thisPage.equals(lastPage);
            if (!firstBlock) {
                if (samePage) {
                    content.append("\n\n");
                } else {
                    content.append("\n\n--- 第").append(thisPage != null ? thisPage : 0).append("页 ---\n\n");
                }
            }
            firstBlock = false;
            if (thisPage != null) {
                lastPage = thisPage;
            }
            content.append(page.getContent());
        }
        KbDocument mergedKb = new KbDocument();
        mergedKb.setId(first.getId());
        mergedKb.setPageNumber(first.getPageNumber());
        mergedKb.setStatus(first.getStatus());
        mergedKb.setContent(content.toString());
        KbDocumentResponse merged = new KbDocumentResponse(mergedKb);
        merged.setDocumentId(first.getDocumentId());
        merged.setTitle(first.getTitle());
        return merged;
    }

    private static long msSince(long startNanos, long endNanos) {
        return (endNanos - startNanos) / 1_000_000L;
    }
}
