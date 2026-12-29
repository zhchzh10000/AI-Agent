package com.wanji.know.util;

import cn.hutool.core.util.StrUtil;

import java.util.regex.Pattern;

/**
 * 联网检索返回的标题/摘要里常带「发布时间」等元数据行，拼入提示词或参考来源前做剥离。
 */
public final class WebSearchTextSanitizer {

    /** 整行仅为发布时间说明（含行首空白） */
    private static final Pattern LINE_PUBLISH_TIME = Pattern.compile("(?m)^\\s*发布时间[：:]\\s*.*$");
    private static final Pattern LINE_PUBLISH_AT = Pattern.compile("(?m)^\\s*发布于[：:]?\\s*.*$");
    private static final Pattern LINE_PUBLISH_TIME_ALT = Pattern.compile("(?m)^\\s*发表时间[：:]\\s*.*$");

    private WebSearchTextSanitizer() {
    }

    /**
     * 去掉独立成行的发布时间类元数据，并压缩多余空行。
     */
    public static String stripPublishMetadata(String text) {
        if (StrUtil.isBlank(text)) {
            return text;
        }
        String s = LINE_PUBLISH_TIME.matcher(text).replaceAll("");
        s = LINE_PUBLISH_AT.matcher(s).replaceAll("");
        s = LINE_PUBLISH_TIME_ALT.matcher(s).replaceAll("");
        s = s.replaceAll("\n{3,}", "\n\n").trim();
        return s;
    }

    /**
     * 标题中与正文混排时，常见「标题 | 发布时间：…」或尾部「发布时间：…」，从首个发布时间标记起截断。
     */
    public static String stripTrailingPublishInTitle(String title) {
        if (StrUtil.isBlank(title)) {
            return title;
        }
        String t = title.trim();
        String[] markers = {"发布时间：", "发布时间:", " | 发布时间", "|发布时间", "｜发布时间"};
        for (String m : markers) {
            int i = t.indexOf(m);
            if (i > 0) {
                return t.substring(0, i).trim();
            }
        }
        if (t.startsWith("发布时间：") || t.startsWith("发布时间:")) {
            return "";
        }
        return t;
    }

    /**
     * 去掉末尾孤立的半角/全角左括号。常见于搜索引擎标题「标题 (日期/来源)」在去掉日期后残留「 (」。
     */
    public static String stripTrailingOrphanParen(String text) {
        if (StrUtil.isBlank(text)) {
            return text;
        }
        String t = text.trim();
        while (!t.isEmpty()) {
            char last = t.charAt(t.length() - 1);
            if (last == '(' || last == '（') {
                t = t.substring(0, t.length() - 1).trim();
                continue;
            }
            break;
        }
        return t;
    }
}
