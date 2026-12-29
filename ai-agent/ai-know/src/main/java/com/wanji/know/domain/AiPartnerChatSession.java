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
 * 智能伙伴首页会话 ai_partner_chat_session
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_partner_chat_session")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiPartnerChatSession extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    @TableField("session_key")
    private String sessionKey;

    @TableField("user_key")
    private String userKey;

    @TableField("deleted")
    private Long deleted;

    @TableField(exist = false)
    private Integer messageCount;
}
