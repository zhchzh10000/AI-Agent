package com.wanji.know.service.impl;

import com.wanji.common.constant.CacheConstants;
import com.wanji.common.core.redis.RedisCache;
import com.wanji.know.service.ISessionKnowledgeSelectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
/**
 * 会话级知识库选择与联网检索开关（Redis 持久化，不设过期）
 *
 * @author wanji
 */
@Service
@RequiredArgsConstructor
public class SessionKnowledgeSelectionServiceImpl implements ISessionKnowledgeSelectionService {

    private final RedisCache redisCache;

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> loadSelection(Long sessionId) {
        if (sessionId == null) return new HashMap<>();
        String key = CacheConstants.CHAT_KB_SELECTION_KEY + sessionId;
        Object obj = redisCache.getCacheObject(key);
        Map<String, Object> result = new HashMap<>();
        if (obj instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) obj;
            Object idsObj = map.get("selectedKnowledgeIds");
            if (idsObj instanceof List) {
                List<Long> ids = new ArrayList<>();
                for (Object e : (List<?>) idsObj) {
                    if (e instanceof Number) ids.add(((Number) e).longValue());
                }
                result.put("selectedKnowledgeIds", ids);
            } else {
                result.put("selectedKnowledgeIds", List.<Long>of());
            }
            Object web = map.get("enableWebSearch");
            result.put("enableWebSearch", web instanceof Boolean ? web : Boolean.FALSE);
            Object kb = map.get("enableKnowledge");
            if (kb instanceof Boolean) {
                result.put("enableKnowledge", kb);
            } else {
                List<?> ids = (List<?>) result.get("selectedKnowledgeIds");
                result.put("enableKnowledge", ids != null && !ids.isEmpty());
            }
            Object skillKey = map.get("selectedSkillKey");
            if (skillKey != null) {
                result.put("selectedSkillKey", String.valueOf(skillKey));
            }
            Object selectionMode = map.get("selectionMode");
            if (selectionMode != null && !String.valueOf(selectionMode).isBlank()) {
                result.put("selectionMode", String.valueOf(selectionMode).trim());
            }
            result.put("hasSelection", Boolean.TRUE);
        } else if (obj instanceof List) {
            List<Long> ids = new ArrayList<>();
            for (Object e : (List<?>) obj) {
                if (e instanceof Number) ids.add(((Number) e).longValue());
            }
            result.put("selectedKnowledgeIds", ids);
            result.put("enableWebSearch", Boolean.FALSE);
            result.put("enableKnowledge", !ids.isEmpty());
            result.put("hasSelection", Boolean.TRUE);
        }
        return result;
    }

    @Override
    public void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch) {
        saveSelection(sessionId, selectedIds, enableWebSearch, null);
    }

    @Override
    public void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch, Boolean enableKnowledge) {
        saveSelection(sessionId, selectedIds, enableWebSearch, enableKnowledge, null);
    }

    @Override
    public void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch, Boolean enableKnowledge,
            String selectedSkillKey) {
        saveSelection(sessionId, selectedIds, enableWebSearch, enableKnowledge, selectedSkillKey, null);
    }

    @Override
    public void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch, Boolean enableKnowledge,
            String selectedSkillKey, String selectionMode) {
        if (sessionId == null) return;
        String key = CacheConstants.CHAT_KB_SELECTION_KEY + sessionId;
        Map<String, Object> existing = loadSelection(sessionId);
        @SuppressWarnings("unchecked")
        List<Long> ids = selectedIds != null ? selectedIds : (List<Long>) existing.getOrDefault("selectedKnowledgeIds", List.of());
        Boolean web = enableWebSearch != null ? enableWebSearch : (Boolean) existing.getOrDefault("enableWebSearch", Boolean.FALSE);
        Boolean kb = enableKnowledge != null ? enableKnowledge : (Boolean) existing.getOrDefault("enableKnowledge", Boolean.TRUE);
        Map<String, Object> toSave = new HashMap<>();
        toSave.put("selectedKnowledgeIds", ids != null ? ids : List.<Long>of());
        toSave.put("enableWebSearch", Boolean.TRUE.equals(web));
        toSave.put("enableKnowledge", Boolean.TRUE.equals(kb));
        if (selectedSkillKey != null) {
            if (selectedSkillKey.isBlank()) {
                toSave.remove("selectedSkillKey");
            } else {
                toSave.put("selectedSkillKey", selectedSkillKey.trim());
            }
        } else {
            Object existingSkill = existing.get("selectedSkillKey");
            if (existingSkill != null && !String.valueOf(existingSkill).isBlank()) {
                toSave.put("selectedSkillKey", String.valueOf(existingSkill).trim());
            }
        }
        // 通用智能体三态：ALL/EXPLICIT/NONE；普通智能体继续不写该字段
        Object existingMode = existing.get("selectionMode");
        String mode = selectionMode != null ? selectionMode
                : (existingMode != null ? String.valueOf(existingMode) : null);
        if (mode != null && !mode.isBlank()) {
            toSave.put("selectionMode", mode.trim());
        }
        redisCache.setCacheObject(key, toSave);
    }
}
