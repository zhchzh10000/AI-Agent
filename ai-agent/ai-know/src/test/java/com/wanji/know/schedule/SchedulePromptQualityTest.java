package com.wanji.know.schedule;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 定时任务内容质量软提示单测。
 */
class SchedulePromptQualityTest {

    @Test
    @DisplayName("正常任务内容不产生警告")
    void normalPromptHasNoWarning() {
        assertNull(SchedulePromptQuality.warning("汇总昨天销售数据，按地区拆分并生成报告"));
        assertNull(SchedulePromptQuality.warning("   "));
        assertNull(SchedulePromptQuality.warning(null));
    }

    @Test
    @DisplayName("超过建议长度的任务内容提示精简")
    void longPromptWarns() {
        String prompt = "汇".repeat(SchedulePromptQuality.LONG_PROMPT_WARN_CHARS + 1);

        String warning = SchedulePromptQuality.warning(prompt);

        assertNotNull(warning);
        assertTrue(warning.contains("任务内容较长"));
        assertTrue(warning.contains("挤占执行上下文"));
    }

    @Test
    @DisplayName("显式提及 SKILL.md 或带技能 frontmatter 时提示疑似复制技能说明")
    void skillDocLikePromptWarns() {
        String mention = "请按 SKILL.md 中的步骤生成日报";
        String frontmatter = "---\nname: daily-report\ndescription: 生成日报\n---\n汇总昨天销售数据";

        assertTrue(SchedulePromptQuality.warning(mention).contains("疑似包含技能说明原文"));
        assertTrue(SchedulePromptQuality.warning(frontmatter).contains("疑似包含技能说明原文"));
    }

    @Test
    @DisplayName("疑似技能说明且较长时合并提示")
    void skillDocLikeAndLongPromptWarnsBoth() {
        String prompt = "---\nname: daily-report\ndescription: 生成日报\n---\n" + "步".repeat(4100);

        String warning = SchedulePromptQuality.warning(prompt);

        assertNotNull(warning);
        assertTrue(warning.contains("疑似包含技能说明原文且较长"));
    }
}
