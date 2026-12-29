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
 * 技能使用页会话 ai_skill_chat_session
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_skill_chat_session")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiSkillChatSession extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("instance_id")
    private Long instanceId;

    @TableField("skill_id")
    private Long skillId;

    private String title;

    @TableField("session_key")
    private String sessionKey;

    @TableField("user_key")
    private String userKey;

    @TableField("deleted")
    private Long deleted;

    /** 非表字段：列表接口附带消息条数 */
    @TableField(exist = false)
    private Integer messageCount;
}
