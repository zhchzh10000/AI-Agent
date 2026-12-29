package com.wanji.know.schedule;

import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ScheduleActor 权限语义与身份构造单测。
 */
class ScheduleActorTest {

    @Test
    @DisplayName("权限：精确匹配、通配匹配与全权限通配")
    void permissionMatching() {
        ScheduleActor exact = new ScheduleActor(2L, "alice", 10L, false, Set.of("know:workbench:use"));
        assertTrue(exact.hasPermission("know:workbench:use"));
        assertFalse(exact.hasPermission("know:agent:list"));

        ScheduleActor wildcard = new ScheduleActor(2L, "alice", 10L, false, Set.of("know:workbench:*"));
        assertTrue(wildcard.hasPermission("know:workbench:use"));
        assertFalse(wildcard.hasPermission("know:agent:list"));

        ScheduleActor all = new ScheduleActor(2L, "alice", 10L, false, Set.of("*:*:*"));
        assertTrue(all.hasPermission("know:workbench:use"));
        assertTrue(all.hasPermission("know:agent:list"));
    }

    @Test
    @DisplayName("权限：admin 标记不替代权限集合")
    void adminDoesNotGrantPermission() {
        ScheduleActor admin = new ScheduleActor(1L, "admin", null, true, Set.of());
        assertFalse(admin.hasPermission("know:workbench:use"));
    }

    @Test
    @DisplayName("权限：空权限集合与空权限名返回 false")
    void emptyPermission() {
        ScheduleActor actor = new ScheduleActor(2L, "alice", null, false, null);
        assertTrue(actor.permissions().isEmpty());
        assertFalse(actor.hasPermission("know:agent:list"));
        assertFalse(actor.hasPermission(""));
        assertFalse(actor.hasPermission(null));
    }

    @Test
    @DisplayName("构造：登录态缺少 userId 或用户名时拒绝")
    void fromRejectsIncompleteIdentity() {
        SysUser noUserId = new SysUser();
        noUserId.setUserName("alice");
        assertThrows(ServiceException.class,
                () -> ScheduleActor.from(new LoginUser(null, 10L, noUserId, Set.of(), null)));

        SysUser noName = new SysUser();
        noName.setUserId(2L);
        assertThrows(ServiceException.class,
                () -> ScheduleActor.from(new LoginUser(2L, 10L, noName, Set.of(), null)));
        assertThrows(ServiceException.class, () -> ScheduleActor.from(null));
    }

    @Test
    @DisplayName("构造：登录态读取完整身份与权限集合")
    void fromReadsIdentity() {
        SysUser user = new SysUser();
        user.setUserId(2L);
        user.setUserName(" alice ");
        user.setDeptId(10L);
        LoginUser loginUser = new LoginUser(2L, null, user, Set.of("know:workbench:use"), null);
        ScheduleActor actor = ScheduleActor.from(loginUser);
        assertEquals(2L, actor.userId());
        assertEquals("alice", actor.username());
        assertEquals(10L, actor.deptId());
        assertFalse(actor.admin());
        assertTrue(actor.hasPermission("know:workbench:use"));
    }

    @Test
    @DisplayName("构造：通用主体合并权限集合，缺少身份拒绝")
    void ofGeneralPrincipal() {
        ScheduleActor actor = ScheduleActor.of(3L, "bob", 20L, true, List.of("know:general:work"));
        assertEquals(3L, actor.userId());
        assertEquals("bob", actor.username());
        assertTrue(actor.admin());
        assertTrue(actor.hasPermission("know:general:work"));
        assertThrows(ServiceException.class, () -> ScheduleActor.of(null, "bob", 20L, false, Set.of()));
        assertThrows(ServiceException.class, () -> ScheduleActor.of(3L, " ", 20L, false, Set.of()));
    }
}
