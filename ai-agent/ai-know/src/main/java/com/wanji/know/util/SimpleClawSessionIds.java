package com.wanji.know.util;

import com.wanji.common.exception.ServiceException;

/**
 * SimpleClaw 持久会话 ID：partner 与技能中心各自命名空间，避免同用户下 numeric id 冲突。
 */
public final class SimpleClawSessionIds {

    private static final String PARTNER_PREFIX = "partner";
    private static final String SKILL_PREFIX = "skill";
    private static final String AGENT_SKILL_PREFIX = "agentskill";

    private SimpleClawSessionIds() {
    }

    public static String partner(Long sessionId) {
        return format(PARTNER_PREFIX, sessionId);
    }

    public static String skill(Long sessionId) {
        return format(SKILL_PREFIX, sessionId);
    }

    /**
     * 智能体聊天页串联技能模型专用命名空间，避免与 partner / skill 聊天会话串台。
     */
    public static String agentSkill(Long sessionId) {
        return format(AGENT_SKILL_PREFIX, sessionId);
    }

    private static String format(String prefix, Long sessionId) {
        if (sessionId == null) {
            throw new ServiceException("sessionId 不能为空");
        }
        String id = prefix + "-" + sessionId;
        if (!id.matches("[A-Za-z0-9_-]+")) {
            throw new ServiceException("sessionId 含非法字符");
        }
        return id;
    }
}
