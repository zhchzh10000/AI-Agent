package com.wanji.know.service;

import java.util.Map;

/**
 * 智能伙伴用户偏好（Redis 持久化）
 */
public interface IPartnerSettingsService {

    Map<String, Object> load(String username);

    void saveSkillModelId(String username, Long skillModelId);

    Long getSkillModelId(String username);
}
