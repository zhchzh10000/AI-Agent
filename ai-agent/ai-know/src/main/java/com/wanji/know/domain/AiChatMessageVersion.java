package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 聊天消息版本对象 ai_chat_message_version
 * 存储每次重新生成的历史回答
 *
 * @author wanji
 * @date 2026-03-04
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_chat_message_version")
public class AiChatMessageVersion extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联的 AI 消息ID */
    @TableField(value = "message_id")
    private Long messageId;

    /** 版本序号，从 1 开始 */
    @TableField(value = "version_order")
    private Integer versionOrder;

    /** 该版本的回复内容 */
    @TableField(value = "content")
    private String content;

    /** 引用列表 JSON，如 [{"documentId":"","documentName":"","snippet":""}] */
    @TableField(value = "references_json")
    private String referencesJson;

    /** 句级溯源 JSON：[{sentenceText,startOffset,endOffset,citations:[...]}]，版本快照独立保存 */
    @TableField(value = "sentence_refs_json")
    private String sentenceRefsJson;

    /** 该版本是否使用联网检索：0-否，1-是 */
    @TableField(value = "used_web_search")
    private Integer usedWebSearch;

    /** 该版本生成时使用的对话模型快照 */
    @TableField(value = "chat_model_name")
    private String chatModelName;

    /** 该版本启用联网时使用的联网检索模型快照 */
    @TableField(value = "web_search_engine")
    private String webSearchEngine;
}
