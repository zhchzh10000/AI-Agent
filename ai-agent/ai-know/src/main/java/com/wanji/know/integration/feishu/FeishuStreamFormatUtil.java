package com.wanji.know.integration.feishu;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.dto.response.WebSearchResult;
import org.apache.commons.lang3.StringUtils;

/**
 * 将模型流式 Markdown 规整为飞书可稳定渲染的内容：CardKit 尽量保留原始语法，IM 文本做保守降级。
 */
public final class FeishuStreamFormatUtil {

    public static final String MODE_CARD_KIT = "cardkit";
    public static final String MODE_IM_MESSAGE = "im_message";

    private FeishuStreamFormatUtil() {}

    /**
     * 无检索文档 ID 时：去掉模型输出的文末参考来源块。
     */
    public static String formatForCardMarkdown(String streamText) {
        return formatForCardMarkdown(streamText, null, null, null, false, null);
    }

    /**
     * 有检索文档 ID 与编辑器前缀时：去掉模型参考块后，按检索顺序追加服务端生成的可点击「参考来源」链接。
     */
    public static String formatForCardMarkdown(String streamText, java.util.List<Long> kbRefDocumentIds,
            String editorBaseUrl) {
        return formatForCardMarkdown(streamText, kbRefDocumentIds, editorBaseUrl, null, true, null);
    }

    /**
     * @param appendRefFooterWhenMissing 为 false 时用于流式中间帧：仅剥离参考来源半成品，不在文末追加链接（避免流式过程中反复刷文末）。
     *        为 true 时在正文末尾追加服务端生成的「--- / 参考来源」：知识库编辑器链与联网 {@code webSearchRefs}（不使用模型原文）。
     */
    public static String formatForCardMarkdown(String streamText, java.util.List<Long> kbRefDocumentIds,
            String editorBaseUrl, java.util.List<String> kbRefTitles, boolean appendRefFooterWhenMissing) {
        return formatForCardMarkdown(streamText, kbRefDocumentIds, editorBaseUrl, kbRefTitles, appendRefFooterWhenMissing,
                null);
    }

    public static String formatForCardMarkdown(String streamText, java.util.List<Long> kbRefDocumentIds,
            String editorBaseUrl, java.util.List<String> kbRefTitles, boolean appendRefFooterWhenMissing,
            java.util.List<WebSearchResult> webSearchRefs) {
        if (StringUtils.isBlank(streamText)) {
            return "";
        }
        return prepareFeishuMarkdown(streamText, kbRefDocumentIds, editorBaseUrl, kbRefTitles, appendRefFooterWhenMissing,
                webSearchRefs).trim();
    }

    /**
     * 与 {@link #formatForCardMarkdown(String, java.util.List, String)} 相同，但可传入文档标题以便在文末追加可点击参考来源。
     */
    public static String formatForCardMarkdown(String streamText, java.util.List<Long> kbRefDocumentIds,
            String editorBaseUrl, java.util.List<String> kbRefTitles) {
        return formatForCardMarkdown(streamText, kbRefDocumentIds, editorBaseUrl, kbRefTitles, true, null);
    }

    /**
     * 飞书 outgoing 通用：去掉模型参考块；若有检索文档 ID 与编辑器地址，则按服务端顺序追加可点击参考链接。
     */
    public static String prepareFeishuMarkdown(String raw, java.util.List<Long> kbRefDocumentIds, String editorBaseUrl) {
        return prepareFeishuMarkdown(raw, kbRefDocumentIds, editorBaseUrl, null, true, null);
    }

    public static String prepareFeishuMarkdown(String raw, java.util.List<Long> kbRefDocumentIds, String editorBaseUrl,
            java.util.List<String> kbRefTitles, boolean appendRefFooterWhenMissing) {
        return prepareFeishuMarkdown(raw, kbRefDocumentIds, editorBaseUrl, kbRefTitles, appendRefFooterWhenMissing, null);
    }

    public static String prepareFeishuMarkdown(String raw, java.util.List<Long> kbRefDocumentIds, String editorBaseUrl,
            java.util.List<String> kbRefTitles, boolean appendRefFooterWhenMissing,
            java.util.List<WebSearchResult> webSearchRefs) {
        if (StringUtils.isBlank(raw)) {
            return "";
        }
        if (appendRefFooterWhenMissing) {
            boolean hasKb = CollUtil.isNotEmpty(kbRefDocumentIds);
            boolean hasWeb = FeishuReferenceLinkFormatter.hasValidWebRefs(webSearchRefs);
            if (hasKb || hasWeb) {
                String appended = FeishuReferenceLinkFormatter.replaceOrAppendLinkedReferences(raw, kbRefDocumentIds,
                        kbRefTitles, editorBaseUrl, webSearchRefs);
                if (appended != null) {
                    return appended;
                }
            }
            // 无知识库命中且无有效联网条目时：服务端拼不出「参考文献」脚注，勿再 strip 模型文末参考段，
            // 否则飞书上会出现「参考来源被吃掉、脚注也不出现」。
            return raw;
        }
        return FeishuReplyReferenceStripper.strip(raw);
    }

    /**
     * CardKit 流式「中间帧」：只去掉文末参考来源半成品，不做 {@link #toCardContent} 的复杂转换，减少 CPU 与单次 payload，
     * 最终完整样式在流结束时再套用。
     */
    public static String forCardKitStreamingIntermediate(String raw) {
        if (StringUtils.isBlank(raw)) {
            return "";
        }
        return FeishuReplyReferenceStripper.strip(raw).trim();
    }

    /**
     * 流式文字 → 飞书卡片可用内容。默认按 CardKit 规则处理。
     */
    public static String toCardContent(String text) {
        return toCardContent(text, MODE_CARD_KIT);
    }

    /**
     * 根据飞书回复载体做格式化：
     * cardkit：尽量保留 Markdown，仅移除不支持的 Mermaid。
     * im_message：保守降级为 text.lark_md 更稳定的子集。
     */
    public static String toCardContent(String text, String mode) {
        if (StrUtil.isBlank(text)) {
            return text;
        }
        String normalized = normalizeCommonMarkdown(text);
        if (MODE_IM_MESSAGE.equalsIgnoreCase(mode)) {
            return toImMessageContent(normalized);
        }
        return toCardKitContent(normalized);
    }

    /**
     * CardKit 侧保留 Markdown 能力，只清除 Mermaid 代码块并做轻量空行收敛。
     */
    public static String toCardKitContent(String text) {
        if (StrUtil.isBlank(text)) {
            return text;
        }
        return text.trim();
    }

    /**
     * text.lark_md 保守子集：剥离容易失真的复杂块级语法。
     */
    public static String toImMessageContent(String text) {
        if (StrUtil.isBlank(text)) {
            return text;
        }
        String s = text;
        final String MULTILINE = "(?m)";
        s = s.replaceAll("(?is)```\\s*mermaid\\b[\\s\\S]*?```", "");
        s = s.replaceAll("(?is)```[\\s\\S]*?```", "");
        s = s.replaceAll(MULTILINE + "^\\|.*?\\|\\s*$", "");
        s = s.replaceAll(MULTILINE + "^\\|?\\s*:?-+:?\\s*\\|?$", "");
        s = s.replaceAll(MULTILINE + "^#{1,6}\\s+", "");
        s = s.replaceAll(MULTILINE + "^>\\s?", "");
        s = s.replaceAll(MULTILINE + "^[-*+]\\s+", "• ");
        s = s.replaceAll(MULTILINE + "^\\d+\\.\\s+", "• ");
        s = s.replaceAll(MULTILINE + "^---\\s*$", "");
        s = s.replaceAll("!\\[[^\\]]*\\]\\([^\\)]*\\)", "");
        s = s.replaceAll("\n{4,}", "\n\n\n");
        return s.trim();
    }

    private static String normalizeCommonMarkdown(String text) {
        if (StrUtil.isBlank(text)) {
            return text;
        }
        String s = text.replace("\r\n", "\n").replace('\r', '\n');
        s = s.replaceAll("(?m)^(#{1,6})([^\\s#])", "$1 $2");
        return s;
    }
}
