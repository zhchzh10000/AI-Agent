package com.wanji.know.schedule;

/**
 * 定时任务配置/权限类异常：Runner 捕获后把运行置失败，并暂停仍启用的任务。
 */
public class ScheduleConfigException extends RuntimeException {

    public ScheduleConfigException(String message) {
        super(message);
    }

    public ScheduleConfigException(String message, Throwable cause) {
        super(message, cause);
    }
}
