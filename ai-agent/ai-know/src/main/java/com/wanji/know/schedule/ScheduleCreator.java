package com.wanji.know.schedule;

/**
 * 定时任务创建入口（权限/模式/模型/知识库校验 + 固定会话与任务落库）。
 *
 * <p>从 {@code IScheduleService} 拆分，避免草案确认依赖 {@code IScheduleService}
 * 进而经 Runner 反向依赖回工作台流服务形成 Bean 循环引用。</p>
 */
public interface ScheduleCreator {

    /** 创建任务，返回任务 ID。 */
    Long create(Long userId, String username, ScheduleSpec spec);
}
