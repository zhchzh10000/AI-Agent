package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 技能使用页消息 ai_skill_chat_message
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_skill_chat_message")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiSkillChatMessage extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("session_id")
    private Long sessionId;

    private String role;

    private String content;

    @TableField("message_order")
    private Integer messageOrder;

    @TableField("reply_to_message_id")
    private Long replyToMessageId;

    @TableField("quote_preview")
    private String quotePreview;

    @TableField("elapsed_ms")
    private Long elapsedMs;
}
