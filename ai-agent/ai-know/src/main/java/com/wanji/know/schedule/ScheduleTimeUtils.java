package com.wanji.know.schedule;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * 定时任务时间转换工具。
 *
 * <p>数据库 DATETIME 与业务计算统一按调度时区（默认 Asia/Shanghai）解释，
 * 避免服务器默认时区不同导致 next_run 偏移。</p>
 */
public final class ScheduleTimeUtils {

    /** 默认调度时区 */
    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private static final DateTimeFormatter MINUTE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter SECOND_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ScheduleTimeUtils() {
    }

    /** LocalDateTime → Date，按指定时区解释。 */
    public static Date toDate(LocalDateTime time, ZoneId zone) {
        if (time == null) {
            return null;
        }
        ZoneId effectiveZone = zone == null ? DEFAULT_ZONE : zone;
        return Date.from(time.atZone(effectiveZone).toInstant());
    }

    /** Date → LocalDateTime，按指定时区解释。 */
    public static LocalDateTime toLocalDateTime(Date date, ZoneId zone) {
        if (date == null) {
            return null;
        }
        ZoneId effectiveZone = zone == null ? DEFAULT_ZONE : zone;
        return date.toInstant().atZone(effectiveZone).toLocalDateTime();
    }

    /** 格式化为 yyyy-MM-dd HH:mm。 */
    public static String formatMinute(LocalDateTime time) {
        return time == null ? null : time.format(MINUTE_FORMATTER);
    }

    /** 格式化为 yyyy-MM-dd HH:mm:ss。 */
    public static String formatSecond(LocalDateTime time) {
        return time == null ? null : time.format(SECOND_FORMATTER);
    }
}
