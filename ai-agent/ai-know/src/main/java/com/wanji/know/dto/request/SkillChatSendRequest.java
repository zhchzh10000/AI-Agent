package com.wanji.know.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 技能对话整包发送（非流式）：用户消息需已入库，本接口生成助手回复并落库。
 */
@Data
public class SkillChatSendRequest {

    /** 个人技能实例 ID（智能伙伴）；与 skillId 二选一，优先 instanceId */
    private Long instanceId;

    private Long skillId;

    private Long sessionId;

    /** 已入库的用户消息 id（用于 GET 引用与 reply_to） */
    private Long userMessageId;

    /** 发给模型的用户正文（与入库内容一致或模型可读形式） */
    private String message;

    private List<String> attachmentUrls = new ArrayList<>();

    @JsonAlias("refine_skill")
    private Boolean refineSkill;
}
