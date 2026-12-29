package com.wanji.know.schedule;

import cn.hutool.core.util.StrUtil;

/**
 * 定时任务周期类型。
 *
 * <p>与前端下拉值一一对应：once/hourly/daily/workdays/weekly/monthly。</p>
 */
public enum ScheduleFrequency {

    /** 单次 */
    ONCE("once"),
    /** 每小时 */
    HOURLY("hourly"),
    /** 每天 */
    DAILY("daily"),
    /** 工作日（周一至周五，不含节假日） */
    WORKDAYS("workdays"),
    /** 每周 */
    WEEKLY("weekly"),
    /** 每月 */
    MONTHLY("monthly");

    private final String code;

    ScheduleFrequency(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /**
     * 解析周期编码，未知值抛出中文异常。
     */
    public static ScheduleFrequency from(String code) {
        if (StrUtil.isBlank(code)) {
            throw new IllegalArgumentException("周期类型不能为空");
        }
        String normalized = code.trim();
        for (ScheduleFrequency frequency : values()) {
            if (frequency.code.equalsIgnoreCase(normalized)) {
                return frequency;
            }
        }
        throw new IllegalArgumentException("不支持的周期类型：" + code);
    }
}
