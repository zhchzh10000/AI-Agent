package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 外部渠道与会话映射
 */
@Data
@TableName("ai_external_channel_session")
public class AiExternalChannelSession {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("channel_id")
    private Long channelId;

    @TableField("feishu_open_id")
    private String feishuOpenId;

    @TableField("chat_id")
    private String chatId;

    @TableField("session_id")
    private Long sessionId;

    /** 飞书用户选中的知识库 ID，逗号分隔 */
    @TableField("selected_knowledge_ids")
    private String selectedKnowledgeIds;
}
