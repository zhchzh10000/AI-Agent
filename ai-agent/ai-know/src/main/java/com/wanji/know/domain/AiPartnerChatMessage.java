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
 * 智能伙伴首页消息 ai_partner_chat_message
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_partner_chat_message")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiPartnerChatMessage extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("session_id")
    private Long sessionId;

    private String role;

    private String content;

    @TableField("message_order")
    private Integer messageOrder;

    @TableField("context_instance_id")
    private Long contextInstanceId;

    @TableField("context_agent_unique_key")
    private String contextAgentUniqueKey;

    @TableField("reply_to_message_id")
    private Long replyToMessageId;

    @TableField("quote_preview")
    private String quotePreview;

    @TableField("elapsed_ms")
    private Long elapsedMs;

    /** 用户消息是否开启新话题：true 时模型上下文从此条起算，忽略更早消息 */
    @TableField("new_topic")
    private Integer newTopic;
}
