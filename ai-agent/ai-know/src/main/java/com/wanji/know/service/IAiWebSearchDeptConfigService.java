package com.wanji.know.service;

import com.wanji.know.domain.AiWebSearchDeptConfig;

import java.util.List;
import java.util.Map;

/**
 * 联网检索部门配置服务（供 WebSearchController 使用）
 */
public interface IAiWebSearchDeptConfigService {

    /**
     * 获取当前用户额度（用于前端展示与置灰）
     * @return Map: canUse, used, quota, remaining, reason
     */
    Map<String, Object> getCurrentUserQuota(Long userId, Long deptId);

    /**
     * 按部门ID获取配置
     */
    AiWebSearchDeptConfig getByDeptId(Long deptId);

    /**
     * 批量查询智能体是否支持联网检索（按智能体所属部门配置，enabled=1 则支持）
     */
    Map<Long, Boolean> getAgentWebSearchFlags(List<Long> agentIds);

    /**
     * 批量保存部门配置（支持 Map 或 AiWebSearchDeptConfig）
     */
    void saveBatch(List<?> list);
}
