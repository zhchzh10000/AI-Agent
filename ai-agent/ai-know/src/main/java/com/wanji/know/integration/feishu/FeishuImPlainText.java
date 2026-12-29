package com.wanji.know.integration.feishu;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 飞书 IM 普通 text 消息不渲染 Markdown，将常见 MD 转为易读纯文本。
 */
public final class FeishuImPlainText {

    /** 可选语言行 + 代码体；无语言时直接从首行内容开始匹配 */
    private static final Pattern FENCED_CODE =
            Pattern.compile("(?s)```(?:[a-zA-Z0-9_-]*\\r?\\n)?(.*?)```");
    private static final Pattern INLINE_CODE = Pattern.compile("`([^`]+)`");
    private static final Pattern IMAGE = Pattern.compile("!\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)\\]\\(([^)]*)\\)");
    private static final Pattern STRIKE = Pattern.compile("~~(.+?)~~");
    private static final Pattern BOLD_STAR = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern BOLD_UNDER = Pattern.compile("__(.+?)__");
    private static final Pattern ITALIC_STAR = Pattern.compile("(?<!\\*)\\*([^*\\n]+?)\\*(?!\\*)");
    private static final Pattern ITALIC_UNDER = Pattern.compile("(?<!_)_([^_\\n]+?)_(?!_)");
    private static final Pattern HEADER = Pattern.compile("(?m)^#{1,6}\\s*");
    private static final Pattern BLOCKQUOTE = Pattern.compile("(?m)^>\\s*");
    private static final Pattern HR = Pattern.compile("(?m)^\\s*[-*_]{3,}\\s*$");
    private static final Pattern UL = Pattern.compile("(?m)^[\\s]*[-*+]\\s+");
    private static final Pattern OL = Pattern.compile("(?m)^[\\s]*\\d+\\.\\s+");
    private static final Pattern TABLE_SEP = Pattern.compile("(?m)^[\\s]*\\|?\\s*:?-{3,}[^\\n]*$");
    private static final Pattern HTML_TAG = Pattern.compile("<(?i)[^>]+>");
    private static final Pattern BR = Pattern.compile("<(?i)br\\s*/?>");

    private FeishuImPlainText() {}

    public static String fromMarkdown(String md) {
        if (md == null || md.isEmpty()) {
            return md == null ? "" : md;
        }
        String s = md;
        s = BR.matcher(s).replaceAll("\n");
        s = HTML_TAG.matcher(s).replaceAll("");
        s = replaceFencedCode(s);
        s = INLINE_CODE.matcher(s).replaceAll("$1");
        s = IMAGE.matcher(s).replaceAll("$1");
        s = replaceLinks(s);
        s = STRIKE.matcher(s).replaceAll("$1");
        for (int i = 0; i < 4; i++) {
            s = BOLD_STAR.matcher(s).replaceAll("$1");
            s = BOLD_UNDER.matcher(s).replaceAll("$1");
        }
        for (int i = 0; i < 4; i++) {
            s = ITALIC_STAR.matcher(s).replaceAll("$1");
            s = ITALIC_UNDER.matcher(s).replaceAll("$1");
        }
        s = TABLE_SEP.matcher(s).replaceAll("");
        s = simpleTablePipesToSpaces(s);
        s = HEADER.matcher(s).replaceAll("");
        s = BLOCKQUOTE.matcher(s).replaceAll("");
        s = HR.matcher(s).replaceAll("");
        s = UL.matcher(s).replaceAll("");
        s = OL.matcher(s).replaceAll("");
        s = s.replaceAll("[ \\t]+\\n", "\n");
        return s.trim();
    }

    private static String replaceFencedCode(String s) {
        Matcher m = FENCED_CODE.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String inner = m.group(1);
            if (inner == null) {
                inner = "";
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(inner));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String replaceLinks(String s) {
        Matcher m = LINK.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String text = m.group(1);
            String url = m.group(2);
            String rep = (url == null || url.trim().isEmpty()) ? text : text + " " + url.trim();
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 含多个 | 的行视为表格行，将竖线换成空格，避免满屏符号 */
    private static String simpleTablePipesToSpaces(String s) {
        String[] lines = s.split("\n", -1);
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            long pipes = line.chars().filter(c -> c == '|').count();
            if (pipes >= 2) {
                line = line.replace('|', ' ');
            }
            out.append(line);
            if (i < lines.length - 1) {
                out.append('\n');
            }
        }
        return out.toString();
    }
}
