package com.wanji.know.service.support;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.general.KnowledgeAccessContext;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.system.mapper.SysUserMapper;
import com.wanji.system.service.ISysDeptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * 通用智能体动态知识库范围解析测试。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AccessibleKnowledgeResolver 动态范围与越权校验")
class AccessibleKnowledgeResolverImplTest {

    @Mock
    private AiKnowledgeMapper aiKnowledgeMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private ISysDeptService sysDeptService;

    @Mock
    private IGeneralAgentConfigService generalAgentConfigService;

    private AccessibleKnowledgeResolverImpl resolver;

    @BeforeEach
    void setUp() {
        resolver = new AccessibleKnowledgeResolverImpl(aiKnowledgeMapper, sysUserMapper, sysDeptService,
                generalAgentConfigService);
    }

    private static SysUser user(long userId, Long deptId) {
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setUserName("user" + userId);
        user.setDeptId(deptId);
        user.setStatus("0");
        user.setDelFlag("0");
        return user;
    }

    private static AiKnowledge kb(long id, long deptId, int shared) {
        AiKnowledge kb = new AiKnowledge();
        kb.setId(id);
        kb.setDeptId(deptId);
        kb.setLevel(2);
        kb.setShared(shared);
        return kb;
    }

    private static AiGeneralAgentConfig config(boolean includeShared, int maxKbIds) {
        AiGeneralAgentConfig config = new AiGeneralAgentConfig();
        config.setIncludeShared(includeShared);
        config.setMaxKbIds(maxKbIds);
        return config;
    }

    @Test
    @DisplayName("管理员返回全部二级库")
    void admin_returnsAllLeaves() {
        when(sysUserMapper.selectUserById(1L)).thenReturn(user(1L, 10L));
        when(aiKnowledgeMapper.selectList(any(Wrapper.class))).thenReturn(List.of(kb(1L, 10L, 0), kb(2L, 20L, 0)));

        assertEquals(List.of(1L, 2L), resolver.resolveLeafIds(1L));
    }

    @Test
    @DisplayName("普通用户返回本部门及子部门库 + 共享给本部门的库")
    void normalUser_returnsOwnAndSharedLeaves() {
        when(sysUserMapper.selectUserById(2L)).thenReturn(user(2L, 10L));
        when(sysDeptService.getDeptAndChildrenIds(10L)).thenReturn(List.of(10L, 11L));
        when(generalAgentConfigService.getConfig()).thenReturn(config(true, 20));
        when(aiKnowledgeMapper.selectList(any(Wrapper.class)))
                .thenReturn(List.of(kb(1L, 10L, 0), kb(2L, 11L, 0)))
                .thenReturn(List.of(kb(3L, 20L, 1)));

        assertEquals(List.of(1L, 2L, 3L), resolver.resolveLeafIds(2L));
    }

    @Test
    @DisplayName("include_shared=0 时不返回共享库")
    void includeSharedFalse_onlyOwnLeaves() {
        when(sysUserMapper.selectUserById(2L)).thenReturn(user(2L, 10L));
        when(sysDeptService.getDeptAndChildrenIds(10L)).thenReturn(List.of(10L));
        when(generalAgentConfigService.getConfig()).thenReturn(config(false, 20));
        when(aiKnowledgeMapper.selectList(any(Wrapper.class))).thenReturn(List.of(kb(1L, 10L, 0)));

        assertEquals(List.of(1L), resolver.resolveLeafIds(2L));
    }

    @Test
    @DisplayName("无部门用户返回空集合，不放大权限")
    void noDept_returnsEmpty() {
        when(sysUserMapper.selectUserById(2L)).thenReturn(user(2L, null));

        assertEquals(List.of(), resolver.resolveLeafIds(2L));
    }

    @Test
    @DisplayName("停用或删除用户返回空集合")
    void disabledOrDeletedUser_returnsEmpty() {
        SysUser disabled = user(2L, 10L);
        disabled.setStatus("1");
        when(sysUserMapper.selectUserById(2L)).thenReturn(disabled);

        assertEquals(List.of(), resolver.resolveLeafIds(2L));
    }

    @Test
    @DisplayName("null 表示默认全部；空数组表示明确空选择；越权 ID 整体拒绝")
    void validateAndNormalize_triStateAndOverreach() {
        AccessibleKnowledgeResolverImpl spyResolver = spy(resolver);
        doReturn(List.of(1L, 2L)).when(spyResolver)
                .resolveLeafIds(eq(2L), any(KnowledgeAccessContext.class));
        when(generalAgentConfigService.getConfig()).thenReturn(config(true, 20));
        when(generalAgentConfigService.getAccessibleKbHardLimit()).thenReturn(200);

        assertEquals(List.of(1L, 2L), spyResolver.validateAndNormalize(2L, null));
        assertEquals(List.of(), spyResolver.validateAndNormalize(2L, List.of()));
        assertEquals(List.of(1L, 2L), spyResolver.validateAndNormalize(2L, List.of(1L, 2L, 2L)));

        GeneralAgentException denied = assertThrows(GeneralAgentException.class,
                () -> spyResolver.validateAndNormalize(2L, List.of(1L, 999L)));
        assertEquals(Integer.valueOf(HttpStatus.FORBIDDEN), denied.getHttpStatus());
    }

    @Test
    @DisplayName("显式数组超过 max_kb_ids 返回 400")
    void validateAndNormalize_exceedMaxKbIds() {
        AccessibleKnowledgeResolverImpl spyResolver = spy(resolver);
        doReturn(List.of(1L, 2L)).when(spyResolver)
                .resolveLeafIds(eq(2L), any(KnowledgeAccessContext.class));
        when(generalAgentConfigService.getConfig()).thenReturn(config(true, 1));

        GeneralAgentException busy = assertThrows(GeneralAgentException.class,
                () -> spyResolver.validateAndNormalize(2L, List.of(1L, 2L)));
        assertEquals(Integer.valueOf(HttpStatus.BAD_REQUEST), busy.getHttpStatus());
    }

    @Test
    @DisplayName("默认全部超过平台硬上限返回 400，不静默截断")
    void validateAndNormalize_exceedHardLimit() {
        List<Long> many = LongStream.rangeClosed(1, 201).boxed().toList();
        AccessibleKnowledgeResolverImpl spyResolver = spy(resolver);
        doReturn(many).when(spyResolver).resolveLeafIds(eq(2L), any(KnowledgeAccessContext.class));
        when(generalAgentConfigService.getAccessibleKbHardLimit()).thenReturn(200);

        GeneralAgentException busy = assertThrows(GeneralAgentException.class,
                () -> spyResolver.validateAndNormalize(2L, null));
        assertEquals(Integer.valueOf(HttpStatus.BAD_REQUEST), busy.getHttpStatus());
    }
}
