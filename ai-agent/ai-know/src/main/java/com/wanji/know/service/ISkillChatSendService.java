package com.wanji.know.service;

import com.wanji.know.dto.request.SkillChatSendRequest;
import com.wanji.know.dto.skill.SkillChatSendResponse;

/**
 * 技能「立即使用」整包对话（非 SSE）。
 */
public interface ISkillChatSendService {

    SkillChatSendResponse send(SkillChatSendRequest request, String username);

    /** 对外已发布技能整包发送（非流式） */
    SkillChatSendResponse sendForPublished(SkillChatSendRequest request, String username);
}
