package com.wanji.know.service.impl;

import com.wanji.know.domain.dto.AgentQueryDetailDTO;
import com.wanji.know.domain.dto.AgentQueryDetailExportVO;
import com.wanji.know.domain.dto.AgentUserGroupStatDTO;
import com.wanji.know.domain.dto.AgentUserGroupStatExportVO;
import com.wanji.know.domain.dto.AgentScoreStatsDTO;
import com.wanji.know.domain.dto.AgentStatsDTO;
import com.wanji.know.domain.dto.DeptDocCountDTO;
import com.wanji.know.domain.dto.DocumentProcessStatsDTO;
import com.wanji.know.domain.dto.FailedDocumentDTO;
import com.wanji.know.domain.dto.FeedbackDetailDTO;
import com.wanji.know.domain.dto.FeedbackDetailExportVO;
import com.wanji.know.domain.dto.KnowledgeStatsDTO;
import com.wanji.know.mapper.StatisticsMapper;
import com.wanji.know.service.IStatisticsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 统计 Service 实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StatisticsServiceImpl implements IStatisticsService {

    private static final int FEEDBACK_DETAILS_EXPORT_MAX_ROWS = 10000;

    private static final int USER_GROUP_EXPORT_MAX_ROWS = 10000;

    private final StatisticsMapper statisticsMapper;

    @Override
    public KnowledgeStatsDTO getKnowledgeStats(String startDate, String endDate, List<Long> deptIds) {
        int totalCount = statisticsMapper.countKnowledge(deptIds);
        List<KnowledgeStatsDTO.KbDocCount> list = statisticsMapper.listKnowledgeDocCount(deptIds);
        List<KnowledgeStatsDTO.DailyCount> dailyDocCount = statisticsMapper.listDailyChunkCount(startDate, endDate, deptIds);
        return KnowledgeStatsDTO.builder()
                .totalCount(totalCount)
                .list(list != null ? list : Collections.emptyList())
                .dailyDocCount(dailyDocCount != null ? dailyDocCount : Collections.emptyList())
                .build();
    }

    @Override
    public List<DeptDocCountDTO> getDeptDocStats(List<Long> deptIds) {
        List<DeptDocCountDTO> list = statisticsMapper.listDeptDocCount(deptIds);
        return list != null ? list : Collections.emptyList();
    }

    @Override
    public DocumentProcessStatsDTO getDocumentProcessStats(List<Long> deptIds) {
        DocumentProcessStatsDTO stats = statisticsMapper.countDocumentProcessStats(deptIds);
        if (stats == null) {
            stats = new DocumentProcessStatsDTO();
        }
        if (stats.getSuccessCount() == null) {
            stats.setSuccessCount(0);
        }
        if (stats.getFailedCount() == null) {
            stats.setFailedCount(0);
        }
        return stats;
    }

    @Override
    public Map<String, Object> getFailedDocuments(List<Long> deptIds, String title, String docType,
                                                  Long knowledgeId, Long parentId, int pageNum, int pageSize) {
        int size = Math.min(Math.max(pageSize, 1), 50);
        int num = Math.max(pageNum, 1);
        int offset = (num - 1) * size;
        String titleKw = title != null ? title.trim() : null;
        if (titleKw != null && titleKw.isEmpty()) {
            titleKw = null;
        }
        String type = docType != null ? docType.trim() : null;
        if (type != null && type.isEmpty()) {
            type = null;
        }
        Long kbId = knowledgeId;
        Long pId = (kbId != null) ? null : parentId;
        List<FailedDocumentDTO> rows = statisticsMapper.listFailedDocuments(
                deptIds, titleKw, type, kbId, pId, offset, size);
        long total = statisticsMapper.countFailedDocuments(deptIds, titleKw, type, kbId, pId);
        return Map.of("rows", rows != null ? rows : Collections.emptyList(), "total", total);
    }

    @Override
    public AgentStatsDTO getAgentStats(String startDate, String endDate, List<Long> agentIds,
                                       List<Long> deptIds, List<Long> usageDeptIds) {
        long totalQueryCount = statisticsMapper.countQuery(startDate, endDate, agentIds, deptIds);
        List<AgentStatsDTO.AgentQueryCount> agentList = statisticsMapper.listAgentQueryCount(startDate, endDate, agentIds, deptIds);

        List<AgentStatsDTO.DailyStats> dailyQuery = statisticsMapper.listDailyQueryCount(startDate, endDate, agentIds, deptIds);
        List<Map<String, Object>> dailySessionUser = statisticsMapper.listDailySessionUserCount(
                startDate, endDate, agentIds, deptIds, usageDeptIds);
        List<Map<String, Object>> dailyFeedback = statisticsMapper.listDailyFeedbackCount(startDate, endDate, agentIds, deptIds);
        List<Map<String, Object>> dailyOnceResolved = statisticsMapper.listDailyOnceResolvedRate(startDate, endDate, agentIds, deptIds);

        /* 使用率分母：usageDeptIds 非空为部门人数，为空为全系统（与分子 choose 一致） */
        int deptUsers = statisticsMapper.countUsersInDepts(usageDeptIds);
        int periodDistinctUsers = statisticsMapper.countPeriodDistinctQueryUsers(
                startDate, endDate, agentIds, deptIds, usageDeptIds);
        double periodUsageRate = deptUsers > 0 ? Math.min(1.0, (double) periodDistinctUsers / deptUsers) : 0.0;

        Map<String, AgentStatsDTO.DailyStats> dateMap = new LinkedHashMap<>();
        if (dailyQuery != null) {
            for (AgentStatsDTO.DailyStats d : dailyQuery) {
                if (d != null && d.getDate() != null) {
                    AgentStatsDTO.DailyStats stats = new AgentStatsDTO.DailyStats();
                    stats.setDate(d.getDate());
                    stats.setQueryCount(d.getQueryCount());
                    stats.setLikeCount(0);
                    stats.setDislikeCount(0);
                    stats.setUsageRate(0.0);
                    stats.setOnceResolvedRate(0.0);
                    stats.setTotalAssistant(0);
                    dateMap.put(d.getDate(), stats);
                }
            }
        }
        if (dailySessionUser != null) {
            for (Map<String, Object> m : dailySessionUser) {
                String date = (String) m.get("date");
                if (date != null) {
                    AgentStatsDTO.DailyStats stats = dateMap.computeIfAbsent(date, k -> {
                        AgentStatsDTO.DailyStats s = new AgentStatsDTO.DailyStats();
                        s.setDate(k);
                        s.setQueryCount(0);
                        s.setLikeCount(0);
                        s.setDislikeCount(0);
                        s.setUsageRate(0.0);
                        s.setOnceResolvedRate(0.0);
                        s.setTotalAssistant(0);
                        return s;
                    });
                    Object uc = m.get("userCount");
                    long userCount = uc instanceof Number ? ((Number) uc).longValue() : 0;
                    double usageRate = deptUsers > 0 ? Math.min(1.0, (double) userCount / deptUsers) : 0;
                    stats.setUsageRate(usageRate);
                }
            }
        }
        if (dailyFeedback != null) {
            for (Map<String, Object> m : dailyFeedback) {
                String date = (String) m.get("date");
                if (date != null) {
                    AgentStatsDTO.DailyStats stats = dateMap.computeIfAbsent(date, k -> {
                        AgentStatsDTO.DailyStats s = new AgentStatsDTO.DailyStats();
                        s.setDate(k);
                        s.setQueryCount(0);
                        s.setLikeCount(0);
                        s.setDislikeCount(0);
                        s.setUsageRate(0.0);
                        s.setOnceResolvedRate(0.0);
                        s.setTotalAssistant(0);
                        return s;
                    });
                    Object lc = m.get("likeCount");
                    Object dc = m.get("dislikeCount");
                    stats.setLikeCount(lc instanceof Number ? ((Number) lc).intValue() : 0);
                    stats.setDislikeCount(dc instanceof Number ? ((Number) dc).intValue() : 0);
                }
            }
        }
        if (dailyOnceResolved != null) {
            for (Map<String, Object> m : dailyOnceResolved) {
                String date = (String) m.get("date");
                if (date != null) {
                    AgentStatsDTO.DailyStats stats = dateMap.computeIfAbsent(date, k -> {
                        AgentStatsDTO.DailyStats s = new AgentStatsDTO.DailyStats();
                        s.setDate(k);
                        s.setQueryCount(0);
                        s.setLikeCount(0);
                        s.setDislikeCount(0);
                        s.setUsageRate(0.0);
                        s.setOnceResolvedRate(0.0);
                        s.setTotalAssistant(0);
                        return s;
                    });
                    Object total = m.get("totalAssistant");
                    Object onceRes = m.get("onceResolved");
                    int totalAssistant = total instanceof Number ? ((Number) total).intValue() : 0;
                    int onceResolved = onceRes instanceof Number ? ((Number) onceRes).intValue() : 0;
                    stats.setTotalAssistant(totalAssistant);
                    double rate = totalAssistant > 0 ? (double) onceResolved / totalAssistant : 0;
                    stats.setOnceResolvedRate(rate);
                }
            }
        }

        List<AgentStatsDTO.DailyStats> dailyStats = new ArrayList<>(dateMap.values());
        dailyStats.sort(Comparator.comparing(AgentStatsDTO.DailyStats::getDate));

        return AgentStatsDTO.builder()
                .totalQueryCount(totalQueryCount)
                .periodUsageRate(periodUsageRate)
                .dailyStats(dailyStats)
                .agentList(agentList != null ? agentList : Collections.emptyList())
                .build();
    }

    /**
     * 智能体试运营打分等统计；底层 SQL 不按会话 soft-delete（deleted）过滤，已删会话上的反馈仍计入。
     */
    @Override
    public AgentScoreStatsDTO getAgentScoreStats(Long agentId, String startDate, String endDate, List<Long> deptIds) {
        AgentScoreStatsDTO stats = statisticsMapper.getAgentScoreStats(agentId, startDate, endDate);
        if (stats == null) {
            stats = AgentScoreStatsDTO.builder()
                    .below6(0)
                    .range6to8(0)
                    .range9to10(0)
                    .totalQueries(0L)
                    .usageRate(0.0)
                    .onceResolvedRate(0.0)
                    .webSearchScore(AgentScoreStatsDTO.ScoreDistribution.builder().below6(0).range6to8(0).range9to10(0).build())
                    .knowledgeBaseScore(AgentScoreStatsDTO.ScoreDistribution.builder().below6(0).range6to8(0).range9to10(0).build())
                    .build();
        } else {
            // 构建联网/知识库评分分布
            stats.setWebSearchScore(AgentScoreStatsDTO.ScoreDistribution.builder()
                    .below6(stats.getWsBelow6() != null ? stats.getWsBelow6() : 0)
                    .range6to8(stats.getWsRange6to8() != null ? stats.getWsRange6to8() : 0)
                    .range9to10(stats.getWsRange9to10() != null ? stats.getWsRange9to10() : 0)
                    .build());
            stats.setKnowledgeBaseScore(AgentScoreStatsDTO.ScoreDistribution.builder()
                    .below6(stats.getKbBelow6() != null ? stats.getKbBelow6() : 0)
                    .range6to8(stats.getKbRange6to8() != null ? stats.getKbRange6to8() : 0)
                    .range9to10(stats.getKbRange9to10() != null ? stats.getKbRange9to10() : 0)
                    .build());
            // 使用率：所选时间内对该智能体有 user 消息的去重用户（与 totalQueries 同时间维） / 部门（或全系统）人数
            int sessionUsers = statisticsMapper.countSessionUsersInDeptForAgent(agentId, startDate, endDate, deptIds);
            int deptUsers = statisticsMapper.countUsersInDepts(deptIds);
            double usageRate = deptUsers > 0 ? Math.min(1.0, (double) sessionUsers / deptUsers) : 0;
            stats.setUsageRate(usageRate);

            // 一次解决率
            Map<String, Object> orMap = statisticsMapper.getOnceResolvedForAgent(agentId, startDate, endDate);
            if (orMap != null) {
                Object totalO = orMap.get("totalAssistant");
                Object onceO = orMap.get("onceResolved");
                long totalAssistant = totalO instanceof Number ? ((Number) totalO).longValue() : 0;
                long onceResolved = onceO instanceof Number ? ((Number) onceO).longValue() : 0;
                double onceRate = totalAssistant > 0 ? (double) onceResolved / totalAssistant : 0;
                stats.setOnceResolvedRate(onceRate);
            } else {
                stats.setOnceResolvedRate(0.0);
            }
        }
        return stats;
    }

    /** 反馈明细分页；含已 soft-delete 会话上的评分与点赞/踩记录（见 StatisticsMapper 会话关联不筛 deleted）。 */
    @Override
    public Map<String, Object> getFeedbackDetails(Long agentId, String startDate, String endDate, String satisfaction, int pageNum, int pageSize) {
        int size = Math.min(Math.max(pageSize, 1), 50);
        int num = Math.max(pageNum, 1);
        int offset = (num - 1) * size;
        List<FeedbackDetailDTO> rows = statisticsMapper.listFeedbackDetails(agentId, startDate, endDate, satisfaction, offset, size);
        long total = statisticsMapper.countFeedbackDetails(agentId, startDate, endDate, satisfaction);
        return java.util.Map.of("rows", rows != null ? rows : java.util.Collections.emptyList(), "total", total);
    }

    @Override
    public List<FeedbackDetailExportVO> listFeedbackDetailsForExport(Long agentId, String startDate, String endDate, String satisfaction) {
        List<FeedbackDetailDTO> rows = statisticsMapper.listFeedbackDetailsForExport(
                agentId, startDate, endDate, satisfaction, FEEDBACK_DETAILS_EXPORT_MAX_ROWS);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        return rows.stream()
                .map(FeedbackDetailExportVO::fromDto)
                .collect(Collectors.toList());
    }

    @Override
    public Map<String, Object> getAgentQueryDetails(Long agentId, String startDate, String endDate, int pageNum, int pageSize) {
        int size = Math.min(Math.max(pageSize, 1), 50);
        int num = Math.max(pageNum, 1);
        int offset = (num - 1) * size;
        List<AgentQueryDetailDTO> rows = statisticsMapper.listAgentQueryDetails(agentId, startDate, endDate, offset, size);
        long total = statisticsMapper.countAgentQueryDetails(agentId, startDate, endDate);
        return Map.of("rows", rows != null ? rows : Collections.emptyList(), "total", total);
    }

    @Override
    public List<AgentQueryDetailExportVO> listAgentQueryDetailsForExport(Long agentId, String startDate, String endDate) {
        List<AgentQueryDetailDTO> rows = statisticsMapper.listAgentQueryDetailsForExport(
                agentId, startDate, endDate, FEEDBACK_DETAILS_EXPORT_MAX_ROWS);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        return rows.stream()
                .map(AgentQueryDetailExportVO::fromDto)
                .collect(Collectors.toList());
    }

    @Override
    public Map<String, Object> getAgentUserGroupStats(Long agentId, String startDate, String endDate, List<Long> deptIds,
                                                      int pageNum, int pageSize, String orderBy, String orderDir) {
        // 手动 LIMIT，避免 PageHelper 因参数名 pageSize/orderBy 再次改写 SQL
        com.github.pagehelper.PageHelper.clearPage();
        int size = Math.min(Math.max(pageSize, 1), 50);
        int num = Math.max(pageNum, 1);
        int offset = (num - 1) * size;
        String[] order = normalizeUserGroupOrder(orderBy, orderDir);
        List<AgentUserGroupStatDTO> rows = statisticsMapper.listAgentUserGroupStats(
                agentId, startDate, endDate, deptIds, offset, size, order[0], order[1]);
        long total = statisticsMapper.countAgentUserGroupStats(agentId, startDate, endDate, deptIds);
        return Map.of("rows", rows != null ? rows : Collections.emptyList(), "total", total);
    }

    @Override
    public List<AgentUserGroupStatExportVO> listAgentUserGroupStatsForExport(Long agentId, String startDate, String endDate,
                                                                            List<Long> deptIds, String orderBy, String orderDir) {
        com.github.pagehelper.PageHelper.clearPage();
        String[] order = normalizeUserGroupOrder(orderBy, orderDir);
        List<AgentUserGroupStatDTO> rows = statisticsMapper.listAgentUserGroupStatsForExport(
                agentId, startDate, endDate, deptIds, USER_GROUP_EXPORT_MAX_ROWS, order[0], order[1]);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        int i = 1;
        List<AgentUserGroupStatExportVO> out = new ArrayList<>();
        for (AgentUserGroupStatDTO r : rows) {
            AgentUserGroupStatExportVO v = new AgentUserGroupStatExportVO();
            v.setSerialNo(i++);
            v.setUserName(r.getUserName());
            v.setQueryCount(r.getQueryCount() != null ? r.getQueryCount() : 0L);
            v.setFeedbackCount(r.getFeedbackCount() != null ? r.getFeedbackCount() : 0L);
            v.setKnowledgeScore(r.getKnowledgeScore() != null ? r.getKnowledgeScore() : 0L);
            v.setSuggestionTexts(r.getSuggestionTexts());
            out.add(v);
        }
        return out;
    }

    /** @return [orderBy, orderDir] */
    private static String[] normalizeUserGroupOrder(String orderBy, String orderDir) {
        String by = orderBy == null ? "" : orderBy.trim();
        if (!"queryCount".equals(by) && !"feedbackCount".equals(by) && !"knowledgeScore".equals(by)) {
            by = "queryCount";
        }
        String dir = orderDir != null && "asc".equalsIgnoreCase(orderDir.trim()) ? "asc" : "desc";
        return new String[]{by, dir};
    }
}
