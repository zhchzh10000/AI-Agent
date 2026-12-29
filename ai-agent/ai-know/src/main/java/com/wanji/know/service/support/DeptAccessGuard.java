package com.wanji.know.service.support;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.system.service.ISysDeptService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 资源部门归属访问守卫（统一「部门树」判定）。
 *
 * <p>仅当当前登录用户的部门落在资源归属部门及其子部门树内时放行。
 * 以下情况一律放行，避免误伤：</p>
 * <ul>
 *   <li>管理员（{@link SecurityUtils#isAdmin()}）；</li>
 *   <li>资源归属部门为空（{@code ownerDeptId == null}，未绑定部门的开放资源）；</li>
 *   <li>未登录访客（公开页/发布页场景）；</li>
 *   <li>无法取得登录态（视同未登录）。</li>
 * </ul>
 *
 * <p>调用约定：知识库资源取 {@code AiKnowledge#getDeptId()}，智能体资源取 {@code AiAgent#getDeptId()}。</p>
 * <p>controller 层用 {@link #check(Long, String)}（返回 {@link AjaxResult}），service 层用 {@link #assertAllowed(Long, String)}（抛 {@link ServiceException}）。</p>
 */
@Component
@RequiredArgsConstructor
public class DeptAccessGuard {

    private static final String KB_NOT_FOUND_MSG = "知识库不存在";

    private final ISysDeptService deptService;
    private final AiKnowledgeMapper aiKnowledgeMapper;

    /** 当前用户是否允许操作/访问归属部门为 ownerDeptId 的资源。 */
    public boolean isAllowed(Long ownerDeptId) {
        if (ownerDeptId == null) {
            return true;
        }
        try {
            // 未登录访客放行（公开页场景）；已登录但取不到登录态时也视同放行，避免误伤。
            if (StrUtil.isBlank(SecurityUtils.getUsername())) {
                return true;
            }
            if (SecurityUtils.isAdmin()) {
                return true;
            }
            Long userDeptId = SecurityUtils.getDeptId();
            if (userDeptId == null) {
                return false;
            }
            List<Long> allowed = deptService.getDeptAndChildrenIds(ownerDeptId);
            return allowed != null && allowed.contains(userDeptId);
        } catch (Exception e) {
            return true;
        }
    }

    /** controller 层：放行返回 {@code null}，否则返回 {@link AjaxResult#error(String)}。 */
    public AjaxResult check(Long ownerDeptId, String denyMsg) {
        return isAllowed(ownerDeptId) ? null : AjaxResult.error(denyMsg);
    }

    /** service 层：拒绝时抛 {@link ServiceException}。 */
    public void assertAllowed(Long ownerDeptId, String denyMsg) {
        if (!isAllowed(ownerDeptId)) {
            throw new ServiceException(denyMsg);
        }
    }

    /** controller 层：按知识库 id 判定是否可写入（仅知识库归属部门树，管理员/未登录放行）；放行返回 {@code null}。 */
    public AjaxResult checkKnowledgeWritable(Long knowledgeId, String denyMsg) {
        AiKnowledge kb = aiKnowledgeMapper.selectById(knowledgeId);
        if (kb == null) {
            return AjaxResult.error(KB_NOT_FOUND_MSG);
        }
        return check(kb.getDeptId(), denyMsg);
    }

    /** service 层：按知识库 id 判定是否可写入（仅知识库归属部门树），拒绝抛 {@link ServiceException}。 */
    public void assertKnowledgeWritable(Long knowledgeId) {
        AiKnowledge kb = aiKnowledgeMapper.selectById(knowledgeId);
        if (kb == null) {
            throw new IllegalArgumentException(KB_NOT_FOUND_MSG);
        }
        assertAllowed(kb.getDeptId(), "没有权限：仅知识库所属部门可操作");
    }
}
