package com.wanji.know.service.support;

import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.general.GeneralChatPrincipal;

/**
 * 通用智能体请求守卫：启停用、Token 身份、会话/消息归属。
 *
 * <p>所有通用智能体的 Web/API 会话与消息入口都必须调用对应守卫；普通智能体保持原逻辑。</p>
 */
public interface GeneralAgentRequestGuard {

    /** Web 入口可用：config.enabled=1 */
    void requireWebAvailable();

    /** 公开/API 入口可用：config.enabled=1 且 agent.status=open */
    void requirePublicAvailable();

    /** 以 Token 用户构造不可变身份，未登录返回 401 */
    GeneralChatPrincipal requirePrincipal();

    /** 校验 session 属于 GENERAL，且 userKey 等于 Token 用户名；拒绝工作会话 */
    AiChatSession requireOwnedSession(Long sessionId, GeneralChatPrincipal principal);

    /** 校验 GENERAL 工作会话：source=workbench、本人、未删除、工作模式已开放；不放行超级管理员 */
    AiChatSession requireOwnedGeneralWorkSession(Long sessionId, GeneralChatPrincipal principal);

    /** 通过 message -> session 校验归属，禁止仅按 messageId 操作 */
    AiChatMessage requireOwnedMessage(Long messageId, GeneralChatPrincipal principal);
}
