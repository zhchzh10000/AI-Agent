package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiScheduledTaskRun;
import com.wanji.know.dto.response.ScheduleTaskRunBrief;
import com.wanji.know.dto.response.ScheduleTaskUnreadCount;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

/**
 * 聊天定时任务运行记录 Mapper。
 */
@Repository
public interface AiScheduledTaskRunMapper extends BaseMapper<AiScheduledTaskRun> {

    /** 同一任务是否存在运行中记录。 */
    int countRunning(@Param("taskId") Long taskId);

    /** 绑定任务模式执行记录，仅允许首次绑定。 */
    int bindChatTaskId(@Param("runId") Long runId, @Param("chatTaskId") Long chatTaskId);

    /** 绑定工作台运行 ID，仅允许首次绑定。 */
    int bindWorkbenchRunId(@Param("runId") Long runId, @Param("workbenchRunId") String workbenchRunId);

    /** 更新运行中进度。 */
    int updateProgress(@Param("runId") Long runId, @Param("progress") String progress);

    /** 查询任务当前运行中的进度。 */
    String selectRunningProgress(@Param("taskId") Long taskId);

    /**
     * 结算超时运行：run 置 failed，并按 chat_task_id 把仍 running 的任务模式置 aborted。
     */
    int recoverStale(@Param("now") Date now,
                     @Param("threshold") Date threshold,
                     @Param("timeoutText") String timeoutText,
                     @Param("mode") String mode);

    /** 完成运行：仅更新仍为 running 的行。 */
    int finish(@Param("runId") Long runId,
               @Param("state") String state,
               @Param("now") Date now,
               @Param("messageId") Long messageId,
               @Param("errorText") String errorText);

    /** 将任务下 id<=through 的运行标记为已读。 */
    int markRead(@Param("taskId") Long taskId, @Param("through") Long through);

    /** 批量查询每个任务的最新一条运行（列表页用）。 */
    List<ScheduleTaskRunBrief> selectLatestRunsByTaskIds(@Param("taskIds") List<Long> taskIds);

    /** 批量查询每个任务的未读运行数（列表页用）。 */
    List<ScheduleTaskUnreadCount> selectUnreadCounts(@Param("taskIds") List<Long> taskIds);
}
