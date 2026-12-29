package com.wanji.web.controller.know;

import com.wanji.common.annotation.Anonymous;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.domain.AiWebSearchDeptConfig;
import com.wanji.know.service.IAiWebSearchDeptConfigService;
import com.wanji.common.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 联网检索相关接口（部门配置、额度查询等）
 */
@Tag(name = "联网检索", description = "部门联网检索配置与额度查询")
@RestController
@RequestMapping("/know/web-search")
@RequiredArgsConstructor
@Slf4j
public class WebSearchController extends BaseController {

    private final IAiWebSearchDeptConfigService webSearchDeptConfigService;

    @Operation(summary = "查询当前用户联网检索额度（已用/额度/剩余）")
    @GetMapping("/quota")
    public AjaxResult getQuota() {
        try {
            Long userId = SecurityUtils.getUserId();
            Long deptId = SecurityUtils.getDeptId();
            Map<String, Object> data = webSearchDeptConfigService.getCurrentUserQuota(userId, deptId);
            return success(data);
        } catch (Exception e) {
            log.warn("quota: 无法获取用户额度（请确认已登录且 Request Headers 含 Authorization: Bearer xxx）. error={}", e.getMessage());
            Map<String, Object> fallback = new HashMap<>();
            fallback.put("canUse", false);
            fallback.put("used", 0);
            fallback.put("quota", 0);
            fallback.put("remaining", 0);
            fallback.put("reason", "未登录或无法获取额度");
            return success(fallback);
        }
    }

    @Operation(summary = "获取部门联网检索配置（管理员）")
    @GetMapping("/dept-config")
    public AjaxResult getDeptConfig(@RequestParam(required = false) Long deptId) {
        if (deptId == null) {
            return error("部门ID不能为空");
        }
        AiWebSearchDeptConfig config = webSearchDeptConfigService.getByDeptId(deptId);
        return success(config);
    }

    @Operation(summary = "批量查询智能体是否支持联网检索（所有用户可见）")
    @GetMapping("/agent-flags")
    public AjaxResult getAgentWebSearchFlags(@RequestParam(value = "agentIds") String agentIdsParam) {
        List<Long> agentIds = new ArrayList<>();
        if (agentIdsParam != null && !agentIdsParam.trim().isEmpty()) {
            for (String s : agentIdsParam.split("[,，\\s]+")) {
                try {
                    agentIds.add(Long.parseLong(s.trim()));
                } catch (NumberFormatException ignored) { }
            }
        }
        Map<Long, Boolean> flags = webSearchDeptConfigService.getAgentWebSearchFlags(agentIds);
        Map<String, Boolean> result = new HashMap<>();
        flags.forEach((k, v) -> result.put(String.valueOf(k), v));
        return success(result);
    }

    @Operation(summary = "保存部门联网检索配置（管理员）")
    @PutMapping("/dept-config")
    public AjaxResult saveDeptConfig(@RequestBody Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> list = (List<Map<String, Object>>) params.get("list");
        if (list == null || list.isEmpty()) {
            return success();
        }
        List<AiWebSearchDeptConfig> configs = new ArrayList<>();
        for (Map<String, Object> item : list) {
            Object deptIdObj = item.get("deptId");
            if (deptIdObj == null || "".equals(deptIdObj.toString().trim())) {
                continue;
            }
            Long deptId = toLong(deptIdObj);
            Integer enabled = toInt(item.get("enabled"), 0);
            Integer monthlyQuotaPerUser = toInt(item.get("monthlyQuotaPerUser"), 0);

            AiWebSearchDeptConfig cfg = new AiWebSearchDeptConfig();
            cfg.setDeptId(deptId);
            cfg.setEnabled(enabled);
            cfg.setMonthlyQuotaPerUser(monthlyQuotaPerUser);
            configs.add(cfg);
        }
        webSearchDeptConfigService.saveBatch(configs);
        return success();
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
