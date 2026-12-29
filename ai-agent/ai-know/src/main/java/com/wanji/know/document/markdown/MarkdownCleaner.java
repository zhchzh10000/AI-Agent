package com.wanji.know.document.markdown;

import cn.hutool.core.util.StrUtil;

/**
 * Markdown 文本收尾清洁器。
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl.cleanText / cleanMarkdown 移植。
 * 仅压缩多余空行、去首尾空白，<b>不</b>像旧 {@code AbstractPdfHandleBase.clean()} 那样
 * 用 {@code replaceAll("\\s+","")} 抹平所有空白——后者会丢失段落、表格、代码块结构。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
public final class MarkdownCleaner {

    private MarkdownCleaner() {
    }

    /**
     * 压缩 4 个及以上的连续换行为 3 个，并去首尾空白。
     */
    public static String clean(String text) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        return text.replaceAll("\\n{4,}", "\n\n\n").trim();
    }
}
