package com.wanji.know.service;

import com.wanji.know.dto.response.ScheduleOptionsResponse;
import com.wanji.know.dto.response.ScheduleRunItemResponse;
import com.wanji.know.dto.response.ScheduleTaskItemResponse;
import com.wanji.know.schedule.ScheduleSpec;

import java.util.List;

/**
 * 聊天定时任务应用服务。
 */
public interface IScheduleService {

    /** 表单选项：可见智能体 + 已启用模型 */
    ScheduleOptionsResponse options();

    /** 当前用户任务列表 */
    List<ScheduleTaskItemResponse> list(Long userId);

    /** 创建任务，返回任务 ID */
    Long create(Long userId, String username, ScheduleSpec spec);

    /** 编辑任务 */
    void update(Long taskId, Long userId, ScheduleSpec spec);

    /** 软删除任务 */
    void delete(Long taskId, Long userId);

    /** 暂停任务 */
    void pause(Long taskId, Long userId);

    /** 恢复任务 */
    void resume(Long taskId, Long userId);

    /** 立即执行，返回运行 ID */
    Long execute(Long taskId, Long userId);

    /** 执行历史 */
    List<ScheduleRunItemResponse> history(Long taskId, Long userId, Long before);

    /** 运行中进度 */
    String progress(Long taskId, Long userId);

    /** 标记已读 */
    void markRead(Long taskId, Long userId, Long through);
}
