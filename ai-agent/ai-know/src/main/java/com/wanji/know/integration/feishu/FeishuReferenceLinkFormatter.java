package com.wanji.know.integration.feishu;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.dto.response.WebSearchResult;

import java.util.List;

/**
 * 飞书卡片/消息文末「参考来源」：不采用模型输出的参考段落，由服务端拼接可点击链接。
 * <p>
 * 知识库文档顺序与 {@link com.wanji.know.service.impl.AiChatServiceImpl#fillKbRefDocumentIds} 写入的
 * {@code ChatRequest.kbRefDocumentIds} 一致；联网条目与 {@code ChatRequest.webSearchRefs} 一致。
 */
public final class FeishuReferenceLinkFormatter {

    private FeishuReferenceLinkFormatter() {}

    /** 单类参考文献在卡片中最多展示的可点击条数，超出部分以文案提示“已折叠”。 */
    private static final int MAX_KB_REFS_DISPLAY = 5;
    private static final int MAX_WEB_REFS_DISPLAY = 5;

    /**
     * 先 strip 模型参考块，再按需追加：知识库（有编辑器 base 时为可点击链接，否则仅标题与文档 ID）+ 联网 {@code http(s)} 链接。
     */
    public static String replaceOrAppendLinkedReferences(String markdown, List<Long> documentIds, List<String> titlesInOrder,
            String baseEditorUrl, List<WebSearchResult> webSearchResults) {
        String base = normalizeBaseUrl(baseEditorUrl);
        int kbTotal = 0;
        if (CollUtil.isNotEmpty(documentIds)) {
            for (Long id : documentIds) {
                if (id != null && id > 0) {
                    kbTotal++;
                }
            }
        }
        boolean kbLinked = kbTotal > 0 && !base.isEmpty();
        boolean kbPlain = kbTotal > 0 && base.isEmpty();
        boolean hasWeb = hasValidWebRefs(webSearchResults);
        if (!kbLinked && !kbPlain && !hasWeb) {
            return null;
        }

        String body = FeishuReplyReferenceStripper.strip(markdown != null ? markdown : "");
        StringBuilder sb = new StringBuilder(body.trim());
        if (sb.length() > 0 && !sb.toString().endsWith("\n")) {
            sb.append("\n");
        }
        sb.append(FeishuContentLimits.CARDKIT_REFERENCE_FOOTER_START);

        if (kbLinked) {
            sb.append("\n**📚 知识库**（").append(kbTotal).append("）\n\n");
            int lineNo = 1;
            int kbDisplayed = 0;
            for (int i = 0; i < documentIds.size(); i++) {
                Long id = documentIds.get(i);
                if (id == null || id <= 0) {
                    continue;
                }
                if (kbDisplayed >= MAX_KB_REFS_DISPLAY) {
                    break;
                }
                kbDisplayed++;
                String title = (titlesInOrder != null && i < titlesInOrder.size()) ? titlesInOrder.get(i) : ("文档" + id);
                String esc = escapeMarkdownLinkTitle(title);
                sb.append(lineNo++).append(". [").append(esc).append("](").append(appendEditorIdQuery(base, id))
                        .append(")\n");
            }
            if (kbTotal > kbDisplayed) {
                sb.append("\n*（共 ").append(kbTotal).append(" 条，此处展示前 ").append(kbDisplayed)
                        .append(" 条，超出部分已折叠；其余可在 Web 端会话中查看）*\n");
            }
        } else if (kbPlain) {
            sb.append("\n**📚 知识库**（").append(kbTotal).append("）\n\n");
            int lineNo = 1;
            int kbDisplayed = 0;
            for (int i = 0; i < documentIds.size(); i++) {
                Long id = documentIds.get(i);
                if (id == null || id <= 0) {
                    continue;
                }
                if (kbDisplayed >= MAX_KB_REFS_DISPLAY) {
                    break;
                }
                kbDisplayed++;
                String title = (titlesInOrder != null && i < titlesInOrder.size()) ? titlesInOrder.get(i) : ("文档" + id);
                sb.append(lineNo++).append(". ").append(escapeMarkdownLinkTitle(title)).append("（id=").append(id)
                        .append("）\n");
            }
            if (kbTotal > kbDisplayed) {
                sb.append("\n*（共 ").append(kbTotal).append(" 条，此处展示前 ").append(kbDisplayed)
                        .append(" 条，超出部分已折叠）*\n");
            }
        }

        List<WebSearchResult> validWeb = filterValidWebRefs(webSearchResults);
        if (hasWeb) {
            int webTotal = validWeb.size();
            sb.append("\n**🌐 网络**（").append(webTotal).append("）\n\n");
            int shown = 0;
            for (WebSearchResult w : validWeb) {
                if (shown >= MAX_WEB_REFS_DISPLAY) {
                    break;
                }
                shown++;
                String url = w.getUrl().trim();
                String label = StrUtil.isNotBlank(w.getTitle()) ? w.getTitle().trim() : "网络";
                sb.append(shown).append(". [").append(escapeMarkdownLinkTitle(label)).append("](").append(url)
                        .append(")\n");
            }
            if (webTotal > shown) {
                sb.append("\n*（共 ").append(webTotal).append(" 条，此处展示前 ").append(shown)
                        .append(" 条，超出部分已折叠；其余可在 Web 端会话中查看）*\n");
            }
        }
        return sb.toString();
    }

    private static List<WebSearchResult> filterValidWebRefs(List<WebSearchResult> webSearchResults) {
        if (CollUtil.isEmpty(webSearchResults)) {
            return List.of();
        }
        List<WebSearchResult> out = new java.util.ArrayList<>();
        for (WebSearchResult w : webSearchResults) {
            if (w == null || StrUtil.isBlank(w.getUrl())) {
                continue;
            }
            String url = w.getUrl().trim();
            if (url.startsWith("http://") || url.startsWith("https://")) {
                out.add(w);
            }
        }
        return out;
    }

    /** 与 {@link FeishuStreamFormatUtil#prepareFeishuMarkdown}  gate 一致，避免「列表非空但无有效 URL」时不进入拼接。 */
    static boolean hasValidWebRefs(List<WebSearchResult> webSearchResults) {
        if (CollUtil.isEmpty(webSearchResults)) {
            return false;
        }
        for (WebSearchResult w : webSearchResults) {
            if (w == null || StrUtil.isBlank(w.getUrl())) {
                continue;
            }
            String u = w.getUrl().trim();
            if (u.startsWith("http://") || u.startsWith("https://")) {
                return true;
            }
        }
        return false;
    }

    static String normalizeBaseUrl(String baseEditorUrl) {
        if (baseEditorUrl == null) {
            return "";
        }
        String s = baseEditorUrl.trim();
        if (s.isEmpty()) {
            return "";
        }
        while (s.endsWith("?") || s.endsWith("&")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        return s;
    }

    static String escapeMarkdownLinkTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.replace("\\", "\\\\").replace("]", "\\]");
    }

    /** 兼容三种 base：`.../editor`、`.../editor?x=1`、`.../editor?id=`。 */
    private static String appendEditorIdQuery(String normalizedBase, long id) {
        if (StrUtil.isBlank(normalizedBase)) {
            return "";
        }
        String b = normalizedBase.trim();
        if (b.endsWith("id=")) {
            return b + id;
        }
        char sep = b.indexOf('?') >= 0 ? '&' : '?';
        return b + sep + "id=" + id;
    }
}
