package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 任务模式执行记录 ai_chat_task
 *
 * <p>每发起一次「工作任务模式」执行即落一行：存计划、当前步、每步中间产物、
 * 最终汇总文本与落库的 assistant 消息 id。任务在单个 SSE 请求内跑完，该行用于
 * 断连重连 / 跨 Pod 读状态（K8s 多实例无粘性）。
 *
 * @author wanji
 * @date 2026-09-23
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_chat_task")
public class AiChatTask extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 智能体ID */
    @TableField(value = "agent_id")
    private Long agentId;

    /** 会话ID */
    @TableField(value = "session_id")
    private Long sessionId;

    /** 用户标识（可以是用户名或用户ID） */
    @TableField(value = "user_key")
    private String userKey;

    /** 执行状态：running / done / failed / aborted */
    @TableField(value = "status")
    private String status;

    /** 步骤数组 JSON：[{"stepType":"...","query":"...","label":"..."}] */
    @TableField(value = "plan_json")
    private String planJson;

    /** 当前步索引（从 0 起） */
    @TableField(value = "step_index")
    private Integer stepIndex;

    /** 每步已产出的中间结果 JSON 数组 */
    @TableField(value = "step_results_json")
    private String stepResultsJson;

    /** 最终汇总文本（同时落 assistant 消息） */
    @TableField(value = "product_text")
    private String productText;

    /** 落库的 assistant 消息 id */
    @TableField(value = "message_id")
    private Long messageId;
}
