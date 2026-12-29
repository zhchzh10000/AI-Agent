package com.wanji.web.controller.know;

import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.dto.general.GeneralChatPrincipal;
import com.wanji.know.dto.request.TaskChatRequest;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.service.support.AccessibleKnowledgeResolver;
import com.wanji.know.service.support.ChatConcurrencyLimiter;
import com.wanji.know.service.support.GeneralAgentRequestGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 通用智能体从公开页 / 三方 API 流式入口进入时的守卫与响应契约。
 */
@ExtendWith(MockitoExtension.class)
class PublicChatControllerGeneralStreamTest {

    @Mock
    private AiAgentMapper aiAgentMapper;

    @Mock
    private GeneralAgentRequestGuard generalAgentRequestGuard;

    @Mock
    private IGeneralAgentConfigService generalAgentConfigService;

    @Mock
    private AccessibleKnowledgeResolver accessibleKnowledgeResolver;

    @Mock
    private IAiChatService aiChatService;

    @Mock
    private ChatConcurrencyLimiter chatConcurrencyLimiter;

    @InjectMocks
    private PublicChatController controller;

    @Test
    void streamWithoutTokenReturnsJson401() {
        givenGeneralAgent();
        when(generalAgentRequestGuard.requirePrincipal())
                .thenThrow(new GeneralAgentException("请先登录", 401));

        ResponseEntity<?> response = stream(request());

        assertEquals(401, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
        assertInstanceOf(AjaxResult.class, response.getBody());
    }

    @Test
    void streamWhenGeneralAgentDisabledReturnsJson403() {
        givenGeneralAgent();
        org.mockito.Mockito.doThrow(new GeneralAgentException("通用智能体不可用", 403))
                .when(generalAgentRequestGuard).requirePublicAvailable();

        ResponseEntity<?> response = stream(request());

        assertEquals(403, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
        assertEquals(403, ((AjaxResult) response.getBody()).get(AjaxResult.CODE_TAG));
    }

    @Test
    void streamWithNoAccessibleKnowledgeReturnsJson403() {
        givenGeneralAgent();
        givenPrincipal();
        givenConfig(false);
        when(accessibleKnowledgeResolver.validateAndNormalize(1L, null)).thenReturn(List.of());

        ResponseEntity<?> response = stream(request());

        assertEquals(403, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
        assertEquals(403, ((AjaxResult) response.getBody()).get(AjaxResult.CODE_TAG));
        assertEquals("暂无可检索的知识库，请联系管理员",
                ((AjaxResult) response.getBody()).get(AjaxResult.MSG_TAG));
    }

    @Test
    void streamWithEmptyExplicitKnowledgeSelectionReturnsJson400() {
        givenGeneralAgent();
        givenPrincipal();
        givenConfig(false);
        when(accessibleKnowledgeResolver.validateAndNormalize(eq(1L), eq(List.<Long>of()))).thenReturn(List.of());

        TaskChatRequest request = request();
        request.setSelectedKnowledgeIds(List.of());

        ResponseEntity<?> response = stream(request);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
    }

    @Test
    void streamGeneralUsesTokenIdentityAndApiSource() {
        givenGeneralAgent();
        givenPrincipal();
        givenConfig(false);
        when(accessibleKnowledgeResolver.validateAndNormalize(1L, null)).thenReturn(List.of(10L));
        when(aiChatService.streamChatWithMetadata(any(), eq(true), isNull())).thenReturn(Flux.empty());
        when(chatConcurrencyLimiter.limit(eq("alice"), any())).thenAnswer(invocation -> invocation.getArgument(1));

        Object result = controller.streamMessage(request(), new MockHttpServletResponse());

        assertInstanceOf(SseEmitter.class, result);
        ArgumentCaptor<TaskChatRequest> captor = ArgumentCaptor.forClass(TaskChatRequest.class);
        verify(aiChatService).streamChatWithMetadata(captor.capture(), eq(true), isNull());
        TaskChatRequest sent = captor.getValue();
        assertEquals("alice", sent.getExternalUserKey());
        assertNull(sent.getUsername());
        assertNull(sent.getTicketNo());
        assertEquals("api", sent.getChatSource());
        assertEquals(List.of(10L), sent.getSelectedKnowledgeIds());
    }

    @Test
    void normalAgentPublishedFailureStillReturnsJsonBody() {
        AiAgent agent = new AiAgent();
        agent.setAgentType(AgentType.NORMAL);
        agent.setStatus("close");
        when(aiAgentMapper.selectOne(any())).thenReturn(agent);

        ResponseEntity<?> response = stream(request());

        assertEquals(403, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
        assertTrue(response.getBody() instanceof AjaxResult);
    }

    private ResponseEntity<?> stream(TaskChatRequest request) {
        Object result = controller.streamMessage(request, new MockHttpServletResponse());
        return (ResponseEntity<?>) result;
    }

    private TaskChatRequest request() {
        TaskChatRequest request = new TaskChatRequest();
        request.setUniqueKey("general_kb");
        request.setMessage("你好");
        return request;
    }

    private void givenGeneralAgent() {
        AiAgent agent = new AiAgent();
        agent.setId(1L);
        agent.setUniqueKey("general_kb");
        agent.setAgentType(AgentType.GENERAL);
        when(aiAgentMapper.selectOne(any())).thenReturn(agent);
    }

    private void givenPrincipal() {
        when(generalAgentRequestGuard.requirePrincipal())
                .thenReturn(new GeneralChatPrincipal(1L, "alice", 2L, false));
    }

    private void givenConfig(boolean webSearchEnabled) {
        AiGeneralAgentConfig config = new AiGeneralAgentConfig();
        config.setWebSearchEnabled(webSearchEnabled);
        when(generalAgentConfigService.getConfig()).thenReturn(config);
    }
}
