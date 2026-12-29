package com.wanji.know.integration.feishu;

import java.util.regex.Pattern;

/**
 * 发往飞书前去掉正文末尾「参考来源 / 引用来源」列表（与 Web 端 markdownPreview.removeRefListFromMarkdown 对齐）。
 */
public final class FeishuReplyReferenceStripper {

    /**
     * 参考来源标题：允许模型在标题与冒号之间插入说明，例如「参考来源(基于您提供的知识库):」
     * （旧正则要求 参考来源 后直接接冒号，无法匹配此类块，导致飞书上仍显示模型纯文本列表、与服务端脚注重复）
     */
    private static final String REF_HEAD_CORE = "(?:参考来源|引用来源|参考文献|参考资料)";
    /** 可选：半角/全角括号说明 */
    private static final String REF_HEAD = REF_HEAD_CORE
            + "(?:\\s*(?:\\([^)]*\\)|（[^）]*）))?";

    /** 半角/全角冒号（模型亦常见 U+FF1A） */
    private static final String COLON = "[：:\\uFF1A]";

    /** 有序/无序列表行（模型常用 1. / 1、 / 1) / - ） */
    private static final String REF_LIST_LINES = "(?:(?:[ \\t]*[-*+]\\s*[^\\n]+|[ \\t]*\\d+(?:[\\.．、]|\\)|\\）)\\s*[^\\n]+)\\n?)+";

    /** 标题行结束后到列表前：至少一个换行，并允许中间若干空行 */
    private static final String GAP_BEFORE_LIST = "\\n(?:[ \\t]*\\n)*";

    /** 单独一行的 --- 后接参考来源标题行 + 多行序号列表 */
    private static final Pattern BLOCK_AFTER_HR = Pattern.compile(
            "(?:^|\\n)---\\s*\\n\\s*\\*{0,2}\\s*" + REF_HEAD + "\\s*" + COLON + "?\\s*\\*{0,2}\\s*"
                    + GAP_BEFORE_LIST + "(" + REF_LIST_LINES + ")");

    /** 标题行 + 换行 + 序号列表（可选行首 --- 与 **） */
    private static final Pattern BLOCK_MULTILINE = Pattern.compile(
            "(?:^|\\n)(?:---\\s*)?\\*{0,2}\\s*" + REF_HEAD + "\\s*" + COLON + "\\s*\\*{0,2}\\s*"
                    + GAP_BEFORE_LIST + "(" + REF_LIST_LINES + ")");

    /** 少数模型：首条编号与标题同一行，如「参考来源(...): 1. xxx」换行后再 2. … */
    private static final Pattern BLOCK_INLINE_FIRST = Pattern.compile(
            "(?:^|\\n)(?:---\\s*)?\\*{0,2}\\s*" + REF_HEAD + "\\s*" + COLON + "\\s*\\*{0,2}\\s*"
                    + "(\\d+(?:[\\.．、]|\\)|\\）)\\s*[^\\n]+(?:\\n[ \\t]*\\d+(?:[\\.．、]|\\)|\\）)\\s*[^\\n]+)*)");

    /** 标题行末尾直接接列表（无换行）：「参考来源(...): 1. xxx」 */
    private static final Pattern BLOCK_SAME_LINE_LIST = Pattern.compile(
            "(?:^|\\n)(?:---\\s*)?\\*{0,2}\\s*" + REF_HEAD + "\\s*" + COLON + "\\s*\\*{0,2}\\s+" + "(" + REF_LIST_LINES + ")");

    private FeishuReplyReferenceStripper() {}

    public static String strip(String md) {
        if (md == null || md.isEmpty()) {
            return md == null ? "" : md;
        }
        String s = md;
        s = BLOCK_AFTER_HR.matcher(s).replaceAll("\n");
        s = BLOCK_MULTILINE.matcher(s).replaceAll("\n");
        s = BLOCK_INLINE_FIRST.matcher(s).replaceAll("\n");
        s = BLOCK_SAME_LINE_LIST.matcher(s).replaceAll("\n");
        return s;
    }
}
