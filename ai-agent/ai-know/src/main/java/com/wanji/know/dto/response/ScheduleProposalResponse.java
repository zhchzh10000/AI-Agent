package com.wanji.know.dto.response;

import com.wanji.know.schedule.ScheduleSpec;
import lombok.Data;

/**
 * 工作模式定时任务草案视图（列表与 SSE 事件共用）。
 */
@Data
public class ScheduleProposalResponse {

    private Long id;
    private Long sessionId;
    private Long messageId;
    private Long agentId;
    private String agentName;
    private ScheduleSpec spec;
    /** 预计/当前下次执行时间 yyyy-MM-dd HH:mm */
    private String nextRun;
    /** 调度时区 ID，如 Asia/Shanghai */
    private String timezone;
    /** pending/confirmed/cancelled/expired */
    private String state;
    /** 确认后创建的任务 ID */
    private Long taskId;
    /** 关联任务状态（enabled/paused/completed/deleted），仅 confirmed 有值 */
    private String taskState;
    /** 过期时间 yyyy-MM-dd HH:mm:ss */
    private String expireAt;
    /** 当前用户启用的工作技能数（仅提示用，实际执行时按届时启用技能运行） */
    private int enabledWorkSkillCount;
    /** 是否通用智能体草案 */
    private boolean generalAgent;
    /** 任务内容质量软提示（过长或疑似复制技能说明原文）；正常为空 */
    private String promptWarning;
}
