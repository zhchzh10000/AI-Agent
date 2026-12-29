package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 智能体聊天问答补充录入知识库关联
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_chat_kb_supplement")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiChatKbSupplement extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("agent_id")
    private Long agentId;

    @TableField("session_id")
    private Long sessionId;

    @TableField("message_id")
    private Long messageId;

    @TableField("version_order")
    private Integer versionOrder;

    @TableField("user_key")
    private String userKey;

    @TableField("document_id")
    private Long documentId;

    @TableField("knowledge_id")
    private Long knowledgeId;

    @TableField("question_text")
    private String questionText;

    private String title;

    @TableLogic(value = "0", delval = "UNIX_TIMESTAMP(NOW(3)) * 1000")
    private Long deleted;
}
