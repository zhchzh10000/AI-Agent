package com.wanji.know.chat.retrieval;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.chat.retrieval.device.DeviceAwareRetrievalPolicy;
import com.wanji.know.chat.retrieval.device.DeviceDocumentFilter;
import com.wanji.know.chat.retrieval.device.DeviceIntent;
import com.wanji.know.chat.retrieval.device.DeviceIntentResolver;
import com.wanji.know.chat.retrieval.device.DeviceVocabularyService;
import com.wanji.know.chat.turn.ChatTurnPlan;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.dto.response.KbDocumentResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 保守自适应检索：锚定模式仅 Working Set；全库模式单路 ES；锚定为空时自动降级全库。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatKnowledgeOrchestrator {

    private final ChatKnowledgeSearchService knowledgeSearchService;
    private final ChatTurnConfig config;
    private final DeviceAwareRetrievalPolicy deviceAwareRetrievalPolicy;
    private final DeviceVocabularyService deviceVocabularyService;
    private final DeviceIntentResolver deviceIntentResolver;
    private final DeviceDocumentFilter deviceDocumentFilter;

    public List<KbDocumentResponse> retrieve(AiAgent agent, ChatTurnPlan plan, List<Long> selectedKnowledgeIds) {
        return retrieve(agent, plan, selectedKnowledgeIds, null, false, null, null);
    }

    /** 向后兼容：6 参数版本，不收集检索分段统计。 */
    public List<KbDocumentResponse> retrieve(
            AiAgent agent, ChatTurnPlan plan, List<Long> selectedKnowledgeIds,
            String retrievalQueryOverride, boolean skipWorkingSet, List<String> fallbackQueries) {
        return retrieve(agent, plan, selectedKnowledgeIds, retrievalQueryOverride, skipWorkingSet, fallbackQueries,
                null, null);
    }

    /** 向后兼容：7 参数版本（带 statsSink，无进度回调）。 */
    public List<KbDocumentResponse> retrieve(
            AiAgent agent, ChatTurnPlan plan, List<Long> selectedKnowledgeIds,
            String retrievalQueryOverride, boolean skipWorkingSet, List<String> fallbackQueries,
            RetrievalStageStats statsSink) {
        return retrieve(agent, plan, selectedKnowledgeIds, retrievalQueryOverride, skipWorkingSet, fallbackQueries,
                statsSink, null);
    }

    /**
     * @param retrievalQueryOverride 非空时替代 {@link ChatTurnPlan#primaryRetrievalQuery()} 用于 ES 检索
     * @param skipWorkingSet         为 true 时不补拉 Working Set，仅 ES 新鲜检索
     * @param fallbackQueries        首轮无命中时的备用 query（附件报警码等）
     * @param statsSink              非空时接收 ES 命中数/rerank 保留数等，供 SSE retrieval_done 回显
     * @param progressSink           非空时检索各段边界 emit {@link StageEvent}，边检索边推 SSE
     */
    public List<KbDocumentResponse> retrieve(
            AiAgent agent,
            ChatTurnPlan plan,
            List<Long> selectedKnowledgeIds,
            String retrievalQueryOverride,
            boolean skipWorkingSet,
            List<String> fallbackQueries,
            RetrievalStageStats statsSink,
            Consumer<StageEvent> progressSink) {
        if (plan == null || CollUtil.isEmpty(selectedKnowledgeIds)) {
            return List.of();
        }

        String query = StrUtil.isNotBlank(retrievalQueryOverride)
                ? retrievalQueryOverride.trim()
                : plan.primaryRetrievalQuery();
        if (StrUtil.isBlank(query)) {
            return List.of();
        }

        // 设备意图：首次检索已在 ChatKnowledgeSearchService 内完成扩展与过滤；
        // 这里只处理 Working Set 合并，避免把上一轮其他设备的文档带回来。
        List<Long> resolvedKnowledgeIds = deviceVocabularyService
                .resolveKnowledgeIds(agent, selectedKnowledgeIds);
        boolean deviceAware = deviceAwareRetrievalPolicy.isEnabled(agent, resolvedKnowledgeIds);
        DeviceIntent deviceIntent = deviceAware
                ? deviceIntentResolver.resolve(query, resolvedKnowledgeIds)
                : DeviceIntent.none();

        // 无 Working Set 时同步检索：避免再套一层 supplyAsync + 独立超时。
        // 实测冷启动 embed+rerank 偶发刚过 10s 完成，内层超时会把已查出的结果直接丢弃，
        // 表现为「新会话首问 kb=0、同问第二轮命中」（外层 Pipeline 已有总超时）。
        boolean needWorking = !skipWorkingSet && CollUtil.isNotEmpty(plan.getWorkingDocIds());
        if (!needWorking) {
            List<KbDocumentResponse> searched = knowledgeSearchService.search(
                    agent, query, selectedKnowledgeIds, fallbackQueries, statsSink, progressSink);
            List<KbDocumentResponse> limited = limitDocs(searched);
            if (skipWorkingSet) {
                log.debug("[KB] orchestrator skipWS es={} merged={}",
                        CollUtil.size(searched), limited.size());
            }
            return limited;
        }

        CompletableFuture<List<KbDocumentResponse>> searchFuture = CompletableFuture.supplyAsync(
                () -> knowledgeSearchService.search(agent, query, selectedKnowledgeIds, fallbackQueries,
                        statsSink, progressSink));
        CompletableFuture<List<KbDocumentResponse>> workingFuture = CompletableFuture.supplyAsync(
                () -> fetchWorkingSet(agent, plan, selectedKnowledgeIds, query));

        // 不设内层超时：由 Pipeline 统一卡总时长；此处 join 以便合并两侧结果。
        try {
            CompletableFuture.allOf(searchFuture, workingFuture).join();
        } catch (Exception e) {
            log.warn("[KB] orchestrator 并行检索异常，保留已完成结果: {}", e.getMessage());
        }

        List<KbDocumentResponse> searched = searchFuture.isDone() ? searchFuture.join() : List.of();
        List<KbDocumentResponse> working = workingFuture.isDone() ? workingFuture.join() : List.of();
        return mergeResults(working, searched, deviceIntent);
    }

    private List<KbDocumentResponse> fetchWorkingSet(
            AiAgent agent, ChatTurnPlan plan, List<Long> selectedKnowledgeIds, String query) {
        if (CollUtil.isEmpty(plan.getWorkingDocIds())) {
            return List.of();
        }
        return knowledgeSearchService.fetchWorkingSet(
                agent, selectedKnowledgeIds, plan.getWorkingDocIds(), config.getWorkingSetMaxDocs(), query);
    }

    /**
     * 合并 Working Set 与新检索命中。
     * 同一文档同时出现在两侧时，以「新检索命中」为准——命中块才是回答当前问题所需的内容；
     * Working Set 仅作为未命中文档的上下文补位。
     *
     * 不可用"保留更长内容"来合并：单页 docx（如表格清单类）所有 chunk 都是 page=1，
     * Working Set 的 LIMIT 3 取到的是封面块，且每块都带「标题：…\n」前缀，拼接后往往比真正命中的
     * 表格行块更长，会把命中块顶成封面，导致模型看不到命中的内容（表现为"文件里有但没检索出来"）。
     * summary/章节扩窗由 Pipeline 在合并后再次 expandDocumentContext 补足，此处命中优先不损失该能力。
     */
    private List<KbDocumentResponse> mergeResults(
            List<KbDocumentResponse> workingSet, List<KbDocumentResponse> searchResults,
            DeviceIntent deviceIntent) {
        LinkedHashMap<Long, KbDocumentResponse> byDocId = new LinkedHashMap<>();
        for (KbDocumentResponse r : workingSet) {
            putPreferLongerContent(byDocId, r);
        }
        for (KbDocumentResponse r : searchResults) {
            if (r == null || r.getDocumentId() == null) {
                continue;
            }
            // 命中块为空时保留工作集已有内容，避免空内容覆盖
            if (StrUtil.isBlank(r.getContent())) {
                continue;
            }
            byDocId.put(r.getDocumentId(), r);
        }
        List<KbDocumentResponse> merged = byDocId.values().stream().collect(Collectors.toList());
        if (deviceIntent != null && deviceIntent.hasDevice()) {
            merged = deviceDocumentFilter.filter(merged, deviceIntent);
        }
        return limitDocs(merged);
    }

    private static void putPreferLongerContent(LinkedHashMap<Long, KbDocumentResponse> byDocId, KbDocumentResponse r) {
        if (r == null || r.getDocumentId() == null) {
            return;
        }
        KbDocumentResponse existing = byDocId.get(r.getDocumentId());
        if (existing == null || StrUtil.length(r.getContent()) > StrUtil.length(existing.getContent())) {
            byDocId.put(r.getDocumentId(), r);
        }
    }

    private List<KbDocumentResponse> limitDocs(List<KbDocumentResponse> docs) {
        if (CollUtil.isEmpty(docs)) {
            return List.of();
        }
        return docs.stream()
                .limit(Math.max(1, config.getMaxKbDocuments()))
                .collect(Collectors.toList());
    }
}
