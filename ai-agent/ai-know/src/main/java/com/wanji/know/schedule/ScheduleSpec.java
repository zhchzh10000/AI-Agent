package com.wanji.know.schedule;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 定时任务配置（ScheduleSpec）。
 *
 * <p>保存于 {@code ai_scheduled_task.spec_json}，同一份结构也作为创建/编辑请求体。
 * 不包含知识库：执行时按智能体当前绑定解析。</p>
 *
 * <p>使用约定：服务层先调用 {@link #normalize()} 归一化，再调用
 * {@link #validate(LocalDateTime, ZoneId)} 校验，最后用 {@link #nextRunAfter(LocalDateTime, ZoneId)}
 * 计算下次执行时间。</p>
 */
@Data
@NoArgsConstructor
public class ScheduleSpec {

    /** 任务标题，1~64 字符 */
    private String title;

    /** 任务指令，1~8000 字符 */
    private String prompt;

    /** 智能体 ID，创建后不可修改 */
    private Long agentId;

    /** 对话模型 ID，可空；空表示使用系统默认模型 */
    private Long modelId;

    /** 周期：once/hourly/daily/workdays/weekly/monthly */
    private String frequency;

    /** 执行模式：chat/work，默认 chat */
    private String mode;

    /** 执行时间 HH:mm */
    private String time;

    /** 单次日期 yyyy-MM-dd，仅 once 使用 */
    private String date;

    /** 每周执行日，周一=1、周日=7，仅 weekly 使用 */
    private List<Integer> weekdays;

    /** 每月执行日 1~31，仅 monthly 使用 */
    private Integer monthDay;

    /**
     * 归一化：去空白、补默认值、清理与当前周期无关的字段。
     *
     * <p>不在这里做“是否合法”的判断，非法值由 {@link #validate(LocalDateTime, ZoneId)} 拒绝。</p>
     */
    public void normalize() {
        title = StrUtil.trim(title);
        prompt = StrUtil.trim(prompt);
        frequency = StrUtil.blankToDefault(frequency, ScheduleFrequency.DAILY.getCode()).trim().toLowerCase();
        mode = StrUtil.blankToDefault(mode, ScheduleMode.CHAT).trim().toLowerCase();
        time = StrUtil.blankToDefault(time, "09:00").trim();
        date = StrUtil.trimToEmpty(date);

        if (weekdays != null) {
            weekdays = weekdays.stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .sorted()
                    .collect(Collectors.toList());
        }
        if (monthDay == null) {
            monthDay = 1;
        }

        ScheduleFrequency f = frequencyEnum();
        if (f != ScheduleFrequency.ONCE) {
            date = "";
        }
        if (f != ScheduleFrequency.WEEKLY) {
            weekdays = List.of();
        }
        if (f != ScheduleFrequency.MONTHLY) {
            monthDay = null;
        }
    }

    /**
     * 校验配置。调用前应先执行 {@link #normalize()}。
     *
     * @param now  当前时间（调度时区）
     * @param zone 调度时区
     */
    public void validate(LocalDateTime now, ZoneId zone) {
        Objects.requireNonNull(now, "当前时间不能为空");
        Objects.requireNonNull(zone, "调度时区不能为空");

        if (StrUtil.isBlank(title) || title.length() > 64) {
            throw new IllegalArgumentException("标题长度需为 1~64 个字符");
        }
        if (StrUtil.isBlank(prompt) || prompt.length() > 8000) {
            throw new IllegalArgumentException("任务内容长度需为 1~8000 个字符");
        }
        if (agentId == null || agentId <= 0) {
            throw new IllegalArgumentException("请选择智能体");
        }
        if (modelId != null && modelId <= 0) {
            throw new IllegalArgumentException("模型 ID 不合法");
        }
        if (!ScheduleMode.isValid(mode)) {
            throw new IllegalArgumentException("不支持的执行模式：" + mode);
        }

        ScheduleFrequency f = frequencyEnum();
        LocalTime localTime = parseTime();

        switch (f) {
            case ONCE: {
                LocalDate localDate = parseDate();
                LocalDateTime candidate = localDate.atTime(localTime);
                if (!candidate.isAfter(now)) {
                    throw new IllegalArgumentException("单次执行时间必须晚于当前时间");
                }
                break;
            }
            case WEEKLY: {
                if (weekdays == null || weekdays.isEmpty()) {
                    throw new IllegalArgumentException("每周执行至少选择一个星期");
                }
                for (Integer day : weekdays) {
                    if (day == null || day < 1 || day > 7) {
                        throw new IllegalArgumentException("星期取值需在 1~7 之间");
                    }
                }
                break;
            }
            case MONTHLY: {
                if (monthDay == null || monthDay < 1 || monthDay > 31) {
                    throw new IllegalArgumentException("每月执行日需在 1~31 之间");
                }
                break;
            }
            default:
                break;
        }
    }

    /**
     * 计算严格晚于 {@code now} 的下一个执行时刻。
     *
     * @return 单次任务时间已过时返回 null；其余周期正常返回
     */
    public LocalDateTime nextRunAfter(LocalDateTime now, ZoneId zone) {
        Objects.requireNonNull(now, "当前时间不能为空");
        Objects.requireNonNull(zone, "调度时区不能为空");

        ScheduleFrequency f = frequencyEnum();
        LocalTime localTime = parseTime();

        switch (f) {
            case ONCE: {
                LocalDate localDate = parseDate();
                LocalDateTime candidate = localDate.atTime(localTime);
                return candidate.isAfter(now) ? candidate : null;
            }
            case HOURLY: {
                LocalDateTime candidate = now.withMinute(localTime.getMinute())
                        .withSecond(0)
                        .withNano(0);
                return candidate.isAfter(now) ? candidate : candidate.plusHours(1);
            }
            case DAILY: {
                LocalDateTime candidate = now.toLocalDate().atTime(localTime);
                return candidate.isAfter(now) ? candidate : candidate.plusDays(1);
            }
            case WORKDAYS: {
                for (int i = 0; i <= 7; i++) {
                    LocalDate day = now.toLocalDate().plusDays(i);
                    if (day.getDayOfWeek().getValue() > 5) {
                        continue;
                    }
                    LocalDateTime candidate = day.atTime(localTime);
                    if (candidate.isAfter(now)) {
                        return candidate;
                    }
                }
                return null;
            }
            case WEEKLY: {
                if (weekdays == null || weekdays.isEmpty()) {
                    throw new IllegalArgumentException("每周执行至少选择一个星期");
                }
                Set<Integer> days = new HashSet<>(weekdays);
                for (int i = 0; i <= 7; i++) {
                    LocalDate day = now.toLocalDate().plusDays(i);
                    if (!days.contains(day.getDayOfWeek().getValue())) {
                        continue;
                    }
                    LocalDateTime candidate = day.atTime(localTime);
                    if (candidate.isAfter(now)) {
                        return candidate;
                    }
                }
                return null;
            }
            case MONTHLY: {
                int dayOfMonth = monthDay == null ? 1 : monthDay;
                if (dayOfMonth < 1 || dayOfMonth > 31) {
                    throw new IllegalArgumentException("每月执行日需在 1~31 之间");
                }
                YearMonth start = YearMonth.from(now);
                // 最多向后看 24 个月；2 月没有 31 日时自然跳过该月
                for (int i = 0; i < 24; i++) {
                    YearMonth yearMonth = start.plusMonths(i);
                    if (dayOfMonth > yearMonth.lengthOfMonth()) {
                        continue;
                    }
                    LocalDateTime candidate = yearMonth.atDay(dayOfMonth).atTime(localTime);
                    if (candidate.isAfter(now)) {
                        return candidate;
                    }
                }
                return null;
            }
            default:
                return null;
        }
    }

    /** 周期枚举。 */
    public ScheduleFrequency frequencyEnum() {
        return ScheduleFrequency.from(frequency);
    }

    /** 序列化为 JSON。 */
    public String toJson() {
        return JSONUtil.toJsonStr(this);
    }

    /** 从 JSON 反序列化。 */
    public static ScheduleSpec fromJson(String json) {
        if (StrUtil.isBlank(json)) {
            throw new IllegalArgumentException("任务配置为空");
        }
        ScheduleSpec spec = JSONUtil.toBean(json, ScheduleSpec.class);
        if (spec == null) {
            throw new IllegalArgumentException("任务配置解析失败");
        }
        return spec;
    }

    private LocalTime parseTime() {
        if (time == null || !time.matches("\\d{2}:\\d{2}")) {
            throw new IllegalArgumentException("时间格式必须为 HH:mm");
        }
        try {
            return LocalTime.parse(time);
        } catch (Exception e) {
            throw new IllegalArgumentException("时间格式必须为 HH:mm");
        }
    }

    private LocalDate parseDate() {
        if (StrUtil.isBlank(date)) {
            throw new IllegalArgumentException("单次任务必须选择执行日期");
        }
        try {
            return LocalDate.parse(date.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("日期格式必须为 yyyy-MM-dd");
        }
    }
}
