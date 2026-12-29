package com.wanji.know.mapper;

import com.wanji.know.domain.dto.AgentQueryDetailDTO;
import com.wanji.know.domain.dto.AgentScoreStatsDTO;
import com.wanji.know.domain.dto.AgentUserGroupStatDTO;
import com.wanji.know.domain.dto.AgentStatsDTO;
import com.wanji.know.domain.dto.DeptDocCountDTO;
import com.wanji.know.domain.dto.DocumentProcessStatsDTO;
import com.wanji.know.domain.dto.FailedDocumentDTO;
import com.wanji.know.domain.dto.FeedbackDetailDTO;
import com.wanji.know.domain.dto.KnowledgeStatsDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 统计 Mapper
 */
@Mapper
public interface StatisticsMapper {

    /**
     * 知识库总数（按部门过滤）
     */
    int countKnowledge(@Param("deptIds") List<Long> deptIds);

    /**
     * 各知识库文档数（按部门过滤）
     */
    List<KnowledgeStatsDTO.KbDocCount> listKnowledgeDocCount(@Param("deptIds") List<Long> deptIds);

    /**
     * 按部门聚合可用文档数（管理员看全部部门，非管理员按 deptIds 过滤）
     */
    List<DeptDocCountDTO> listDeptDocCount(@Param("deptIds") List<Long> deptIds);

    /**
     * 总计：文档处理成功/失败数（管理员看全部部门，非管理员按 deptIds 过滤）
     */
    DocumentProcessStatsDTO countDocumentProcessStats(@Param("deptIds") List<Long> deptIds);

    /**
     * 处理失败文档分页列表（管理员看全部部门，非管理员按 deptIds 过滤）
     */
    List<FailedDocumentDTO> listFailedDocuments(@Param("deptIds") List<Long> deptIds,
                                                @Param("title") String title,
                                                @Param("docType") String docType,
                                                @Param("knowledgeId") Long knowledgeId,
                                                @Param("parentId") Long parentId,
                                                @Param("offset") int offset,
                                                @Param("size") int size);

    /**
     * 处理失败文档总数（口径同 {@link #listFailedDocuments}）
     */
    long countFailedDocuments(@Param("deptIds") List<Long> deptIds,
                              @Param("title") String title,
                              @Param("docType") String docType,
                              @Param("knowledgeId") Long knowledgeId,
                              @Param("parentId") Long parentId);

    /**
     * 每日录入分块数（按部门过滤，按 create_time 日聚合）
     */
    List<KnowledgeStatsDTO.DailyCount> listDailyChunkCount(@Param("startDate") String startDate,
                                                           @Param("endDate") String endDate,
                                                           @Param("deptIds") List<Long> deptIds);

    /**
     * 区间内询问总次数（user 消息 create_time，同 listDailyQueryCount）
     */
    long countQuery(@Param("startDate") String startDate,
                    @Param("endDate") String endDate,
                    @Param("agentIds") List<Long> agentIds,
                    @Param("deptIds") List<Long> deptIds);

    /**
     * 每日询问数
     */
    List<AgentStatsDTO.DailyStats> listDailyQueryCount(@Param("startDate") String startDate,
                                                       @Param("endDate") String endDate,
                                                       @Param("agentIds") List<Long> agentIds,
                                                       @Param("deptIds") List<Long> deptIds);

    /**
     * 每日去重提问人数（user 消息创建日，用于使用率分子；部门数据权限见 XML choose）
     */
    List<Map<String, Object>> listDailySessionUserCount(@Param("startDate") String startDate,
                                                        @Param("endDate") String endDate,
                                                        @Param("agentIds") List<Long> agentIds,
                                                        @Param("deptIds") List<Long> deptIds,
                                                        @Param("usageDeptIds") List<Long> usageDeptIds);

    /**
     * 区间内去重提问人数（与 listDailySessionUserCount 分子规则相同，不分日）
     */
    int countPeriodDistinctQueryUsers(@Param("startDate") String startDate,
                                      @Param("endDate") String endDate,
                                      @Param("agentIds") List<Long> agentIds,
                                      @Param("deptIds") List<Long> deptIds,
                                      @Param("usageDeptIds") List<Long> usageDeptIds);

    /**
     * 每日点赞/拉踩数（通过 message→session→agent 关联）
     */
    List<Map<String, Object>> listDailyFeedbackCount(@Param("startDate") String startDate,
                                                          @Param("endDate") String endDate,
                                                          @Param("agentIds") List<Long> agentIds,
                                                          @Param("deptIds") List<Long> deptIds);

    /**
     * 总用户数（用于使用率计算）
     */
    int countTotalUsers();

    /**
     * 每日一次解决率（assistant 消息中无 version 记录的占比）
     */
    List<Map<String, Object>> listDailyOnceResolvedRate(@Param("startDate") String startDate,
                                                             @Param("endDate") String endDate,
                                                             @Param("agentIds") List<Long> agentIds,
                                                             @Param("deptIds") List<Long> deptIds);

    /**
     * 各智能体区间内询问数（user 消息时间）
     */
    List<AgentStatsDTO.AgentQueryCount> listAgentQueryCount(@Param("startDate") String startDate,
                                                            @Param("endDate") String endDate,
                                                            @Param("agentIds") List<Long> agentIds,
                                                            @Param("deptIds") List<Long> deptIds);

    /**
     * 智能体打分统计（试运营）：按 score 分三档统计
     */
    AgentScoreStatsDTO getAgentScoreStats(@Param("agentId") Long agentId,
                                         @Param("startDate") String startDate,
                                         @Param("endDate") String endDate);

    /**
     * 智能体一次解决数：时间范围内 assistant 消息总数及一次解决数
     */
    Map<String, Object> getOnceResolvedForAgent(@Param("agentId") Long agentId,
                                               @Param("startDate") String startDate,
                                               @Param("endDate") String endDate);

    /**
     * 该部门有提问的用户数（智能体会话中的 user_key 与 sys_user 匹配且 dept_id 在范围内）
     */
    int countSessionUsersInDeptForAgent(@Param("agentId") Long agentId,
                                       @Param("startDate") String startDate,
                                       @Param("endDate") String endDate,
                                       @Param("deptIds") List<Long> deptIds);

    /**
     * 部门用户总数（deptIds 为空时返回全系统用户数）
     */
    int countUsersInDepts(@Param("deptIds") List<Long> deptIds);

    /**
     * 用户提问详情分页列表（试运营打分统计）
     * @param satisfaction 满意度：""/null 全部，below6 1-5，6to8 6-8，9to10 9-10
     */
    List<FeedbackDetailDTO> listFeedbackDetails(@Param("agentId") Long agentId,
                                                @Param("startDate") String startDate,
                                                @Param("endDate") String endDate,
                                                @Param("satisfaction") String satisfaction,
                                                @Param("offset") int offset,
                                                @Param("pageSize") int pageSize);

    /**
     * 用户提问详情总数
     */
    long countFeedbackDetails(@Param("agentId") Long agentId,
                              @Param("startDate") String startDate,
                              @Param("endDate") String endDate,
                              @Param("satisfaction") String satisfaction);

    /**
     * 用户提问详情导出列表（与 listFeedbackDetails 条件一致，最多 maxRows 条）
     */
    List<FeedbackDetailDTO> listFeedbackDetailsForExport(@Param("agentId") Long agentId,
                                                         @Param("startDate") String startDate,
                                                         @Param("endDate") String endDate,
                                                         @Param("satisfaction") String satisfaction,
                                                         @Param("maxRows") int maxRows);

    /**
     * 询问统计：用户提问及后续首条助手回答（分页，不依赖 score）
     */
    List<AgentQueryDetailDTO> listAgentQueryDetails(@Param("agentId") Long agentId,
                                                    @Param("startDate") String startDate,
                                                    @Param("endDate") String endDate,
                                                    @Param("offset") int offset,
                                                    @Param("pageSize") int pageSize);

    long countAgentQueryDetails(@Param("agentId") Long agentId,
                               @Param("startDate") String startDate,
                               @Param("endDate") String endDate);

    List<AgentQueryDetailDTO> listAgentQueryDetailsForExport(@Param("agentId") Long agentId,
                                                            @Param("startDate") String startDate,
                                                            @Param("endDate") String endDate,
                                                            @Param("maxRows") int maxRows);

    /**
     * 用户分组统计：按 user_key 聚合询问次数、数值打分反馈次数、知识审核分
     * 注意：勿使用 pageSize/orderBy 作为 @Param 名（pagehelper.supportMethodsArguments 会误触发分页）
     * @param sortField queryCount / feedbackCount / knowledgeScore
     * @param sortDir asc / desc
     */
    List<AgentUserGroupStatDTO> listAgentUserGroupStats(@Param("agentId") Long agentId,
                                                       @Param("startDate") String startDate,
                                                       @Param("endDate") String endDate,
                                                       @Param("deptIds") List<Long> deptIds,
                                                       @Param("offset") int offset,
                                                       @Param("limit") int limit,
                                                       @Param("sortField") String sortField,
                                                       @Param("sortDir") String sortDir);

    long countAgentUserGroupStats(@Param("agentId") Long agentId,
                                 @Param("startDate") String startDate,
                                 @Param("endDate") String endDate,
                                 @Param("deptIds") List<Long> deptIds);

    List<AgentUserGroupStatDTO> listAgentUserGroupStatsForExport(@Param("agentId") Long agentId,
                                                                @Param("startDate") String startDate,
                                                                @Param("endDate") String endDate,
                                                                @Param("deptIds") List<Long> deptIds,
                                                                @Param("maxRows") int maxRows,
                                                                @Param("sortField") String sortField,
                                                                @Param("sortDir") String sortDir);
}
