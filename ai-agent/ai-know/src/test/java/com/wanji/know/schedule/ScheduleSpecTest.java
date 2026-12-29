package com.wanji.know.schedule;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ScheduleSpec 下次执行时间与校验单测。
 */
class ScheduleSpecTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private ScheduleSpec spec(String frequency, String time) {
        ScheduleSpec spec = new ScheduleSpec();
        spec.setTitle("测试任务");
        spec.setPrompt("测试指令");
        spec.setAgentId(1L);
        spec.setFrequency(frequency);
        spec.setTime(time);
        return spec;
    }

    @Test
    @DisplayName("单次：未来时间返回候选")
    void onceFuture() {
        ScheduleSpec spec = spec("once", "17:30");
        spec.setDate("2030-01-04");
        assertEquals(LocalDateTime.of(2030, 1, 4, 17, 30),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 1, 9, 0), ZONE));
    }

    @Test
    @DisplayName("单次：时间已过返回 null")
    void oncePast() {
        ScheduleSpec spec = spec("once", "17:30");
        spec.setDate("2030-01-04");
        assertNull(spec.nextRunAfter(LocalDateTime.of(2030, 1, 5, 9, 0), ZONE));
    }

    @Test
    @DisplayName("每小时：当前分钟已过取下一小时")
    void hourlyPassedMinute() {
        ScheduleSpec spec = spec("hourly", "14:15");
        assertEquals(LocalDateTime.of(2030, 1, 1, 15, 15),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 1, 14, 15, 30), ZONE));
    }

    @Test
    @DisplayName("每小时：当前分钟未到取本小时")
    void hourlyBeforeMinute() {
        ScheduleSpec spec = spec("hourly", "14:15");
        assertEquals(LocalDateTime.of(2030, 1, 1, 14, 15),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 1, 14, 10), ZONE));
    }

    @Test
    @DisplayName("每天：当天时刻已过取次日")
    void dailyPassed() {
        ScheduleSpec spec = spec("daily", "09:00");
        assertEquals(LocalDateTime.of(2030, 1, 2, 9, 0),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 1, 9, 0, 1), ZONE));
    }

    @Test
    @DisplayName("工作日：周五过点取下周一")
    void workdaysFridayAfter() {
        ScheduleSpec spec = spec("workdays", "09:00");
        assertEquals(LocalDateTime.of(2030, 1, 7, 9, 0),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 4, 18, 0), ZONE));
    }

    @Test
    @DisplayName("每周：周二 10 点，[1,3,5] 取周三 9 点")
    void weeklyNextMatchingDay() {
        ScheduleSpec spec = spec("weekly", "09:00");
        spec.setWeekdays(List.of(1, 3, 5));
        assertEquals(LocalDateTime.of(2030, 1, 9, 9, 0),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 8, 10, 0), ZONE));
    }

    @Test
    @DisplayName("每周：当天未到取当天")
    void weeklySameDayBeforeTime() {
        ScheduleSpec spec = spec("weekly", "09:00");
        spec.setWeekdays(List.of(2));
        assertEquals(LocalDateTime.of(2030, 1, 8, 9, 0),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 8, 8, 0), ZONE));
    }

    @Test
    @DisplayName("每月：1 月 31 日过点跳到 3 月 31 日")
    void monthlySkipMissingDay() {
        ScheduleSpec spec = spec("monthly", "09:00");
        spec.setMonthDay(31);
        assertEquals(LocalDateTime.of(2030, 3, 31, 9, 0),
                spec.nextRunAfter(LocalDateTime.of(2030, 1, 31, 18, 0), ZONE));
    }

    @Test
    @DisplayName("每月：当天未到取当天")
    void monthlySameDayBeforeTime() {
        ScheduleSpec spec = spec("monthly", "09:00");
        spec.setMonthDay(15);
        assertEquals(LocalDateTime.of(2030, 3, 15, 9, 0),
                spec.nextRunAfter(LocalDateTime.of(2030, 3, 15, 8, 0), ZONE));
    }

    @Test
    @DisplayName("归一化：清理与周期无关的字段")
    void normalizeClearsIrrelevantFields() {
        ScheduleSpec spec = spec("daily", "09:00");
        spec.setDate("2030-01-01");
        spec.setWeekdays(List.of(5, 1, 1));
        spec.setMonthDay(15);
        spec.normalize();
        assertEquals("", spec.getDate());
        assertTrue(spec.getWeekdays().isEmpty());
        assertNull(spec.getMonthDay());
    }

    @Test
    @DisplayName("归一化：每周去重排序、每月默认 1 日")
    void normalizeWeeklyAndMonthly() {
        ScheduleSpec weekly = spec("weekly", "09:00");
        weekly.setWeekdays(List.of(5, 1, 1));
        weekly.normalize();
        assertEquals(List.of(1, 5), weekly.getWeekdays());
        assertEquals("", weekly.getDate());
        assertNull(weekly.getMonthDay());

        ScheduleSpec monthly = spec("monthly", "09:00");
        monthly.normalize();
        assertEquals(1, monthly.getMonthDay());
        assertTrue(monthly.getWeekdays().isEmpty());
    }

    @Test
    @DisplayName("校验：单次时间已过拒绝")
    void validateOncePast() {
        ScheduleSpec spec = spec("once", "09:00");
        spec.setDate("2030-01-01");
        spec.normalize();
        assertThrows(IllegalArgumentException.class,
                () -> spec.validate(LocalDateTime.of(2030, 1, 2, 9, 0), ZONE));
    }

    @Test
    @DisplayName("校验：每周为空拒绝")
    void validateWeeklyEmpty() {
        ScheduleSpec spec = spec("weekly", "09:00");
        spec.normalize();
        assertThrows(IllegalArgumentException.class,
                () -> spec.validate(LocalDateTime.of(2030, 1, 1, 9, 0), ZONE));
    }

    @Test
    @DisplayName("校验：非法周期/时间/每月日期拒绝")
    void validateInvalidValues() {
        ScheduleSpec badFrequency = spec("yearly", "09:00");
        assertThrows(IllegalArgumentException.class, badFrequency::frequencyEnum);

        ScheduleSpec badTime = spec("daily", "9:00");
        assertThrows(IllegalArgumentException.class,
                () -> badTime.nextRunAfter(LocalDateTime.of(2030, 1, 1, 9, 0), ZONE));

        ScheduleSpec badMonthDay = spec("monthly", "09:00");
        badMonthDay.setMonthDay(32);
        badMonthDay.normalize();
        assertThrows(IllegalArgumentException.class,
                () -> badMonthDay.validate(LocalDateTime.of(2030, 1, 1, 9, 0), ZONE));
    }

    @Test
    @DisplayName("归一化：mode 默认 chat")
    void normalizeModeDefaultsToChat() {
        ScheduleSpec spec = spec("daily", "09:00");
        spec.normalize();
        assertEquals(ScheduleMode.CHAT, spec.getMode());
    }

    @Test
    @DisplayName("校验：非法 mode 拒绝")
    void validateInvalidMode() {
        ScheduleSpec spec = spec("daily", "09:00");
        spec.setMode("worker");
        spec.normalize();
        assertThrows(IllegalArgumentException.class,
                () -> spec.validate(LocalDateTime.of(2030, 1, 1, 9, 0), ZONE));
    }

    @Test
    @DisplayName("校验：合法配置通过")
    void validateOk() {
        ScheduleSpec spec = spec("weekly", "09:00");
        spec.setWeekdays(List.of(1, 3, 5));
        spec.normalize();
        spec.validate(LocalDateTime.of(2030, 1, 1, 9, 0), ZONE);
    }

    @Test
    @DisplayName("JSON 序列化/反序列化")
    void jsonRoundTrip() {
        ScheduleSpec spec = spec("weekly", "09:00");
        spec.setWeekdays(List.of(1, 3));
        spec.setModelId(7L);
        spec.setMode(ScheduleMode.WORK);
        String json = spec.toJson();
        ScheduleSpec parsed = ScheduleSpec.fromJson(json);
        assertEquals("测试任务", parsed.getTitle());
        assertEquals("weekly", parsed.getFrequency());
        assertEquals(ScheduleMode.WORK, parsed.getMode());
        assertEquals(List.of(1, 3), parsed.getWeekdays());
        assertEquals(7L, parsed.getModelId());
    }
}
