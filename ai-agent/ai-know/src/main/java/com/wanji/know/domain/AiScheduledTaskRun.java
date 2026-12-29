package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 聊天定时任务运行记录 ai_scheduled_task_run。
 *
 * <p>每次自动或手动执行新增一行；{@code active_task} 是数据库生成列，
 * 仅 running 时取 task_id，用于唯一索引保证同一任务最多一条运行中记录，实体中不映射。</p>
 */
@Data
@TableName("ai_scheduled_task_run")
public class AiScheduledTaskRun {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务ID */
    @TableField(value = "task_id")
    private Long taskId;

    /** 触发来源：timer/manual */
    @TableField(value = "trigger_kind")
    private String triggerKind;

    /** 计划时刻；手动触发为空 */
    @TableField(value = "scheduled_at")
    private Date scheduledAt;

    /** 开始时间 */
    @TableField(value = "started_at")
    private Date startedAt;

    /** 结束时间 */
    @TableField(value = "ended_at")
    private Date endedAt;

    /** 运行状态：running/success/failed */
    @TableField(value = "state")
    private String state;

    /** 执行模式：chat/work */
    @TableField(value = "mode")
    private String mode;

    /** 本轮配置快照 */
    @TableField(value = "spec_json")
    private String specJson;

    /** 关联 ai_chat_task.id，对话模式 start 事件到达后绑定 */
    @TableField(value = "chat_task_id")
    private Long chatTaskId;

    /** 关联 ai_agent_run.run_id，工作模式 start 事件到达后绑定 */
    @TableField(value = "workbench_run_id")
    private String workbenchRunId;

    /** 关联 ai_chat_message.id（回答消息） */
    @TableField(value = "message_id")
    private Long messageId;

    /** 运行中阶段提示 + 累计正文 */
    @TableField(value = "progress")
    private String progress;

    /** 失败原因，最长 300 字符 */
    @TableField(value = "error_text")
    private String errorText;

    /** 未读标记：0/1 */
    @TableField(value = "unread")
    private Integer unread;
}
