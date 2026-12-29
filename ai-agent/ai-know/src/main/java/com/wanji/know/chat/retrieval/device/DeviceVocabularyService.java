package com.wanji.know.chat.retrieval.device;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.util.AgentKnowledgeIdResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 设备词表与文档标签缓存。
 *
 * <p>数据来源是 {@code ai_documents.tags}。只把符合设备形态的标签当作设备：
 * 以「贴片机 / 印刷机 / 回流炉 / AOI」结尾。这样「SMT设备」「视觉相机类」等标签
 * 不会参与设备匹配，避免泛化词误触发。
 *
 * <p>知识库文档标签极少变化，使用短 TTL 缓存，避免每次检索都查库。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DeviceVocabularyService {

    private static final List<String> DEVICE_SUFFIXES = List.of("贴片机", "印刷机", "回流炉", "AOI");

    private final AiDocumentsMapper aiDocumentsMapper;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final ChatTurnConfig config;

    private final ConcurrentHashMap<String, CacheEntry<List<String>>> vocabularyCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, CacheEntry<Set<String>>> documentTagsCache = new ConcurrentHashMap<>();

    /**
     * 解析本次检索实际使用的二级库 id：
     * 优先使用请求显式选择的库（展开到二级叶子），否则使用智能体绑定的全部二级叶子。
     */
    public List<Long> resolveKnowledgeIds(AiAgent agent, List<Long> selectedKnowledgeIds) {
        if (CollUtil.isNotEmpty(selectedKnowledgeIds)) {
            List<Long> selectedLeaves = AgentKnowledgeIdResolver
                    .filterValidLevel2Ids(aiKnowledgeMapper, selectedKnowledgeIds);
            if (CollUtil.isNotEmpty(selectedLeaves)) {
                return selectedLeaves;
            }
        }
        return AgentKnowledgeIdResolver.resolveRetrievalLeafIds(aiKnowledgeMapper, agent);
    }

    /**
     * 某个知识库集合下的全部设备标签（去重、保持稳定顺序）。
     */
    public List<String> devicesForKnowledgeIds(Collection<Long> knowledgeIds) {
        if (CollUtil.isEmpty(knowledgeIds)) {
            return Collections.emptyList();
        }
        List<Long> ids = knowledgeIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .sorted()
                .collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Collections.emptyList();
        }
        String key = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        long now = System.currentTimeMillis();
        CacheEntry<List<String>> cached = vocabularyCache.get(key);
        if (cached != null && cached.expireAt() > now) {
            return cached.value();
        }
        List<String> devices = new ArrayList<>();
        try {
            List<AiDocuments> documents = aiDocumentsMapper.selectList(
                    new LambdaQueryWrapper<AiDocuments>()
                            .in(AiDocuments::getKnowledgeId, ids)
                            .eq(AiDocuments::getDeleted, 0L)
                            .eq(AiDocuments::getStatus, DocumentStatus.ENABLED.getStatus())
                            .select(AiDocuments::getId, AiDocuments::getTags));
            LinkedHashSet<String> distinct = new LinkedHashSet<>();
            for (AiDocuments document : documents) {
                distinct.addAll(deviceTagsOf(document.getTags()));
            }
            devices = new ArrayList<>(distinct);
        } catch (Exception e) {
            log.warn("[DeviceAware] 加载设备词表失败 knowledgeIds={}: {}", ids, e.getMessage());
        }
        vocabularyCache.put(key, new CacheEntry<>(devices, now + ttlMillis()));
        return devices;
    }

    /**
     * 批量获取文档的设备标签。没有标签、或标签里没有设备形态的文档返回空集合。
     */
    public Map<Long, Set<String>> deviceTagsOfDocuments(Collection<Long> documentIds) {
        if (CollUtil.isEmpty(documentIds)) {
            return Collections.emptyMap();
        }
        long now = System.currentTimeMillis();
        Set<Long> missing = new HashSet<>();
        Map<Long, Set<String>> result = new java.util.HashMap<>();
        for (Long id : documentIds) {
            if (id == null || id <= 0) {
                continue;
            }
            CacheEntry<Set<String>> cached = documentTagsCache.get(id);
            if (cached != null && cached.expireAt() > now) {
                result.put(id, cached.value());
            } else {
                missing.add(id);
            }
        }
        if (!missing.isEmpty()) {
            try {
                List<AiDocuments> documents = aiDocumentsMapper.selectList(
                        new LambdaQueryWrapper<AiDocuments>()
                                .in(AiDocuments::getId, missing)
                                .eq(AiDocuments::getDeleted, 0L)
                                .eq(AiDocuments::getStatus, DocumentStatus.ENABLED.getStatus())
                                .select(AiDocuments::getId, AiDocuments::getTags));
                for (AiDocuments document : documents) {
                    Set<String> tags = deviceTagsOf(document.getTags());
                    documentTagsCache.put(document.getId(), new CacheEntry<>(tags, now + ttlMillis()));
                    result.put(document.getId(), tags);
                }
            } catch (Exception e) {
                log.warn("[DeviceAware] 加载文档标签失败 ids={}: {}", missing, e.getMessage());
            }
            for (Long id : missing) {
                result.putIfAbsent(id, Collections.emptySet());
                documentTagsCache.putIfAbsent(id, new CacheEntry<>(Collections.emptySet(), now + ttlMillis()));
            }
        }
        return result;
    }

    /** 标签是否属于设备形态（避免「SMT设备」这类泛化标签参与匹配）。 */
    public static boolean isDeviceTag(String tag) {
        if (StrUtil.isBlank(tag)) {
            return false;
        }
        String value = tag.trim();
        if (value.length() < 2) {
            return false;
        }
        for (String suffix : DEVICE_SUFFIXES) {
            if (value.toUpperCase(java.util.Locale.ROOT).endsWith(suffix.toUpperCase(java.util.Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> deviceTagsOf(List<String> tags) {
        if (CollUtil.isEmpty(tags)) {
            return Collections.emptySet();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String tag : tags) {
            if (isDeviceTag(tag)) {
                out.add(tag.trim());
            }
        }
        return out;
    }

    private long ttlMillis() {
        int seconds = config.getDeviceAwareRetrieval() == null
                ? 600 : config.getDeviceAwareRetrieval().getVocabularyCacheSeconds();
        return Math.max(60, seconds) * 1000L;
    }

    private record CacheEntry<T>(T value, long expireAt) {
    }
}
