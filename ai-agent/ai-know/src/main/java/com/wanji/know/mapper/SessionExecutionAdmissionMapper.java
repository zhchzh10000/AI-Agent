package com.wanji.know.mapper;

import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;

/**
 * 会话执行准入 Mapper。
 *
 * <p>这些 SQL 只用于定时任务固定会话的准入判断，不改变普通会话行为。</p>
 */
@Repository
public interface SessionExecutionAdmissionMapper {

    /** 锁定 ai_chat_session 行，作为短时准入锁。 */
    Long lockSession(@Param("sessionId") Long sessionId);

    /** 会话是否绑定未删除的定时任务（工作模式会话来源为 workbench，不能只看 source）。 */
    int countScheduledTasksBySession(@Param("sessionId") Long sessionId);

    /** 结算超过 stale 阈值的任务模式运行，避免僵尸记录永久阻塞会话。 */
    int abortStaleChatTasks(@Param("sessionId") Long sessionId,
                            @Param("threshold") Date threshold,
                            @Param("now") Date now);

    /** 结算超过工作台超时阈值的运行，避免僵尸 ai_agent_run 永久阻塞会话。 */
    int abortStaleAgentRuns(@Param("sessionId") Long sessionId,
                            @Param("threshold") Date threshold,
                            @Param("now") Date now);

    /** 同会话是否存在运行中的任务模式记录。 */
    int countRunningChatTasks(@Param("sessionId") Long sessionId);

    /** 同会话是否存在运行中的工作台运行（超过 stale 阈值的不计）。 */
    int countRunningAgentRuns(@Param("sessionId") Long sessionId,
                              @Param("threshold") Date threshold);

    /** 同会话是否存在运行中的定时运行（可排除当前运行自身）。 */
    int countRunningScheduledRuns(@Param("sessionId") Long sessionId,
                                  @Param("excludeRunId") Long excludeRunId);
}
