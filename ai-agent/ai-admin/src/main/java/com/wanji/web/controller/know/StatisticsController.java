package com.wanji.web.controller.know;

import com.alibaba.fastjson2.JSON;
import com.wanji.common.annotation.Log;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.enums.BusinessType;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.ServletUtils;
import com.wanji.common.utils.StringUtils;
import com.wanji.common.utils.poi.ExcelUtil;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.dto.AgentQueryDetailExportVO;
import com.wanji.know.domain.dto.AgentUserGroupStatExportVO;
import com.wanji.know.domain.dto.AgentScoreStatsDTO;
import com.wanji.know.domain.dto.AgentStatsDTO;
import com.wanji.know.domain.dto.FeedbackDetailExportVO;
import com.wanji.know.domain.dto.KnowledgeStatsDTO;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.service.IStatisticsService;
import com.wanji.system.service.ISysDeptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletResponse;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 统计首页 Controller
 */
@Tag(name = "统计首页")
@RestController
@RequiredArgsConstructor
@RequestMapping("/know/statistics")
public class StatisticsController extends BaseController {

    private static final int MAX_DAYS = 365;

    private static final DateTimeFormatter SCORE_DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final DateTimeFormatter SCORE_DATETIME_MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private IStatisticsService statisticsService;

    @Autowired
    private ISysDeptService deptService;

    @Autowired
    private AiAgentMapper aiAgentMapper;

    private List<Long> resolveDeptIds() {
        if (SecurityUtils.isAdmin()) {
            return null;
        }
        Long deptId = SecurityUtils.getDeptId();
        if (deptId == null) {
            return Collections.emptyList();
        }
        return deptService.getDeptAndChildrenIds(deptId);
    }

    /**
     * 文档处理统计的部门作用域：管理员按请求 deptId（含子部门）过滤，为空则全部；普通用户忽略 deptId，强制本部门（含子部门）。
     */
    private List<Long> resolveDocProcessDeptIds(Long deptId) {
        List<Long> scoped = resolveDeptIds();
        if (scoped != null) {
            return scoped;
        }
        return deptId != null ? deptService.getDeptAndChildrenIds(deptId) : null;
    }

    /**
     * 首页「使用率」分子/分母使用的部门范围，需与试运营智能体卡片对齐。
     * <ul>
     *   <li>非管理员：与数据权限 {@link #resolveDeptIds()} 相同。</li>
     *   <li>管理员且只选 1 个智能体：取该智能体归属部门及子部门；分母为该部门树内有效用户数，分子为能匹配 sys_user 且部门在该树内的去重提问用户。</li>
     *   <li>管理员多选或不选智能体：null，分母为全系统人数、分子为全部去重 user_key（可含发布页）。</li>
     * </ul>
     */
    private List<Long> resolveUsageDeptIdsForAgentStats(List<Long> dataScopeDeptIds, List<Long> agentIdList) {
        if (dataScopeDeptIds != null && !dataScopeDeptIds.isEmpty()) {
            return dataScopeDeptIds;
        }
        if (agentIdList != null && agentIdList.size() == 1) {
            AiAgent agent = aiAgentMapper.selectAiAgentById(agentIdList.get(0));
            if (agent != null && agent.getDeptId() != null) {
                return deptService.getDeptAndChildrenIds(agent.getDeptId());
            }
        }
        return null;
    }

    private void validateDateRange(String startDate, String endDate) {
        LocalDate start = LocalDate.parse(startDate);
        LocalDate end = LocalDate.parse(endDate);
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("开始日期不能大于结束日期");
        }
        if (start.plusDays(MAX_DAYS).isBefore(end)) {
            throw new IllegalArgumentException("时间范围不能超过" + MAX_DAYS + "天");
        }
    }

    /** 解析为 LocalDateTime：支持 yyyy-MM-dd（开始默认 00:00:00，结束默认 23:59:59）或 yyyy-MM-dd HH:mm:ss */
    private LocalDateTime parseScoreDateTime(String raw, boolean isEnd) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(s, SCORE_DATETIME);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(s, SCORE_DATETIME_MINUTE);
            } catch (DateTimeParseException ignored2) {
                try {
                    LocalDate d = LocalDate.parse(s);
                    return isEnd ? d.atTime(23, 59, 59) : d.atStartOfDay();
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("无效的时间格式，请使用 yyyy-MM-dd 或 yyyy-MM-dd HH:mm[:ss]");
                }
            }
        }
    }

    private void validateScoreDateTimeRange(LocalDateTime start, LocalDateTime end) {
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("开始时间不能大于结束时间");
        }
        if (start.plusDays(MAX_DAYS).isBefore(end)) {
            throw new IllegalArgumentException("时间范围不能超过" + MAX_DAYS + "天");
        }
    }

    /** 智能体打分统计：缺省为近一月至今，规范化后供 Mapper 直接比较 datetime */
    private String[] normalizeScoreRangeForAgentStats(String startDate, String endDate) {
        LocalDateTime end = parseScoreDateTime(endDate, true);
        LocalDateTime start = parseScoreDateTime(startDate, false);
        if (end == null) {
            end = LocalDateTime.now().withNano(0);
        }
        if (start == null) {
            start = end.minusMonths(1);
        }
        if (start.isAfter(end)) {
            start = end.minusMonths(1);
        }
        validateScoreDateTimeRange(start, end);
        return new String[]{start.format(SCORE_DATETIME), end.format(SCORE_DATETIME)};
    }

    /** 反馈详情：起止必填，支持日期或日期时间 */
    private String[] normalizeScoreRangeRequired(String startDate, String endDate) {
        if (StringUtils.isEmpty(startDate) || StringUtils.isEmpty(endDate)) {
            throw new IllegalArgumentException("开始时间与结束时间不能为空");
        }
        LocalDateTime start = parseScoreDateTime(startDate, false);
        LocalDateTime end = parseScoreDateTime(endDate, true);
        if (start == null || end == null) {
            throw new IllegalArgumentException("开始时间与结束时间不能为空");
        }
        validateScoreDateTimeRange(start, end);
        return new String[]{start.format(SCORE_DATETIME), end.format(SCORE_DATETIME)};
    }

    @Operation(summary = "知识库统计")
    @PreAuthorize("@ss.hasPermi('know:statistics:list') or @ss.hasPermi('know:agent:list')")
    @GetMapping("/knowledge")
    public AjaxResult getKnowledgeStats(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        LocalDate end = endDate != null ? LocalDate.parse(endDate) : LocalDate.now();
        LocalDate start = startDate != null ? LocalDate.parse(startDate) : end.minusMonths(1);
        if (start.isAfter(end)) {
            start = end.minusMonths(1);
        }
        String startStr = start.toString();
        String endStr = end.toString();
        validateDateRange(startStr, endStr);

        List<Long> deptIds = resolveDeptIds();
        KnowledgeStatsDTO data = statisticsService.getKnowledgeStats(startStr, endStr, deptIds);
        return success(data);
    }

    @Operation(summary = "按部门统计知识库文档数（仅管理员）")
    @PreAuthorize("@ss.hasRole('admin')")
    @GetMapping("/knowledge/dept-doc-count")
    public AjaxResult getDeptDocCount() {
        // 管理员 resolveDeptIds() 返回 null = 全部部门；此处接口已 @ss.hasRole('admin') 限定，二次保险
        List<Long> deptIds = resolveDeptIds();
        return success(statisticsService.getDeptDocStats(deptIds));
    }

    @Operation(summary = "文档处理成功/失败总计", description = "管理员可传 deptId 按部门统计，不传则全部部门；普通用户统计本部门（含子部门）")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("/document-process")
    public AjaxResult getDocumentProcessStats(@RequestParam(required = false) Long deptId) {
        return success(statisticsService.getDocumentProcessStats(resolveDocProcessDeptIds(deptId)));
    }

    @Operation(summary = "处理失败文档分页列表", description = "作用域同总计：管理员可传 deptId 按部门，不传则全部；普通用户本部门（含子部门）。支持按名称、类型、知识库（一级/二级）过滤。")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("/documents/failed")
    public AjaxResult getFailedDocuments(@RequestParam(required = false) Long deptId,
                                         @RequestParam(required = false) String title,
                                         @RequestParam(required = false) String docType,
                                         @RequestParam(required = false) Long knowledgeId,
                                         @RequestParam(required = false) Long parentId,
                                         @RequestParam(defaultValue = "1") int pageNum,
                                         @RequestParam(defaultValue = "10") int pageSize) {
        return success(statisticsService.getFailedDocuments(
                resolveDocProcessDeptIds(deptId), title, docType, knowledgeId, parentId, pageNum, pageSize));
    }

    @Operation(summary = "智能体统计")
    @PreAuthorize("@ss.hasPermi('know:statistics:list') or @ss.hasPermi('know:agent:list')")
    @GetMapping("/agent")
    public AjaxResult getAgentStats(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String agentIds) {
        LocalDate end = endDate != null ? LocalDate.parse(endDate) : LocalDate.now();
        LocalDate start = startDate != null ? LocalDate.parse(startDate) : end.minusMonths(1);
        if (start.isAfter(end)) {
            start = end.minusMonths(1);
        }
        String startStr = start.toString();
        String endStr = end.toString();
        validateDateRange(startStr, endStr);

        List<Long> agentIdList = null;
        if (StringUtils.isNotEmpty(agentIds)) {
            agentIdList = java.util.Arrays.stream(agentIds.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(Long::parseLong)
                    .collect(Collectors.toList());
        }

        List<Long> deptIds = resolveDeptIds();
        List<Long> usageDeptIds = resolveUsageDeptIdsForAgentStats(deptIds, agentIdList);
        AgentStatsDTO data = statisticsService.getAgentStats(startStr, endStr, agentIdList, deptIds, usageDeptIds);
        return success(data);
    }

    @Operation(summary = "智能体打分统计（试运营）")
    @PreAuthorize("@ss.hasPermi('know:statistics:list') or @ss.hasPermi('know:agent:list')")
    @GetMapping("/agent/score")
    public AjaxResult getAgentScoreStats(
            @RequestParam Long agentId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        if (agentId == null) {
            return error("agentId不能为空");
        }
        String[] range;
        try {
            range = normalizeScoreRangeForAgentStats(startDate, endDate);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
        String startStr = range[0];
        String endStr = range[1];

        // 获取智能体所属部门，用于计算使用率（该部门有提问的用户/该部门人数）
        List<Long> deptIds = null;
        AiAgent agent = aiAgentMapper.selectAiAgentById(agentId);
        if (agent != null && agent.getDeptId() != null) {
            deptIds = deptService.getDeptAndChildrenIds(agent.getDeptId());
        }

        AgentScoreStatsDTO data = statisticsService.getAgentScoreStats(agentId, startStr, endStr, deptIds);
        return success(data);
    }

    @Operation(summary = "用户提问详情分页（试运营，管理员或部门经理）")
    @PreAuthorize("@ss.hasRole('admin') or @ss.hasRole('leader')")
    @GetMapping("/agent/feedback-details")
    public AjaxResult getFeedbackDetails(
            @RequestParam Long agentId,
            @RequestParam String startDate,
            @RequestParam String endDate,
            @RequestParam(required = false) String satisfaction,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        if (agentId == null) {
            return error("agentId不能为空");
        }
        String[] range;
        try {
            range = normalizeScoreRangeRequired(startDate, endDate);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
        Map<String, Object> data = statisticsService.getFeedbackDetails(agentId, range[0], range[1], satisfaction, pageNum, pageSize);
        return success(data);
    }

    @Log(title = "用户提问详情", businessType = BusinessType.EXPORT)
    @Operation(summary = "用户提问详情导出（试运营，管理员或部门经理）")
    @PreAuthorize("@ss.hasRole('admin') or @ss.hasRole('leader')")
    @PostMapping("/agent/feedback-details/export")
    public void exportFeedbackDetails(
            HttpServletResponse response,
            @RequestParam Long agentId,
            @RequestParam String startDate,
            @RequestParam String endDate,
            @RequestParam(required = false) String satisfaction) {
        if (agentId == null) {
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error("agentId不能为空")));
            return;
        }
        String[] range;
        try {
            range = normalizeScoreRangeRequired(startDate, endDate);
        } catch (IllegalArgumentException e) {
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error(e.getMessage())));
            return;
        }
        List<FeedbackDetailExportVO> list = statisticsService.listFeedbackDetailsForExport(agentId, range[0], range[1], satisfaction);
        ExcelUtil<FeedbackDetailExportVO> util = new ExcelUtil<>(FeedbackDetailExportVO.class);
        util.exportExcel(response, list, "用户提问详情");
    }

    @Operation(summary = "询问统计-用户提问详情分页（试运营/正式，管理员或部门经理）")
    @PreAuthorize("@ss.hasRole('admin') or @ss.hasRole('leader')")
    @GetMapping("/agent/query-details")
    public AjaxResult getAgentQueryDetails(
            @RequestParam Long agentId,
            @RequestParam String startDate,
            @RequestParam String endDate,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        if (agentId == null) {
            return error("agentId不能为空");
        }
        String[] range;
        try {
            range = normalizeScoreRangeRequired(startDate, endDate);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
        Map<String, Object> data = statisticsService.getAgentQueryDetails(agentId, range[0], range[1], pageNum, pageSize);
        return success(data);
    }

    @Log(title = "询问统计用户提问详情", businessType = BusinessType.EXPORT)
    @Operation(summary = "询问统计-用户提问详情导出（试运营/正式，管理员或部门经理）")
    @PreAuthorize("@ss.hasRole('admin') or @ss.hasRole('leader')")
    @PostMapping("/agent/query-details/export")
    public void exportAgentQueryDetails(
            HttpServletResponse response,
            @RequestParam Long agentId,
            @RequestParam String startDate,
            @RequestParam String endDate) {
        if (agentId == null) {
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error("agentId不能为空")));
            return;
        }
        String[] range;
        try {
            range = normalizeScoreRangeRequired(startDate, endDate);
        } catch (IllegalArgumentException e) {
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error(e.getMessage())));
            return;
        }
        List<AgentQueryDetailExportVO> list = statisticsService.listAgentQueryDetailsForExport(agentId, range[0], range[1]);
        ExcelUtil<AgentQueryDetailExportVO> util = new ExcelUtil<>(AgentQueryDetailExportVO.class);
        util.exportExcel(response, list, "询问统计用户提问详情");
    }

    @Operation(summary = "用户分组统计分页（该智能体 + 归属部门/子部门用户：询问次数、数值打分反馈次数，管理员或部门经理）")
    @PreAuthorize("@ss.hasRole('admin') or @ss.hasRole('leader')")
    @GetMapping("/agent/user-group-stats")
    public AjaxResult getAgentUserGroupStats(
            @RequestParam Long agentId,
            @RequestParam String startDate,
            @RequestParam String endDate,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String orderBy,
            @RequestParam(required = false) String orderDir) {
        if (agentId == null) {
            return error("agentId不能为空");
        }
        String[] range;
        try {
            range = normalizeScoreRangeRequired(startDate, endDate);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
        // 与活跃使用率一致：仅统计智能体归属部门及子部门下的用户
        List<Long> deptIds = null;
        AiAgent agent = aiAgentMapper.selectAiAgentById(agentId);
        if (agent != null && agent.getDeptId() != null) {
            deptIds = deptService.getDeptAndChildrenIds(agent.getDeptId());
        }
        Map<String, Object> data = statisticsService.getAgentUserGroupStats(
                agentId, range[0], range[1], deptIds, pageNum, pageSize, orderBy, orderDir);
        return success(data);
    }

    @Log(title = "用户分组统计", businessType = BusinessType.EXPORT)
    @Operation(summary = "用户分组统计导出（试运营/正式，最多 10000 条）")
    @PreAuthorize("@ss.hasRole('admin') or @ss.hasRole('leader')")
    @PostMapping("/agent/user-group-stats/export")
    public void exportAgentUserGroupStats(
            HttpServletResponse response,
            @RequestParam Long agentId,
            @RequestParam String startDate,
            @RequestParam String endDate,
            @RequestParam(required = false) String orderBy,
            @RequestParam(required = false) String orderDir) {
        if (agentId == null) {
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error("agentId不能为空")));
            return;
        }
        String[] range;
        try {
            range = normalizeScoreRangeRequired(startDate, endDate);
        } catch (IllegalArgumentException e) {
            ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error(e.getMessage())));
            return;
        }
        List<Long> deptIds = null;
        AiAgent agent = aiAgentMapper.selectAiAgentById(agentId);
        if (agent != null && agent.getDeptId() != null) {
            deptIds = deptService.getDeptAndChildrenIds(agent.getDeptId());
        }
        List<AgentUserGroupStatExportVO> list = statisticsService.listAgentUserGroupStatsForExport(
                agentId, range[0], range[1], deptIds, orderBy, orderDir);
        ExcelUtil<AgentUserGroupStatExportVO> util = new ExcelUtil<>(AgentUserGroupStatExportVO.class);
        util.exportExcel(response, list, "用户分组统计");
    }
}
