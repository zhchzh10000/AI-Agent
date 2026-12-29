package com.wanji.know.agent.workbench;

import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 工作台超级管理员判断。
 */
@Component
@RequiredArgsConstructor
public class WorkbenchAdminGuard {

    private final SysUserMapper sysUserMapper;

    public boolean isSuperAdmin(String userKey) {
        if (userKey == null || userKey.isBlank()) {
            return false;
        }
        SysUser user = sysUserMapper.selectUserByUserName(userKey);
        return user != null && SecurityUtils.isAdmin(user.getUserId());
    }

    /**
     * 是否具备管理员角色（含超级管理员）。用于执行器门禁区分普通用户与普通管理员。
     */
    public boolean isAdmin(String userKey) {
        if (userKey == null || userKey.isBlank()) {
            return false;
        }
        SysUser user = sysUserMapper.selectUserByUserName(userKey);
        if (user == null) {
            return false;
        }
        if (SecurityUtils.isAdmin(user.getUserId())) {
            return true;
        }
        return user.getRoles() != null && user.getRoles().stream()
            .anyMatch(role -> role != null && (role.isAdmin() || "admin".equals(role.getRoleKey())));
    }
}
