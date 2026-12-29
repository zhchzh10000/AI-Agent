package com.wanji.know.service.support;

import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.general.GeneralChatPrincipal;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * 通用智能体请求守卫实现：所有校验失败均失败关闭。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GeneralAgentRequestGuardImpl implements GeneralAgentRequestGuard {

    private final IGeneralAgentConfigService generalAgentConfigService;

    private final AiChatSessionMapper aiChatSessionMapper;

    private final AiChatMessageMapper aiChatMessageMapper;

    @Override
    public void requireWebAvailable() {
        if (!generalAgentConfigService.isEnabled()) {
            throw new GeneralAgentException("通用智能体不可用", HttpStatus.FORBIDDEN);
        }
    }

    @Override
    public void requirePublicAvailable() {
        if (!generalAgentConfigService.isApiAvailable()) {
            throw new GeneralAgentException("通用智能体不可用", HttpStatus.FORBIDDEN);
        }
    }

    @Override
    public GeneralChatPrincipal requirePrincipal() {
        LoginUser loginUser;
        try {
            loginUser = SecurityUtils.getLoginUser();
        } catch (Exception e) {
            throw new GeneralAgentException("请先登录", HttpStatus.UNAUTHORIZED);
        }
        if (loginUser == null) {
            throw new GeneralAgentException("请先登录", HttpStatus.UNAUTHORIZED);
        }
        SysUser user = loginUser.getUser();
        if (user == null || user.getUserId() == null || user.getUserName() == null) {
            throw new GeneralAgentException("请先登录", HttpStatus.UNAUTHORIZED);
        }
        return new GeneralChatPrincipal(user.getUserId(), user.getUserName(), user.getDeptId(), user.isAdmin());
    }

    @Override
    public AiChatSession requireOwnedSession(Long sessionId, GeneralChatPrincipal principal) {
        if (sessionId == null) {
            throw new GeneralAgentException("sessionId 不能为空", HttpStatus.BAD_REQUEST);
        }
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        if (com.wanji.know.constant.ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        AiAgent generalAgent = generalAgentConfigService.getGeneralAgent();
        if (!Objects.equals(generalAgent.getId(), session.getAgentId())) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        // 通用智能体个人页即使管理员也只看本人会话；管理员审计走独立接口
        if (!Objects.equals(principal.getUsername(), session.getUserKey())) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        return session;
    }

    @Override
    public AiChatSession requireOwnedGeneralWorkSession(Long sessionId, GeneralChatPrincipal principal) {
        if (sessionId == null) {
            throw new GeneralAgentException("sessionId 不能为空", HttpStatus.BAD_REQUEST);
        }
        if (!generalAgentConfigService.isWorkModeEnabled()) {
            throw new GeneralAgentException("通用智能体工作模式未开放", HttpStatus.FORBIDDEN);
        }
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        if (!com.wanji.know.constant.ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        AiAgent generalAgent = generalAgentConfigService.getGeneralAgent();
        if (!Objects.equals(generalAgent.getId(), session.getAgentId())) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        // 工作会话同样不放过超级管理员；管理员只能走审计接口
        if (!Objects.equals(principal.getUsername(), session.getUserKey())) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        return session;
    }

    @Override
    public AiChatMessage requireOwnedMessage(Long messageId, GeneralChatPrincipal principal) {
        if (messageId == null) {
            throw new GeneralAgentException("messageId 不能为空", HttpStatus.BAD_REQUEST);
        }
        AiChatMessage message = aiChatMessageMapper.selectById(messageId);
        if (message == null || message.getSessionId() == null) {
            throw new GeneralAgentException("消息不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        requireOwnedSession(message.getSessionId(), principal);
        return message;
    }
}
