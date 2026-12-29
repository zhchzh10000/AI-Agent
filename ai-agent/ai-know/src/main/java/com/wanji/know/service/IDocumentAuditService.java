package com.wanji.know.service;

import com.wanji.know.domain.AiDocuments;

import java.util.List;
import java.util.Map;

/**
 * 文档审核服务
 */
public interface IDocumentAuditService {

    /**
     * 记录撤回操作（创建人撤回待审核文档，先写入审核记录再更新文档状态）
     *
     * @param doc 待撤回的文档（需为 pending 状态）
     */
    void recordWithdraw(AiDocuments doc);

    /**
     * 撤回待审核记录（仅申请人可操作，文档保持 enabled/disabled 不变）
     *
     * @param documentId 文档ID
     */
    void withdrawPendingAuditByApplicant(Long documentId);

    /**
     * 审核操作：通过或驳回
     *
     * @param documentId 文档ID
     * @param result     pass / reject
     * @param comment    反馈原因（驳回时必填）
     * @param score      通过时必填 1-5；驳回固定记 0
     */
    void audit(Long documentId, String result, String comment, Integer score);

    /**
     * 批量审核（管理员或部门经理）。按文档 ID 去重后依次审核；驳回时 feedback 必填。
     *
     * @param documentIds 文档 ID 列表（可与列表多行对应，同一文档多选会自动去重）
     * @param result      pass / reject
     * @param comment     驳回时必填；通过时可选
     * @param score       通过时必填 1-5；驳回记 0
     */
    void batchAudit(List<Long> documentIds, String result, String comment, Integer score);

    /**
     * 重新提交审核
     */
    void resubmit(Long documentId);

    /**
     * 记录编辑操作（文章/文档被编辑时写入审核记录）
     *
     * @param documentId 文档ID
     */
    void recordEdit(Long documentId);

    /**
     * 文档进入待审核时调用，用于通知部门经理
     * 文档上传/解析完成后，若写入 status=pending，应调用此方法
     *
     * @param documentId 文档ID
     */
    void onDocumentEnteredPending(Long documentId);

    /**
     * 提交编辑审核：用户编辑 enabled/disabled 文档后调用，插入审核记录，通知部门经理
     * 无快照时从当前文档构建
     *
     * @param documentId 文档ID
     */
    void submitEditAudit(Long documentId);

    /**
     * 提交编辑审核（带快照）：快照优先，用于 TEXT 编辑（请求体）或 非 TEXT 重新上传（解析结果）
     *
     * @param documentId     文档ID
     * @param contentSnapshot 快照 JSON
     */
    void submitEditAudit(Long documentId, String contentSnapshot);

    /**
     * 提交删除审核：用户申请删除 enabled/disabled 文档时调用，插入审核记录，通知部门经理
     *
     * @param documentId 文档ID
     */
    void submitDeleteAudit(Long documentId);

    /**
     * 查询审核记录列表（调用前需 startPage，以便分页）
     * @param applicantId 申请人用户名，非空时仅查该申请人的（普通用户）；为空时由 deptIds 控制部门范围（部门经理）
     */
    List<Map<String, Object>> listAuditRecords(String documentTitle, String applicant, String auditor,
                                                String result, String startDate, String endDate,
                                                String applicantId, List<Long> deptIds);

    /**
     * 当前用户是否为部门经理（用于审核记录权限）
     */
    boolean isCurrentUserDeptLeader();

    /**
     * 获取审核记录的内容快照（审核时的文档内容）
     * @param auditId 审核记录ID
     * @return 快照数据 Map，与 docDetail 结构兼容；无快照时返回 null
     */
    Map<String, Object> getAuditSnapshot(Long auditId);

    /**
     * 批量查询当前用户作为申请人的待审核操作（edit/delete）
     *
     * @param documentIds 文档ID列表
     * @return documentId -> operation 的映射
     */
    Map<Long, String> getMyPendingAuditOperations(List<Long> documentIds);

    /**
     * 批量查询存在待审核记录的文档 ID
     */
    List<Long> getDocumentIdsWithPendingAudit(List<Long> documentIds);
}
