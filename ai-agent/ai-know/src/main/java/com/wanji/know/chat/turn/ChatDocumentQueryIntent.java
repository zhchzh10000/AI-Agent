package com.wanji.know.chat.turn;

import cn.hutool.core.util.StrUtil;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文档向问法识别（规则）：总结/章节扩窗、简单统计提示等，避免每问都做重检索。
 */
public final class ChatDocumentQueryIntent {

    private static final Pattern SUMMARY = Pattern.compile(
            "总结|概述|概要|摘要|归纳|梳理一下|讲讲整[篇份个]|全文|整篇|整份|整体介绍|主要内容");

    private static final Pattern CHAPTER_OVERVIEW = Pattern.compile(
            "(?:有|共|分为|包含)?\\s*\\d+\\s*个?\\s*章|各?章(?:节)?(?:分别|各自|都)|分别描述|每章|各章节|"
                    + "章节.{0,8}(?:讲|描述|介绍|内容|说了什么)|讲了什么");

    private static final Pattern CHAPTER_DETAIL = Pattern.compile(
            "详细(?:说明|介绍|讲讲|解释|描述)|具体(?:内容|说明|介绍|讲讲)|展开(?:说|讲)|深入(?:讲|分析)?");

    /** 常见 PPT 章节名（不含泛化的「解决方案」，避免误触发） */
    private static final Pattern CHAPTER_NAME = Pattern.compile(
            "背景现状|痛点分析|解决思路|未来展望|PART\\s*\\d+");

    private static final Pattern STATS = Pattern.compile(
            "出现多少|出现几次|频率|占比|统计|计数|有多少次|一共多少");

    private ChatDocumentQueryIntent() {
    }

    public static boolean isSummaryQuery(String message) {
        if (StrUtil.isBlank(message)) {
            return false;
        }
        return SUMMARY.matcher(message.trim()).find();
    }

    public static boolean isChapterOverviewQuery(String message) {
        if (StrUtil.isBlank(message)) {
            return false;
        }
        return CHAPTER_OVERVIEW.matcher(message.trim()).find();
    }

    public static boolean isChapterDetailQuery(String message) {
        if (StrUtil.isBlank(message)) {
            return false;
        }
        return CHAPTER_DETAIL.matcher(message.trim()).find();
    }

    /**
     * 是否需要对命中文档做扩窗（总结、章节概览、章节深挖、或问句含明确章节名）。
     */
    public static boolean needsDocumentExpand(String message) {
        if (StrUtil.isBlank(message)) {
            return false;
        }
        return isSummaryQuery(message)
                || isChapterOverviewQuery(message)
                || isChapterDetailQuery(message)
                || !extractChapterKeywords(message).isEmpty();
    }

    /**
     * 从问句提取章节/主题关键词，用于定向拉取对应页。
     */
    public static List<String> extractChapterKeywords(String message) {
        if (StrUtil.isBlank(message)) {
            return List.of();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        Matcher matcher = CHAPTER_NAME.matcher(message.trim());
        while (matcher.find()) {
            out.add(matcher.group().replaceAll("\\s+", ""));
        }
        return new ArrayList<>(out);
    }

    public static boolean isStatsQuery(String message) {
        if (StrUtil.isBlank(message)) {
            return false;
        }
        return STATS.matcher(message.trim()).find();
    }
}
