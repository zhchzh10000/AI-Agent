package com.wanji.know.chat.retrieval;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiChatAttachment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 长附件正文：按问题在附件内选相关片段注入（附件不入企业 ES，会话内自检索）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatAttachmentSnippetSelector {

    private static final Pattern TOKEN = Pattern.compile("[\\u4e00-\\u9fa5]{2,}|[A-Za-z0-9_]{3,}");

    /**
     * 切片结果缓存：同一附件正文(contentText)对同一 query 的切片选择是纯函数，
     * 百万字文件切片+打分耗时可达十余秒，重复提问不必重算。
     * key = attachmentId|contentLen|queryHash；contentText 异步解析后 length 变化即自动失效。
     * 不做容量淘汰：附件数量有限、key 随会话自然更替；如需可后续接 Caffeine。
     */
    private final ConcurrentHashMap<String, String> snippetCache = new ConcurrentHashMap<>();

    private final ChatTurnConfig turnConfig;

    /**
     * 对超长附件按 query 挑片段；未超阈值原样返回。
     */
    public List<AiChatAttachment> selectForPrompt(List<AiChatAttachment> attachments, String query) {
        if (attachments == null || attachments.isEmpty()) {
            return attachments;
        }
        int threshold = turnConfig.getAttachmentRetrievalFallbackThreshold();
        int budget = Math.max(4000, turnConfig.getAttachmentBudgetMaxChars());
        int windowSize = Math.max(2000, turnConfig.getAttachmentSnippetWindowSize());
        int windowOverlap = Math.max(0, turnConfig.getAttachmentSnippetWindowOverlap());
        List<AiChatAttachment> out = new ArrayList<>(attachments.size());
        for (AiChatAttachment att : attachments) {
            String text = att.getContentText();
            if (text == null || text.length() <= threshold) {
                out.add(att);
                continue;
            }
            String cacheKey = buildCacheKey(att, text, query);
            boolean cached = snippetCache.containsKey(cacheKey);
            String selected = cached
                    ? snippetCache.get(cacheKey)
                    : selectSnippets(text, query, budget, windowSize, windowOverlap);
            if (!cached) {
                snippetCache.put(cacheKey, selected);
            }
            AiChatAttachment slim = copyMeta(att);
            slim.setContentText(selected);
            out.add(slim);
            log.info("[AttachmentSnippet] file={} origChars={} keptChars={} cached={}",
                    att.getFileName(), text.length(), selected.length(), cached);
        }
        return out;
    }

    private static String buildCacheKey(AiChatAttachment att, String text, String query) {
        return (att.getId() != null ? att.getId() : "noid") + "|len=" + text.length()
                + "|q=" + (query == null ? 0 : query.hashCode());
    }

    String selectSnippets(String text, String query, int budget, int windowSize, int windowOverlap) {
        List<String> windows = splitWindows(text, windowSize, windowOverlap);
        if (windows.isEmpty()) {
            return text.substring(0, Math.min(budget, text.length()));
        }
        List<String> qTokens = tokenList(query);
        List<Scored> scored = new ArrayList<>();
        for (int i = 0; i < windows.size(); i++) {
            String w = windows.get(i);
            int score = scoreWindow(w, qTokens, query);
            // 保底：无 query 时优先前部；有 query 时也保留首窗一点结构
            if (i == 0) {
                score += 2;
            }
            scored.add(new Scored(i, score, w));
        }
        scored.sort(Comparator.comparingInt(Scored::score).reversed().thenComparingInt(Scored::index));

        StringBuilder sb = new StringBuilder();
        sb.append("（附件过长，已按问题抽取相关片段；非全文）\n");
        Set<Integer> used = new HashSet<>();
        for (Scored s : scored) {
            // 0 分窗口不 break，跳过优先让高分窗口先入；但若预算已用大半，0 分窗口仍按文档原序补齐填满预算，
            // 避免「检查类问题关键词不命中」时只给首窗几千字就停（原 break 逻辑的病灶）。
            if (s.score <= 0) {
                continue;
            }
            if (!used.add(s.index)) {
                continue;
            }
            String piece = "\n--- 片段#" + (s.index + 1) + " ---\n" + s.text;
            if (sb.length() + piece.length() > budget) {
                int remain = budget - sb.length();
                if (remain > 200) {
                    sb.append(piece, 0, Math.min(piece.length(), remain)).append("…");
                }
                break;
            }
            sb.append(piece);
            if (sb.length() >= budget * 9 / 10) {
                break;
            }
        }
        // 高分窗口取完后，若仍未填满预算，按文档原序补齐 0 分窗口，让模型看到更多内容
        for (Scored s : scored) {
            if (sb.length() >= budget * 9 / 10) {
                break;
            }
            if (s.score > 0) {
                continue;
            }
            if (!used.add(s.index)) {
                continue;
            }
            String piece = "\n--- 片段#" + (s.index + 1) + " ---\n" + s.text;
            if (sb.length() + piece.length() > budget) {
                int remain = budget - sb.length();
                if (remain > 200) {
                    sb.append(piece, 0, Math.min(piece.length(), remain)).append("…");
                }
                break;
            }
            sb.append(piece);
        }
        if (sb.length() < 100) {
            return text.substring(0, Math.min(budget, text.length()))
                    + "\n…（附件过大，已截断；未匹配到更相关片段时保留前部）";
        }
        return sb.toString();
    }

    private static List<String> splitWindows(String text, int size, int overlap) {
        List<String> out = new ArrayList<>();
        if (StrUtil.isBlank(text)) {
            return out;
        }
        int n = text.length();
        int step = Math.max(1, size - Math.max(0, overlap));
        for (int i = 0; i < n; i += step) {
            int end = Math.min(n, i + size);
            out.add(text.substring(i, end));
            if (end >= n) {
                break;
            }
        }
        return out;
    }

    private static List<String> tokenList(String q) {
        List<String> list = new ArrayList<>();
        if (StrUtil.isBlank(q)) {
            return list;
        }
        // CJK 整段 + 英文/数字 token（原逻辑）
        Matcher m = TOKEN.matcher(q.toLowerCase(Locale.ROOT));
        // 收集 CJK 整段，单独做滑动子串切分（去重）
        LinkedHashSet<String> dedup = new LinkedHashSet<>();
        List<String> cjkSegments = new ArrayList<>();
        while (m.find()) {
            String g = m.group();
            dedup.add(g);
            if (isCjk(g)) {
                cjkSegments.add(g);
            }
        }
        // 对每个 CJK 整段切出 2~4 字滑动子串，让长句能匹配文档里的短词
        // 例：「熟读招标文件」→ 招标/文件/招标文件 等，否则整段在全文 0 命中
        for (String seg : cjkSegments) {
            int n = seg.length();
            for (int len = 2; len <= 4 && len <= n; len++) {
                for (int i = 0; i + len <= n; i++) {
                    dedup.add(seg.substring(i, i + len));
                }
            }
        }
        list.addAll(dedup);
        return list;
    }

    private static boolean isCjk(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '一' || c > '龥') {
                return false;
            }
        }
        return true;
    }

    private static int scoreWindow(String window, List<String> qTokens, String query) {
        if (StrUtil.isBlank(window)) {
            return 0;
        }
        String lower = window.toLowerCase(Locale.ROOT);
        int score = 0;
        // 子串切分后 qTokens 含大量 2~4 字短词，同一长词命中时其子串也会命中导致重复计分。
        // 按 token 长度降序，命中即标记已覆盖区间，短词落在已覆盖区间内则跳过，避免重复累加。
        boolean[] covered = new boolean[lower.length()];
        List<String> ordered = new ArrayList<>(qTokens);
        ordered.sort((a, b) -> Integer.compare(b.length(), a.length()));
        for (String t : ordered) {
            if (t.length() < 2) {
                continue;
            }
            int idx = lower.indexOf(t);
            while (idx >= 0) {
                boolean overlap = false;
                for (int j = idx; j < idx + t.length(); j++) {
                    if (covered[j]) {
                        overlap = true;
                        break;
                    }
                }
                if (!overlap) {
                    for (int j = idx; j < idx + t.length(); j++) {
                        covered[j] = true;
                    }
                    // 长词权重高：>=4字+3，3字+2，2字+1（短词噪声大、权重低）
                    score += t.length() >= 4 ? 3 : (t.length() >= 3 ? 2 : 1);
                }
                idx = lower.indexOf(t, idx + 1);
            }
        }
        if (StrUtil.isNotBlank(query) && query.length() >= 4) {
            String q = query.trim();
            if (q.length() <= 40 && window.contains(q)) {
                score += 8;
            }
        }
        return score;
    }

    private static AiChatAttachment copyMeta(AiChatAttachment att) {
        AiChatAttachment slim = new AiChatAttachment();
        slim.setId(att.getId());
        slim.setFileName(att.getFileName());
        slim.setParseStatus(att.getParseStatus());
        slim.setSessionId(att.getSessionId());
        slim.setMessageId(att.getMessageId());
        slim.setFileType(att.getFileType());
        return slim;
    }

    private static record Scored(int index, int score, String text) {
    }
}
