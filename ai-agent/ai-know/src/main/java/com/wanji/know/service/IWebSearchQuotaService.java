package com.wanji.know.service;

import com.wanji.know.dto.response.WebSearchQuotaResponse;

/**
 * 联网检索额度服务
 */
public interface IWebSearchQuotaService {

    /**
     * 获取当前用户本月额度信息
     */
    WebSearchQuotaResponse getQuota(Long userId, Long deptId);

    /**
     * 校验是否可使用：部门已启用且未超限
     */
    boolean canUse(Long userId, Long deptId);

    /**
     * 记录一次成功调用（额度+1）
     */
    void recordUsage(Long userId);

    /**
     * 按部门获取配置（管理员配置用）
     */
    com.wanji.know.domain.AiWebSearchDeptConfig getDeptConfig(Long deptId);

    /**
     * 保存部门配置
     */
    void saveDeptConfig(Long deptId, Integer enabled, Integer monthlyQuotaPerUser);
}
