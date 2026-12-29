package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 聊天定时任务 ai_scheduled_task。
 *
 * <p>一条任务绑定一个固定会话，保存完整 {@code ScheduleSpec} 快照。
 * 删除为软删除（state=deleted），任务行保留用于审计。</p>
 */
@Data
@TableName("ai_scheduled_task")
public class AiScheduledTask {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 创建人 sys_user.user_id */
    @TableField(value = "user_id")
    private Long userId;

    /** 创建人用户名，对应 ai_chat_session.user_key */
    @TableField(value = "user_key")
    private String userKey;

    /** 智能体ID */
    @TableField(value = "agent_id")
    private Long agentId;

    /** 固定会话ID */
    @TableField(value = "session_id")
    private Long sessionId;

    /** 完整 ScheduleSpec 快照（不含知识库） */
    @TableField(value = "spec_json")
    private String specJson;

    /** 计划状态：enabled/paused/completed/deleted */
    @TableField(value = "state")
    private String state;

    /** 执行模式：chat/work */
    @TableField(value = "mode")
    private String mode;

    /** 下次执行时间 */
    @TableField(value = "next_run")
    private Date nextRun;

    /** 创建时间 */
    @TableField(value = "create_time")
    private Date createTime;

    /** 更新时间 */
    @TableField(value = "update_time")
    private Date updateTime;
}
