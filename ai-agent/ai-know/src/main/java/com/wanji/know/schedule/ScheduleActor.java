package com.wanji.know.schedule;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;

import java.util.Collection;
import java.util.Set;

/**
 * 定时任务操作身份快照。
 *
 * <p>在控制器线程从登录态构造，随后传给工作台流与工具；Reactor 线程不得访问
 * {@code SecurityUtils} ThreadLocal。权限判断复用 {@link SecurityUtils#hasPermi(Collection, String)}
 * 以保留通配权限语义。</p>
 */
public record ScheduleActor(Long userId, String username, Long deptId,
                            boolean admin, Set<String> permissions) {

    public ScheduleActor {
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }

    /** 从当前登录态构造完整 actor；缺少必要身份时立即拒绝。 */
    public static ScheduleActor from(LoginUser loginUser) {
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new ServiceException("缺少登录身份，无法执行该操作");
        }
        SysUser user = loginUser.getUser();
        String username = user == null ? null : StrUtil.trimToNull(user.getUserName());
        if (StrUtil.isBlank(username)) {
            throw new ServiceException("缺少登录身份，无法执行该操作");
        }
        Long deptId = loginUser.getDeptId() != null
                ? loginUser.getDeptId()
                : (user == null ? null : user.getDeptId());
        return new ScheduleActor(loginUser.getUserId(), username, deptId,
                SecurityUtils.isAdmin(loginUser.getUserId()), loginUser.getPermissions());
    }

    /** 由通用智能体请求主体（Token 解析）与当前权限集合构造。 */
    public static ScheduleActor of(Long userId, String username, Long deptId,
                                   boolean admin, Collection<String> permissions) {
        if (userId == null || StrUtil.isBlank(username)) {
            throw new ServiceException("缺少登录身份，无法执行该操作");
        }
        return new ScheduleActor(userId, username.trim(), deptId, admin, permissions == null
                ? Set.of() : Set.copyOf(permissions));
    }

    public boolean hasPermission(String permission) {
        return StrUtil.isNotBlank(permission) && SecurityUtils.hasPermi(permissions, permission);
    }
}
