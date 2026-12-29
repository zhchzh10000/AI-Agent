package com.wanji.know.schedule;

import java.util.Date;

/**
 * 领取结果：调度器/执行服务拿到后提交工作线程。
 *
 * @param runId       运行 ID
 * @param taskId      任务 ID
 * @param userId      任务创建人 ID
 * @param userKey     任务创建人用户名
 * @param agentId     智能体 ID
 * @param sessionId   固定会话 ID
 * @param mode        执行模式 chat/work
 * @param specJson    本轮配置快照
 * @param scheduledAt 计划时刻；手动触发为 null
 */
public record ClaimResult(Long runId,
                          Long taskId,
                          Long userId,
                          String userKey,
                          Long agentId,
                          Long sessionId,
                          String mode,
                          String specJson,
                          Date scheduledAt) {
}
