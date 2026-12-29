package com.wanji.know.service;

/**
 * 文档审核通知服务
 * 当前为日志实现，可扩展为站内信、邮件等
 */
public interface IDocumentAuditNotifyService {

    /**
     * 通知文档创建人审核结果（通过/驳回）
     *
     * @param title      文档标题
     * @param applicantId 申请人（创建人）ID
     * @param result      pass / reject
     * @param comment     反馈原因
     */
    void notifyCreatorOfResult(String title, String applicantId, String result, String comment);

    /**
     * 通知部门经理有待审核文档
     *
     * @param documentId 文档ID
     * @param title      文档标题
     * @param deptId     部门ID
     */
    void notifyLeadersOfPendingDoc(Long documentId, String title, Long deptId);
}
