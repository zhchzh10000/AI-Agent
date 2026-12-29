package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 聊天反馈对象 ai_chat_feedback
 *
 * @author wanji
 * @date 2026-02-03
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_chat_feedback")
public class AiChatFeedback extends BaseEntity {

    /**
     * 主键ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 消息ID
     */
    @TableField(value = "message_id")
    private Long messageId;

    /**
     * 来源：platform / feishu / ticket
     */
    @TableField(value = "source")
    private String source;

    /**
     * 版本序号：NULL/0 表示最新版本，1、2、3... 表示历史第 N 次回答
     */
    @TableField(value = "version_order")
    private Integer versionOrder;

    /**
     * 反馈类型：like, dislike
     */
    @TableField(value = "type")
    private String type;

    /**
     * 反馈内容（拉踩时可填写）
     */
    @TableField(value = "content")
    private String content;

    /**
     * 反馈原因标签，逗号分隔，如：内容准确,易于理解
     */
    @TableField(value = "reason_tags")
    private String reasonTags;

    /**
     * 试运营打分 1-10，试运营时有值
     */
    @TableField(value = "score")
    private Byte score;
}
