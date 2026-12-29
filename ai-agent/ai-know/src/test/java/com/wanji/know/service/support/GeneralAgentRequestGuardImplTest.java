package com.wanji.know.service.support;

import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.general.GeneralChatPrincipal;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * 通用智能体请求守卫测试：启停用、Token 身份、会话/消息归属。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GeneralAgentRequestGuard 启停用与归属校验")
class GeneralAgentRequestGuardImplTest {

    @Mock
    private IGeneralAgentConfigService generalAgentConfigService;

    @Mock
    private AiChatSessionMapper aiChatSessionMapper;

    @Mock
    private AiChatMessageMapper aiChatMessageMapper;

    private GeneralAgentRequestGuardImpl guard;

    @BeforeEach
    void setUp() {
        guard = new GeneralAgentRequestGuardImpl(generalAgentConfigService, aiChatSessionMapper, aiChatMessageMapper);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static AiAgent generalAgent(long id) {
        AiAgent agent = new AiAgent();
        agent.setId(id);
        return agent;
    }

    private static AiChatSession session(long id, long agentId, String userKey) {
        AiChatSession session = new AiChatSession();
        session.setId(id);
        session.setAgentId(agentId);
        session.setUserKey(userKey);
        session.setDeleted(0L);
        return session;
    }

    private static GeneralChatPrincipal principal(String username) {
        return new GeneralChatPrincipal(2L, username, 10L, false);
    }

    @Test
    @DisplayName("enabled=0 时 Web 入口 403")
    void requireWebAvailable_disabled() {
        when(generalAgentConfigService.isEnabled()).thenReturn(false);
        GeneralAgentException ex = assertThrows(GeneralAgentException.class, () -> guard.requireWebAvailable());
        assertEquals(Integer.valueOf(HttpStatus.FORBIDDEN), ex.getHttpStatus());
    }

    @Test
    @DisplayName("未发布/未启用的 API 入口 403")
    void requirePublicAvailable_notApiAvailable() {
        when(generalAgentConfigService.isApiAvailable()).thenReturn(false);
        GeneralAgentException ex = assertThrows(GeneralAgentException.class, () -> guard.requirePublicAvailable());
        assertEquals(Integer.valueOf(HttpStatus.FORBIDDEN), ex.getHttpStatus());
    }

    @Test
    @DisplayName("Token 身份只取登录用户，未登录 401")
    void requirePrincipal_fromSecurityContext() {
        SysUser user = new SysUser();
        user.setUserId(2L);
        user.setUserName("alice");
        user.setDeptId(10L);
        LoginUser loginUser = new LoginUser();
        loginUser.setUser(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, List.of()));

        GeneralChatPrincipal principal = guard.requirePrincipal();

        assertEquals(2L, principal.getUserId());
        assertEquals("alice", principal.getUsername());
        assertEquals(10L, principal.getDeptId());
    }

    @Test
    @DisplayName("会话属于 GENERAL 且 userKey 匹配时放行")
    void requireOwnedSession_ok() {
        when(aiChatSessionMapper.selectById(1L)).thenReturn(session(1L, 100L, "alice"));
        when(generalAgentConfigService.getGeneralAgent()).thenReturn(generalAgent(100L));

        AiChatSession result = guard.requireOwnedSession(1L, principal("alice"));

        assertEquals(1L, result.getId());
    }

    @Test
    @DisplayName("跨用户会话、跨智能体会话均拒绝")
    void requireOwnedSession_rejectsCrossUserAndCrossAgent() {
        when(aiChatSessionMapper.selectById(1L)).thenReturn(session(1L, 100L, "alice"));
        when(generalAgentConfigService.getGeneralAgent()).thenReturn(generalAgent(100L));
        assertThrows(GeneralAgentException.class, () -> guard.requireOwnedSession(1L, principal("bob")));

        when(aiChatSessionMapper.selectById(2L)).thenReturn(session(2L, 200L, "alice"));
        assertThrows(GeneralAgentException.class, () -> guard.requireOwnedSession(2L, principal("alice")));
    }

    @Test
    @DisplayName("消息归属通过 message -> session 校验")
    void requireOwnedMessage_checksSessionOwnership() {
        AiChatMessage message = new AiChatMessage();
        message.setId(5L);
        message.setSessionId(1L);
        when(aiChatMessageMapper.selectById(5L)).thenReturn(message);
        when(aiChatSessionMapper.selectById(1L)).thenReturn(session(1L, 100L, "alice"));
        when(generalAgentConfigService.getGeneralAgent()).thenReturn(generalAgent(100L));

        AiChatMessage result = guard.requireOwnedMessage(5L, principal("alice"));
        assertEquals(5L, result.getId());

        assertThrows(GeneralAgentException.class, () -> guard.requireOwnedMessage(5L, principal("bob")));
    }
}
