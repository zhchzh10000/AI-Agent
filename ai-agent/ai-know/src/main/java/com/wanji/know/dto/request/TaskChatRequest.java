package com.wanji.know.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 任务模式聊天请求。
 *
 * <p>在 {@link ChatRequest} 基础上加任务模式专属字段；路由 {@code uniqueKey}/{@code message}
 * 等仍沿用父类校验。
 *
 * @author wanji
 * @date 2026-09-23
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TaskChatRequest extends ChatRequest {

    /** 断连重连用：已有任务执行记录 id（可选，L0 仅用于回读状态） */
    private Long taskId;

    /** 步骤上限（可选，默认 4） */
    private Integer stepMax;

    /**
     * 定时任务轮次：跳过会话历史、禁止联网规划；仅服务端 Runner 写入。
     */
    @JsonIgnore
    private Boolean scheduledRound;

    /**
     * 当前定时运行 ID：固定会话准入时排除自身；仅服务端 Runner 写入。
     */
    @JsonIgnore
    private Long scheduleRunId;

    /** 定时轮次规划超时（秒）；仅服务端 Runner 写入 */
    @JsonIgnore
    private Integer plannerTimeoutSeconds;

    /** 定时轮次单步超时（秒）；仅服务端 Runner 写入 */
    @JsonIgnore
    private Integer stepTimeoutSeconds;

    /** 定时轮次汇总超时（秒）；仅服务端 Runner 写入 */
    @JsonIgnore
    private Integer aggregationTimeoutSeconds;
}
