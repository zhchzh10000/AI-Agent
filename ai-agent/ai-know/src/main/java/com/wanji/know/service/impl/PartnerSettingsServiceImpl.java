package com.wanji.know.service.impl;

import com.wanji.common.constant.CacheConstants;
import com.wanji.common.core.redis.RedisCache;
import com.wanji.know.service.IPartnerSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PartnerSettingsServiceImpl implements IPartnerSettingsService {

    private final RedisCache redisCache;

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> load(String username) {
        Map<String, Object> result = new HashMap<>();
        result.put("skillModelId", getSkillModelId(username));
        return result;
    }

    @Override
    public void saveSkillModelId(String username, Long skillModelId) {
        if (username == null || username.isBlank()) {
            return;
        }
        String key = CacheConstants.PARTNER_USER_SETTINGS_KEY + username;
        Map<String, Object> toSave = new HashMap<>();
        Object existing = redisCache.getCacheObject(key);
        if (existing instanceof Map) {
            toSave.putAll((Map<String, Object>) existing);
        }
        if (skillModelId == null) {
            toSave.remove("skillModelId");
        } else {
            toSave.put("skillModelId", skillModelId);
        }
        redisCache.setCacheObject(key, toSave);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Long getSkillModelId(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        String key = CacheConstants.PARTNER_USER_SETTINGS_KEY + username;
        Object obj = redisCache.getCacheObject(key);
        if (obj instanceof Map) {
            Object id = ((Map<String, Object>) obj).get("skillModelId");
            if (id instanceof Number) {
                return ((Number) id).longValue();
            }
        }
        return null;
    }
}
