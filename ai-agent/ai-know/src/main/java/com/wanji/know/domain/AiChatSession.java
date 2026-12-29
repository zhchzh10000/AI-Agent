package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 聊天会话对象 ai_chat_session
 *
 * @author wanji
 * @date 2026-02-03
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_chat_session")
public class AiChatSession extends BaseEntity {

    /**
     * 主键ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 智能体ID
     */
    @TableField(value = "agent_id")
    private Long agentId;

    /**
     * 会话标题
     */
    @TableField(value = "title")
    private String title;

    /**
     * 会话唯一标识
     */
    @TableField(value = "session_key")
    private String sessionKey;

    /**
     * 用户标识（可以是用户名或用户ID）
     */
    @TableField(value = "user_key")
    private String userKey;

    /**
     * 来源：platform / feishu / ticket / api
     */
    @TableField(value = "source")
    private String source;

    /**
     * 通用智能体会话创建时的配置快照 JSON：defaultModelId/systemPrompt。
     * 已有会话沿用快照，新会话使用最新配置。
     */
    @TableField(value = "general_config_snapshot_json")
    private String generalConfigSnapshotJson;

    /**
     * 逻辑删除字段：deleted_at（时间戳，单位：毫秒）
     * - 未删除：0 / NULL
     * - 已删除：当前时间戳（System.currentTimeMillis()）
     *
     * 说明：这里不使用 @TableLogic，避免 mybatis-plus 逻辑删除拦截影响统计 SQL
     *（统计需要仍然能关联到会话，从而保留打分统计）。
     */
    @TableField(value = "deleted")
    private Long deleted;

    /**
     * 手动压缩后的历史摘要：非空时组装上下文用它替换原始历史，使整体上下文占用降到 10% 以内。
     * 由「上下文进度条点击压缩」触发 LLM 总结写入；清空即撤销压缩。
     */
    @TableField(value = "history_summary")
    private String historySummary;

    /**
     * 手动压缩后的附件摘要（JSON）：非空时组装上下文用它替换附件全文（PURE_ATTACHMENT 意图除外，
     * 查雷同/错别字等需全文逐字对照的场景仍送原文）。结构：[{"name":fileName,"summary":摘要或原文}]。
     * 由「上下文进度条点击压缩」与历史摘要同批生成写入；清空即撤销。
     */
    @TableField(value = "attachment_summary_compact")
    private String attachmentSummaryCompact;

    /** 会话消息数（非持久字段，列表查询时批量回填，供前端长会话提示） */
    @TableField(exist = false)
    private Integer messageCount;

    /** 是否置顶：0-否 1-是。列表按 is_top DESC, update_time DESC 排序（置顶在前，提问后自动把该会话刷到最后活跃）。 */
    @TableField(value = "is_top")
    private Boolean isTop;

    /** 是否正在压缩上下文（非持久字段，由 Redis 标志 chat:compact:{id} 回填，供前端跨页面/刷新恢复"压缩中"态） */
    @TableField(exist = false)
    private Boolean compacting;
}
