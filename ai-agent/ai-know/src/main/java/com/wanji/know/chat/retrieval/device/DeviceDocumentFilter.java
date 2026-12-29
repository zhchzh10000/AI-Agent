package com.wanji.know.chat.retrieval.device;

import cn.hutool.core.collection.CollUtil;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.dto.response.KbDocumentResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按设备标签过滤检索结果。
 *
 * <p>过滤策略：
 * <ul>
 *   <li>文档没有设备标签（数据缺失）→ 保留并 warn，避免因标签问题误杀；</li>
 *   <li>文档设备标签与问题命中的设备有交集 → 保留；</li>
 *   <li>其他 → 丢弃。</li>
 * </ul>
 *
 * <p>过滤后为空时按 {@code empty-strategy} 处理：
 * {@code empty}（默认）返回空，让模型回答「未找到该设备资料」；
 * {@code fallback} 回退未过滤结果并 warn。
 *
 * <p>必须同时作用于首次检索、Working Set 合并、会话检索缓存合并三处，
 * 否则上一轮其他设备的文档会重新混入。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DeviceDocumentFilter {

    private final DeviceVocabularyService vocabularyService;
    private final ChatTurnConfig config;

    public List<KbDocumentResponse> filter(List<KbDocumentResponse> documents, DeviceIntent intent) {
        if (CollUtil.isEmpty(documents) || intent == null || !intent.hasDevice()) {
            return documents;
        }
        Collection<Long> documentIds = documents.stream()
                .map(KbDocumentResponse::getDocumentId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        Map<Long, Set<String>> tagsByDocument = vocabularyService.deviceTagsOfDocuments(documentIds);

        List<KbDocumentResponse> kept = new ArrayList<>(documents.size());
        int missingTags = 0;
        int filtered = 0;
        for (KbDocumentResponse document : documents) {
            Long documentId = document.getDocumentId();
            if (documentId == null) {
                // 没有 documentId 无法判断设备，保留，避免误杀
                kept.add(document);
                continue;
            }
            Set<String> documentDevices = tagsByDocument.getOrDefault(documentId, Set.of());
            if (documentDevices.isEmpty()) {
                missingTags++;
                kept.add(document);
                continue;
            }
            if (intersects(documentDevices, intent.devices())) {
                kept.add(document);
            } else {
                filtered++;
            }
        }

        if (kept.isEmpty()) {
            String strategy = config.getDeviceAwareRetrieval() == null
                    ? "empty" : config.getDeviceAwareRetrieval().getEmptyStrategy();
            if ("fallback".equalsIgnoreCase(strategy)) {
                log.warn("[DeviceAware] 过滤后为空，按 fallback 回退未过滤结果 devices={} before={}",
                        intent.devices(), documents.size());
                return documents;
            }
            log.info("[DeviceAware] 过滤后为空，按 empty 返回空 devices={} before={}",
                    intent.devices(), documents.size());
            return List.of();
        }

        log.info("[DeviceAware] filter devices={} before={} after={} filtered={} missingTags={}",
                intent.devices(), documents.size(), kept.size(), filtered, missingTags);
        return kept;
    }

    private static boolean intersects(Set<String> left, Set<String> right) {
        if (CollUtil.isEmpty(left) || CollUtil.isEmpty(right)) {
            return false;
        }
        for (String value : left) {
            if (right.contains(value)) {
                return true;
            }
        }
        return false;
    }
}
