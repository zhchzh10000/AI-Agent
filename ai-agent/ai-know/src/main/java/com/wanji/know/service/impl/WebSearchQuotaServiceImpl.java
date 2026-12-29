package com.wanji.know.service.impl;

import com.wanji.know.domain.AiWebSearchDeptConfig;
import com.wanji.know.dto.response.WebSearchQuotaResponse;
import com.wanji.know.mapper.AiWebSearchDeptConfigMapper;
import com.wanji.know.mapper.AiWebSearchUsageMapper;
import com.wanji.know.service.IWebSearchQuotaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;

/**
 * 联网检索额度服务：校验、用量记录、部门配置。
 * 凡是联网检索成功的，必须通过 recordUsage 入库到 ai_web_search_usage。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebSearchQuotaServiceImpl implements IWebSearchQuotaService {

    private final AiWebSearchUsageMapper aiWebSearchUsageMapper;
    private final AiWebSearchDeptConfigMapper aiWebSearchDeptConfigMapper;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordUsage(Long userId) {
        if (userId == null) {
            return;
        }
        String yearMonth = YearMonth.now().toString(); // yyyy-MM
        try {
            aiWebSearchUsageMapper.upsertIncrement(userId, yearMonth);
            log.info("联网检索用量已入库 userId={} yearMonth={}", userId, yearMonth);
        } catch (Exception e) {
            log.error("联网检索用量入库失败 userId={} yearMonth={}", userId, yearMonth, e);
            throw e;
        }
    }

    @Override
    public WebSearchQuotaResponse getQuota(Long userId, Long deptId) {
        WebSearchQuotaResponse resp = new WebSearchQuotaResponse();
        if (userId == null || deptId == null) {
            resp.setEnabled(false);
            resp.setCanUse(false);
            resp.setMessage("用户或部门信息缺失");
            return resp;
        }
        AiWebSearchDeptConfig config = aiWebSearchDeptConfigMapper.selectByDeptId(deptId);
        if (config == null || config.getEnabled() == null || config.getEnabled() != 1) {
            resp.setEnabled(false);
            resp.setCanUse(false);
            resp.setMessage("您所在部门暂未开启联网检索");
            return resp;
        }
        resp.setEnabled(true);
        Integer quota = config.getMonthlyQuotaPerUser() != null ? config.getMonthlyQuotaPerUser() : 0;
        resp.setQuota(quota);
        String yearMonth = YearMonth.now().toString();
        Integer used = aiWebSearchUsageMapper.selectUsageCount(userId, yearMonth);
        used = used != null ? used : 0;
        resp.setUsed(used);
        if (quota == 0) {
            resp.setRemaining(-1); // 不限制
            resp.setCanUse(true);
        } else {
            int remaining = Math.max(0, quota - used);
            resp.setRemaining(remaining);
            resp.setCanUse(remaining > 0);
        }
        return resp;
    }

    @Override
    public boolean canUse(Long userId, Long deptId) {
        if (userId == null || deptId == null) {
            return false;
        }
        AiWebSearchDeptConfig config = aiWebSearchDeptConfigMapper.selectByDeptId(deptId);
        if (config == null || config.getEnabled() == null || config.getEnabled() != 1) {
            return false;
        }
        Integer quota = config.getMonthlyQuotaPerUser() != null ? config.getMonthlyQuotaPerUser() : 0;
        if (quota == 0) {
            return true; // 不限制
        }
        String yearMonth = YearMonth.now().toString();
        Integer used = aiWebSearchUsageMapper.selectUsageCount(userId, yearMonth);
        used = used != null ? used : 0;
        return used < quota;
    }

    @Override
    public AiWebSearchDeptConfig getDeptConfig(Long deptId) {
        if (deptId == null) {
            return null;
        }
        return aiWebSearchDeptConfigMapper.selectByDeptId(deptId);
    }

    @Override
    public void saveDeptConfig(Long deptId, Integer enabled, Integer monthlyQuotaPerUser) {
        if (deptId == null) {
            return;
        }
        AiWebSearchDeptConfig existing = aiWebSearchDeptConfigMapper.selectByDeptId(deptId);
        if (existing != null) {
            existing.setEnabled(enabled != null ? enabled : 0);
            existing.setMonthlyQuotaPerUser(monthlyQuotaPerUser != null ? monthlyQuotaPerUser : 0);
            aiWebSearchDeptConfigMapper.updateById(existing);
        } else {
            AiWebSearchDeptConfig config = new AiWebSearchDeptConfig();
            config.setDeptId(deptId);
            config.setEnabled(enabled != null ? enabled : 0);
            config.setMonthlyQuotaPerUser(monthlyQuotaPerUser != null ? monthlyQuotaPerUser : 0);
            aiWebSearchDeptConfigMapper.insert(config);
        }
    }
}
