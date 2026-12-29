package com.wanji.know.service;

/**
 * 判断当前用户的知识库文档操作是否需要走审核流程。
 * 由参数 {@code know.document.audit.skip_role_keys}（免审核角色）、
 * {@code know.document.audit.require_role_keys}（需审核角色）与角色 role_key 匹配决定。
 */
public interface IDocumentAuditRequirementService {

    /**
     * 当前用户是否需要审核。
     *
     * @return true 需审核，false 免审直接生效
     */
    boolean needAuditForCurrentUser();

    /**
     * 审核角色维度，供前端提示：REQUIRED（需审核角色）、EXEMPT_ROLE（免审核角色）、ADMIN_EXEMPT（管理员）
     */
    String auditRoleTypeForCurrentUser();
}
