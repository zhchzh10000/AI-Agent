package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiDocumentAudit;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 文档审核记录 Mapper
 */
public interface AiDocumentAuditMapper extends BaseMapper<AiDocumentAudit> {

    /**
     * 分页查询审核记录列表（含文档、知识库信息）
     * @param applicantId 申请人ID（用户名），非空时仅查该申请人的记录（普通用户只看自己的）
     * @param deptIds 部门ID列表，非空时按部门过滤（部门经理看整个部门）；与 applicantId 互斥
     */
    List<Map<String, Object>> selectAuditList(@Param("documentTitle") String documentTitle,
                                               @Param("applicant") String applicant,
                                               @Param("auditor") String auditor,
                                               @Param("result") String result,
                                               @Param("startDate") String startDate,
                                               @Param("endDate") String endDate,
                                               @Param("applicantId") String applicantId,
                                               @Param("deptIds") List<Long> deptIds);

    /**
     * 撤回时更新原待审核记录为撤回状态，不新增记录
     * @param documentId 文档ID
     * @return 影响行数
     */
    int updatePendingToWithdrawn(@Param("documentId") Long documentId);

    /**
     * 审核通过/驳回：仅更新该文档最新一条 pending 记录的结果与审核信息
     * @param documentId 文档ID
     * @param result pass / reject
     * @param comment 反馈原因
     * @param auditorId 审核人ID
     * @param auditorName 审核人姓名
     * @return 影响行数
     */
    int updatePendingToResult(@Param("documentId") Long documentId,
                              @Param("result") String result,
                              @Param("comment") String comment,
                              @Param("score") Integer score,
                              @Param("auditorId") String auditorId,
                              @Param("auditorName") String auditorName);

    /**
     * 查询该文档最新一条待审核记录（用于区分 submit/edit/delete）
     */
    AiDocumentAudit selectLatestPendingByDocumentId(@Param("documentId") Long documentId);

    /**
     * 重新提交：将最新一条 reject/withdrawn 记录更新为 pending，不新增记录
     * @return 影响行数
     */
    int updateRejectedOrWithdrawnToPending(@Param("documentId") Long documentId,
                                           @Param("applicantId") String applicantId,
                                           @Param("applicantName") String applicantName,
                                           @Param("comment") String comment);

    /**
     * 查询该文档最新一条 reject/withdrawn 记录（用于判断是否复用）
     */
    AiDocumentAudit selectLatestRejectedOrWithdrawnByDocumentId(@Param("documentId") Long documentId);

    /**
     * 查询该文档最新一条驳回记录（用于展示驳回原因）
     */
    AiDocumentAudit selectLatestRejectByDocumentId(@Param("documentId") Long documentId);

    /**
     * 批量查询文档的待审核操作（仅 applicant_id 匹配的）
     *
     * @return 每条记录含 document_id、operation（edit/delete）
     */
    List<Map<String, Object>> selectPendingAuditByDocumentIdsAndApplicant(@Param("documentIds") List<Long> documentIds,
                                                                         @Param("applicantId") String applicantId);

    /**
     * 批量查询存在待审核记录的文档 ID 列表（任一 operation）
     */
    List<Long> selectDocumentIdsWithPendingAudit(@Param("documentIds") List<Long> documentIds);

    /**
     * 将最新 reject/withdrawn 记录更新为指定 operation、result=pending
     * @param operation edit / delete / resubmit
     */
    int updateRejectedOrWithdrawnToOperation(@Param("documentId") Long documentId,
                                             @Param("operation") String operation,
                                             @Param("applicantId") String applicantId,
                                             @Param("applicantName") String applicantName,
                                             @Param("comment") String comment,
                                             @Param("contentSnapshot") String contentSnapshot);
}
