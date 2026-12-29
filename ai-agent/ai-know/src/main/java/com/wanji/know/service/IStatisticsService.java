package com.wanji.know.service;

import com.wanji.know.domain.dto.AgentQueryDetailExportVO;
import com.wanji.know.domain.dto.AgentUserGroupStatExportVO;
import com.wanji.know.domain.dto.AgentScoreStatsDTO;
import com.wanji.know.domain.dto.AgentStatsDTO;
import com.wanji.know.domain.dto.DeptDocCountDTO;
import com.wanji.know.domain.dto.DocumentProcessStatsDTO;
import com.wanji.know.domain.dto.FailedDocumentDTO;
import com.wanji.know.domain.dto.FeedbackDetailExportVO;
import com.wanji.know.domain.dto.KnowledgeStatsDTO;

import java.util.List;
import java.util.Map;

/**
 * 统计 Service
 */
public interface IStatisticsService {

    /**
     * 知识库统计（按部门过滤）
     */
    KnowledgeStatsDTO getKnowledgeStats(String startDate, String endDate, List<Long> deptIds);

    /**
     * 按部门统计知识库可用文档数（管理员看全部部门，非管理员按 deptIds 过滤）
     */
    List<DeptDocCountDTO> getDeptDocStats(List<Long> deptIds);

    /**
     * 文档处理成功/失败总计（管理员 deptIds 为 null = 全部部门；非管理员按 deptIds 过滤本部门及子部门）
     */
    DocumentProcessStatsDTO getDocumentProcessStats(List<Long> deptIds);

    /**
     * 处理失败文档分页列表（作用域同 {@link #getDocumentProcessStats}）
     * @param title       文档名称模糊匹配，可空
     * @param docType     文档类型精确匹配，可空；image 时含 jpg/png 等常见图片扩展名
     * @param knowledgeId 二级知识库 id，可空
     * @param parentId    一级知识库 id，可空（与 knowledgeId 同时传时以 knowledgeId 为准）
     */
    Map<String, Object> getFailedDocuments(List<Long> deptIds, String title, String docType,
                                           Long knowledgeId, Long parentId, int pageNum, int pageSize);

    /**
     * 智能体统计（按部门、智能体过滤）
     *
     * @param deptIds        数据权限：限定智能体归属部门（a.dept_id），管理员一般为 null 表示不限制
     * @param usageDeptIds   使用率专用：分子（/sys_user 匹配部门）与分母（部门人数）；管理员且只选单智能体时应为智能体归属部门树，
     *                       与试运营卡片一致；为 null 表示全系统用户数作分母、分子含非 sys_user 的 user_key
     */
    AgentStatsDTO getAgentStats(String startDate, String endDate, List<Long> agentIds,
                                List<Long> deptIds, List<Long> usageDeptIds);

    /**
     * 智能体打分统计（试运营）：按 score 分三档，含使用率、一次解决率
     * @param deptIds 智能体所属部门及子部门 ID，用于计算使用率；null 时用全系统用户数
     */
    AgentScoreStatsDTO getAgentScoreStats(Long agentId, String startDate, String endDate, List<Long> deptIds);

    /**
     * 用户提问详情分页（试运营，仅管理员）
     * @param satisfaction 满意度过滤：""/null 全部，below6 不满意(1-5)，6to8 满意，9to10 特别满意
     * @return Map with "rows" (List&lt;FeedbackDetailDTO&gt;) and "total" (long)
     */
    Map<String, Object> getFeedbackDetails(Long agentId, String startDate, String endDate, String satisfaction, int pageNum, int pageSize);

    /**
     * 用户提问详情导出（与列表相同时间范围与满意度筛选，最多 10000 条）
     */
    List<FeedbackDetailExportVO> listFeedbackDetailsForExport(Long agentId, String startDate, String endDate, String satisfaction);

    /**
     * 询问统计：用户提问详情分页（不依赖 score）
     */
    Map<String, Object> getAgentQueryDetails(Long agentId, String startDate, String endDate, int pageNum, int pageSize);

    /**
     * 询问统计：用户提问详情导出（与分页相同时间条件，最多 10000 条）
     */
    List<AgentQueryDetailExportVO> listAgentQueryDetailsForExport(Long agentId, String startDate, String endDate);

    /**
     * 用户分组统计分页（按 user_key：询问次数、数值打分反馈次数）
     * @param deptIds 智能体归属部门及子部门；非空时仅统计能匹配 sys_user 且部门在范围内的用户
     */
    Map<String, Object> getAgentUserGroupStats(Long agentId, String startDate, String endDate, List<Long> deptIds,
                                               int pageNum, int pageSize, String orderBy, String orderDir);

    List<AgentUserGroupStatExportVO> listAgentUserGroupStatsForExport(Long agentId, String startDate, String endDate,
                                                                     List<Long> deptIds, String orderBy, String orderDir);
}
