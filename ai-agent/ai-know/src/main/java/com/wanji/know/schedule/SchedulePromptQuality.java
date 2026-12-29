package com.wanji.know.schedule;

import cn.hutool.core.util.StrUtil;

import java.util.regex.Pattern;

/**
 * 定时任务内容质量提示。
 *
 * <p>只给出非阻断警告，不改变 prompt 1~8000 字符的既有校验口径；
 * 用于在草案卡片上提醒用户任务内容过长或疑似包含技能说明原文。</p>
 */
public final class SchedulePromptQuality {

    /** 建议长度阈值：超过后在执行时容易挤占上下文预算 */
    static final int LONG_PROMPT_WARN_CHARS = 4000;

    /** SKILL.md YAML frontmatter 常见字段 */
    private static final Pattern FRONTMATTER_NAME = Pattern.compile("(?m)^name\\s*:");
    private static final Pattern FRONTMATTER_DESC = Pattern.compile("(?m)^description\\s*:");

    private SchedulePromptQuality() {
    }

    /**
     * 生成任务内容质量警告；内容正常时返回 null。
     */
    public static String warning(String prompt) {
        if (StrUtil.isBlank(prompt)) {
            return null;
        }
        String trimmed = prompt.trim();
        boolean skillLike = looksLikeSkillDoc(trimmed);
        boolean tooLong = trimmed.length() > LONG_PROMPT_WARN_CHARS;
        if (skillLike && tooLong) {
            return "任务内容疑似包含技能说明原文且较长（" + trimmed.length()
                    + " 字符）；技能会在执行时自动挂载，建议只保留任务目标、时间范围、输入与输出要求。";
        }
        if (skillLike) {
            return "任务内容疑似包含技能说明原文；技能会在执行时自动挂载，建议只保留任务目标与要求。";
        }
        if (tooLong) {
            return "任务内容较长（" + trimmed.length()
                    + " 字符，上限 8000），可能挤占执行上下文；建议精简为任务目标、时间范围、输入与输出要求。";
        }
        return null;
    }

    /**
     * 粗略识别 SKILL.md 原文：显式提及 SKILL.md，或以 --- 开头且头部包含 name/description frontmatter。
     */
    static boolean looksLikeSkillDoc(String prompt) {
        if (prompt.contains("SKILL.md") || prompt.contains("skill.md")) {
            return true;
        }
        int headEnd = Math.min(prompt.length(), 400);
        String head = prompt.substring(0, headEnd);
        return prompt.startsWith("---")
                && FRONTMATTER_NAME.matcher(head).find()
                && FRONTMATTER_DESC.matcher(head).find();
    }
}
