package com.wanji.know.integration.feishu;

import java.nio.charset.StandardCharsets;

/**
 * 飞书开放平台对卡片/消息体的大小约束（错误码与文档摘要）。
 * <p>
 * CardKit 更新组件时，错误码 200860：「请将卡片大小控制在 30KB 以内」。
 * 单元素 markdown 正文按 UTF-8 计字节，需低于整卡上限并预留 JSON 转义等余量。
 * </p>
 *
 * @see <a href="https://open.feishu.cn/document/uAjLw4CM/ukTMukTMukTM/cardkit-v1/card-element/update">更新组件</a>
 */
public final class FeishuContentLimits {

    private FeishuContentLimits() {}

    /**
     * CardKit 流式/非流式：markdown 元素 {@code content} 正文允许的最大 UTF-8 字节数（低于约 30KB 整卡上限）。
     * 飞书智能体发往卡片的回复正文不应超过该值。
     */
    public static final int CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES = 28_000;

    /**
     * 服务端在文末拼接「参考文献」脚注（知识库/联网多行链接）时预留的 UTF-8 字节上界；
     * 飞书渠道系统提示词据此要求模型**正文**不要超过 {@link #cardMarkdownModelBodyTargetMaxUtf8Bytes()}。
     */
    public static final int CARD_MARKDOWN_RESERVED_FOR_REFERENCE_FOOTER_UTF8_BYTES = 6_000;

    /**
     * 建议模型单次回复「正文」部分的 UTF-8 字节上限（整卡上限减去脚注预留）。
     */
    public static int cardMarkdownModelBodyTargetMaxUtf8Bytes() {
        int t = CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES - CARD_MARKDOWN_RESERVED_FOR_REFERENCE_FOOTER_UTF8_BYTES;
        return Math.max(6_000, t);
    }

    /**
     * 富文本 post：{@code content} JSON 字符串整体大小（字节）的保守上限（业务侧常用约 30KB）。
     */
    public static final int IM_POST_MESSAGE_CONTENT_JSON_MAX_BYTES = 29_000;

    /**
     * 纯 text 消息经清洗后的最大字符数（飞书单条上限的保守值）。
     */
    public static final int IM_TEXT_MESSAGE_MAX_CHARS = 45_000;

    /**
     * 服务端拼接的参考文献块起始标记（与 {@link FeishuReferenceLinkFormatter} 一致），用于 CardKit 超长时从尾部保留整块脚注。
     */
    public static final String CARDKIT_REFERENCE_FOOTER_START = "\n---\n**参考文献**\n";

    /**
     * CardKit 元素正文超长时：若含参考文献脚注，则截断正文前缀、保留从 {@link #CARDKIT_REFERENCE_FOOTER_START} 起的后缀；
     * 否则按 {@link #truncateUtf8Bytes} 从首字节截断（可能丢失尾部）。
     */
    public static String truncateUtf8BytesForCardKitMarkdown(String markdown, int maxBytes) {
        if (markdown == null) {
            return "";
        }
        if (markdown.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return markdown;
        }
        int idx = markdown.lastIndexOf(CARDKIT_REFERENCE_FOOTER_START);
        if (idx < 0) {
            return truncateUtf8Bytes(markdown, maxBytes);
        }
        String suffix = markdown.substring(idx);
        String prefix = markdown.substring(0, idx);
        return truncateUtf8BytesKeepingSuffix(prefix, suffix, maxBytes);
    }

    /**
     * 按 UTF-8 字节截断，避免截断在多字节字符中间。
     */
    public static String truncateUtf8Bytes(String s, int maxBytes) {
        if (s == null) {
            return "";
        }
        byte[] raw = s.getBytes(StandardCharsets.UTF_8);
        if (raw.length <= maxBytes) {
            return s;
        }
        int end = maxBytes;
        while (end > 0 && (raw[end - 1] & 0xC0) == 0x80) {
            end--;
        }
        return new String(raw, 0, end, StandardCharsets.UTF_8) + "\n\n…(内容过长已截断)";
    }

    /**
     * 将 {@code bodyPrefix} 截断后拼上固定后缀（如文末参考文献），保证总 UTF-8 字节不超过上限；避免「只截前面」时把参考文献整段砍掉。
     */
    public static String truncateUtf8BytesKeepingSuffix(String bodyPrefix, String suffix, int maxTotalBytes) {
        if (suffix == null) {
            suffix = "";
        }
        if (bodyPrefix == null) {
            bodyPrefix = "";
        }
        byte[] sufBytes = suffix.getBytes(StandardCharsets.UTF_8);
        if (sufBytes.length >= maxTotalBytes) {
            return truncateUtf8Bytes(suffix, maxTotalBytes);
        }
        String ellipsis = "\n\n…(内容过长已截断)";
        byte[] ell = ellipsis.getBytes(StandardCharsets.UTF_8);
        int maxForPrefixPart = maxTotalBytes - sufBytes.length;
        byte[] raw = bodyPrefix.getBytes(StandardCharsets.UTF_8);
        if (raw.length <= maxForPrefixPart) {
            return bodyPrefix + suffix;
        }
        int maxSlice = maxForPrefixPart - ell.length;
        if (maxSlice <= 0) {
            return suffix;
        }
        int end = maxSlice;
        while (end > 0 && (raw[end - 1] & 0xC0) == 0x80) {
            end--;
        }
        String head = new String(raw, 0, end, StandardCharsets.UTF_8);
        return head + ellipsis + suffix;
    }
}
