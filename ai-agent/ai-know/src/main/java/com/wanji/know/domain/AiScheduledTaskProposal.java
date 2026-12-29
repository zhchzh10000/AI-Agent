package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 工作模式定时任务草案 ai_scheduled_task_proposal。
 *
 * <p>模型只能生成草案（pending）；用户点击确认后才由确认接口创建真正的定时任务。
 * confirmed 长期保留用于审计与历史卡片，cancelled/expired 按保留期清理。</p>
 */
@Data
@TableName("ai_scheduled_task_proposal")
public class AiScheduledTaskProposal {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 创建人 sys_user.user_id */
    @TableField(value = "user_id")
    private Long userId;

    /** 创建人用户名 */
    @TableField(value = "user_key")
    private String userKey;

    /** 会话智能体ID */
    @TableField(value = "agent_id")
    private Long agentId;

    /** 发起草案的工作会话ID */
    @TableField(value = "session_id")
    private Long sessionId;

    /** 所属助手消息ID */
    @TableField(value = "message_id")
    private Long messageId;

    /** ScheduleSpec 草案快照（mode=work, modelId=null） */
    @TableField(value = "spec_json")
    private String specJson;

    /** 状态：pending/confirmed/cancelled/expired */
    @TableField(value = "state")
    private String state;

    /** 确认后创建的 ai_scheduled_task.id */
    @TableField(value = "task_id")
    private Long taskId;

    /** 草案过期时间 */
    @TableField(value = "expire_at")
    private Date expireAt;

    /** 创建时间 */
    @TableField(value = "create_time")
    private Date createTime;

    /** 更新时间 */
    @TableField(value = "update_time")
    private Date updateTime;
}
