package com.wanji.know.service.impl;

import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiWebSearchDeptConfig;
import com.wanji.know.dto.response.WebSearchQuotaResponse;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiWebSearchDeptConfigMapper;
import com.wanji.know.service.IAiWebSearchDeptConfigService;
import com.wanji.know.service.IWebSearchQuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 联网检索部门配置服务实现
 */
@Service
@RequiredArgsConstructor
public class AiWebSearchDeptConfigServiceImpl implements IAiWebSearchDeptConfigService {

    private final IWebSearchQuotaService webSearchQuotaService;
    private final AiWebSearchDeptConfigMapper deptConfigMapper;
    private final AiAgentMapper aiAgentMapper;

    @Override
    public Map<String, Object> getCurrentUserQuota(Long userId, Long deptId) {
        WebSearchQuotaResponse r = webSearchQuotaService.getQuota(userId, deptId);
        Map<String, Object> m = new HashMap<>();
        m.put("canUse", r.getEnabled());
        m.put("used", r.getUsed());
        m.put("quota", r.getQuota());
        m.put("remaining", r.getRemaining());
        m.put("reason", r.getMessage());
        m.put("message", r.getMessage());
        m.put("enabled", r.getEnabled());
        return m;
    }

    @Override
    public AiWebSearchDeptConfig getByDeptId(Long deptId) {
        return webSearchQuotaService.getDeptConfig(deptId);
    }

    @Override
    public Map<Long, Boolean> getAgentWebSearchFlags(List<Long> agentIds) {
        Map<Long, Boolean> result = new HashMap<>();
        if (agentIds == null || agentIds.isEmpty()) return result;
        for (Long agentId : agentIds) {
            if (agentId == null) continue;
            AiAgent agent = aiAgentMapper.selectById(agentId);
            boolean supported = false;
            if (agent != null && agent.getDeptId() != null) {
                AiWebSearchDeptConfig config = deptConfigMapper.selectByDeptId(agent.getDeptId());
                supported = config != null && config.getEnabled() != null && config.getEnabled() == 1;
            }
            result.put(agentId, supported);
        }
        return result;
    }

    @Override
    public void saveBatch(List<?> list) {
        if (list == null || list.isEmpty()) return;
        for (Object item : list) {
            Long deptId;
            Integer enabled;
            Integer monthlyQuotaPerUser;
            if (item instanceof AiWebSearchDeptConfig) {
                AiWebSearchDeptConfig cfg = (AiWebSearchDeptConfig) item;
                deptId = cfg.getDeptId();
                enabled = cfg.getEnabled();
                monthlyQuotaPerUser = cfg.getMonthlyQuotaPerUser();
            } else if (item instanceof Map) {
                Map<?, ?> m = (Map<?, ?>) item;
                Object deptIdObj = m.get("deptId");
                if (deptIdObj == null || "".equals(String.valueOf(deptIdObj).trim())) continue;
                deptId = toLong(deptIdObj);
                enabled = toInt(m.get("enabled"), 0);
                monthlyQuotaPerUser = toInt(m.get("monthlyQuotaPerUser"), 0);
            } else {
                continue;
            }
            if (deptId == null) continue;
            webSearchQuotaService.saveDeptConfig(deptId, enabled, monthlyQuotaPerUser);
        }
    }

    private static Long toLong(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Number) return ((Number) obj).longValue();
        try {
            return Long.parseLong(obj.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer toInt(Object obj, int defaultValue) {
        if (obj == null) return defaultValue;
        if (obj instanceof Number) return ((Number) obj).intValue();
        try {
            return Integer.parseInt(obj.toString());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
