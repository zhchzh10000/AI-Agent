package com.wanji.know.chat.retrieval;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.util.RetrievalLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 基于附件 {@code contentText} 规则拼接 KB 检索 query（零 LLM）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatAttachmentRetrievalQueryBuilder {

    private static final Pattern INDUSTRIAL_KEYWORD = Pattern.compile(
            "报警|错误码|故障码|配置更改|检测到的|恢复脚本|确认或拒绝|"
                    + "E\\d+|\\b\\d{4,6}\\b|抛料|偏移|MARK|贴片机|SMT|段位器|飞达|吸嘴",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern ALARM_CODE = Pattern.compile("\\b(\\d{5})\\b");

    private static final Pattern ATTACHMENT_PREFIX = Pattern.compile("^【附件:[^】]+】");

    private static final List<Pattern> DEFAULT_GENERIC_PATTERNS = List.of(
            Pattern.compile("怎么(办|处理|解决|查)"),
            Pattern.compile("该怎么解决"),
            Pattern.compile("什么原因"),
            Pattern.compile("是什么问题"),
            Pattern.compile("帮我(看看|分析)"),
            Pattern.compile("如何处理"),
            Pattern.compile("怎么办"),
            Pattern.compile("如图|图中|见图|见附图|如图所示|图片里|截图里"));

    private final ChatTurnConfig turnConfig;

    public AttachmentRetrievalQueryResult build(
            String userMessage,
            String standaloneQuery,
            List<AiChatAttachment> attachments) {
        long start = System.nanoTime();
        ChatTurnConfig.AttachmentRetrieval cfg = turnConfig.getAttachmentRetrieval();
        String standalone = StrUtil.blankToDefault(standaloneQuery, userMessage);
        standalone = standalone != null ? standalone.trim() : "";

        if (!cfg.isEnabled() || CollUtil.isEmpty(attachments)) {
            long ms = (System.nanoTime() - start) / 1_000_000L;
            return AttachmentRetrievalQueryResult.fallback(standalone, ms);
        }

        String user = userMessage != null ? userMessage.trim() : "";
        int maxAtt = Math.max(1, cfg.getMaxAttachmentsForQuery());
        List<AiChatAttachment> forQuery = attachments.size() <= maxAtt
                ? attachments
                : attachments.subList(0, maxAtt);

        List<String> snippets = new ArrayList<>();
        for (AiChatAttachment att : forQuery) {
            String snippet = extractRetrievalSnippet(att, cfg);
            if (StrUtil.isNotBlank(snippet)) {
                snippets.add(snippet);
            }
        }

        String joinedSnippets = String.join(" ", snippets).trim();
        boolean generic = isGenericQuery(user, cfg);
        boolean attachmentDriven = generic || user.isEmpty();

        String compactKb = buildCompactKbQuery(forQuery, cfg);
        List<String> fallbacks = buildKbFallbackQueries(compactKb, forQuery, cfg);

        String kbQuery;
        if (attachmentDriven) {
            kbQuery = StrUtil.isNotBlank(compactKb) ? compactKb : buildAttachmentDrivenKbQuery(joinedSnippets, user);
        } else {
            kbQuery = standalone;
            if (StrUtil.isNotBlank(joinedSnippets)) {
                kbQuery = StrUtil.isBlank(kbQuery) ? joinedSnippets : kbQuery + " " + joinedSnippets;
            }
        }
        kbQuery = truncate(kbQuery.trim(), cfg.getTotalQueryMaxChars());
        if (StrUtil.isBlank(kbQuery)) {
            kbQuery = standalone;
        }

        String webQuery;
        if (cfg.isWebSearchUseAttachmentSnippet()) {
            webQuery = kbQuery;
        } else if (StrUtil.isNotBlank(user)) {
            webQuery = user;
        } else {
            webQuery = standalone;
        }

        long buildMs = (System.nanoTime() - start) / 1_000_000L;
        if (cfg.isEnabled() && CollUtil.isNotEmpty(forQuery)) {
            log.info("[AttachmentRetrieval] kb=\"{}\" web=\"{}\" fallback={} generic={}",
                    RetrievalLog.logPreview(kbQuery, 96), RetrievalLog.logPreview(webQuery, 48),
                    fallbacks.size(), attachmentDriven);
        }

        return AttachmentRetrievalQueryResult.builder()
                .kbRetrievalQuery(kbQuery)
                .kbFallbackQueries(fallbacks)
                .webSearchQuery(webQuery != null ? webQuery.trim() : "")
                .attachmentDriven(attachmentDriven)
                .buildMs(buildMs)
                .build();
    }

    /**
     * 紧凑 KB query：对齐用户手动搜索「36330 检测到的配置更改怎么操作」的形态，避免长 OCR 冲淡混合检索。
     */
    private String buildCompactKbQuery(List<AiChatAttachment> attachments, ChatTurnConfig.AttachmentRetrieval cfg) {
        for (AiChatAttachment att : attachments) {
            List<String> lines = extractMatchedLines(att, cfg);
            if (lines.isEmpty()) {
                continue;
            }
            String primaryCode = null;
            String bestLine = null;
            for (String line : lines) {
                String code = firstAlarmCode(line);
                if (code != null) {
                    primaryCode = code;
                    bestLine = line;
                    break;
                }
            }
            if (primaryCode == null) {
                continue;
            }
            String core = StrUtil.isNotBlank(bestLine) ? sanitizeLineForQuery(bestLine) : primaryCode;
            if (core.startsWith(primaryCode)) {
                core = core.substring(primaryCode.length()).trim();
            }
            String q = StrUtil.isBlank(core)
                    ? primaryCode + " 怎么处理"
                    : primaryCode + " " + core + " 怎么处理";
            return truncate(q.trim(), Math.min(200, cfg.getTotalQueryMaxChars()));
        }
        return "";
    }

    private List<String> buildKbFallbackQueries(
            String compactKb, List<AiChatAttachment> attachments, ChatTurnConfig.AttachmentRetrieval cfg) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (StrUtil.isNotBlank(compactKb)) {
            String op = compactKb.replace("怎么处理", "怎么操作");
            if (!op.equals(compactKb)) {
                out.add(op);
            }
        }
        for (AiChatAttachment att : attachments) {
            List<String> lines = extractMatchedLines(att, cfg);
            for (String line : lines) {
                String code = firstAlarmCode(line);
                if (code == null) {
                    continue;
                }
                String sanitized = sanitizeLineForQuery(line);
                out.add(code);
                if (StrUtil.isNotBlank(sanitized) && !sanitized.equals(code)) {
                    out.add(sanitized);
                    out.add(code + " " + sanitized.replaceFirst("^" + code + "\\s*", "").trim() + " 怎么操作");
                }
                break;
            }
        }
        if (StrUtil.isNotBlank(compactKb)) {
            out.remove(compactKb);
        }
        return new ArrayList<>(out);
    }

    private List<String> extractMatchedLines(AiChatAttachment att, ChatTurnConfig.AttachmentRetrieval cfg) {
        if (att == null || StrUtil.isBlank(att.getContentText())) {
            return List.of();
        }
        String raw = att.getContentText().trim();
        int scanLen = Math.min(raw.length(), Math.max(1, cfg.getScanMaxChars()));
        String scanned = raw.substring(0, scanLen);

        List<String> matchedLines = new ArrayList<>();
        for (String line : scanned.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() < 2 && !trimmed.matches("\\w+")) {
                continue;
            }
            if (INDUSTRIAL_KEYWORD.matcher(trimmed).find()) {
                matchedLines.add(trimmed);
            }
        }
        if (matchedLines.isEmpty() && StrUtil.isNotBlank(scanned)) {
            String first = scanned.split("\\R")[0].trim();
            if (StrUtil.isNotBlank(first)) {
                matchedLines.add(first);
            }
        }
        return matchedLines;
    }

    private static String sanitizeLineForQuery(String line) {
        if (StrUtil.isBlank(line)) {
            return "";
        }
        String s = ATTACHMENT_PREFIX.matcher(line.trim()).replaceFirst("").trim();
        s = s.replaceAll("\\d{4}-\\d{2}-\\d{2}[^\\s]*", "").trim();
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    private static String firstAlarmCode(String line) {
        if (StrUtil.isBlank(line)) {
            return null;
        }
        Matcher m = ALARM_CODE.matcher(line);
        return m.find() ? m.group(1) : null;
    }

    private String extractRetrievalSnippet(AiChatAttachment att, ChatTurnConfig.AttachmentRetrieval cfg) {
        if (att == null || StrUtil.isBlank(att.getContentText())) {
            return "";
        }
        List<String> matchedLines = extractMatchedLines(att, cfg);
        String body;
        if (matchedLines.isEmpty()) {
            return "";
        }
        body = String.join("\n", matchedLines);
        body = truncate(body.trim(), cfg.getSnippetMaxChars());

        if (StrUtil.isBlank(body)) {
            return "";
        }
        if (cfg.isIncludeFileName() && StrUtil.isNotBlank(att.getFileName())) {
            return "【附件:" + att.getFileName().trim() + "】" + body;
        }
        return body;
    }

    /**
     * 泛化问句 + 附件时：优先用 OCR 中的报警码/关键行检索，避免「如图/怎么处理」稀释 ES query。
     */
    private String buildAttachmentDrivenKbQuery(String joinedSnippets, String user) {
        if (StrUtil.isBlank(joinedSnippets)) {
            return StrUtil.isNotBlank(user) ? user : "";
        }
        String codes = extractAlarmCodes(joinedSnippets);
        StringBuilder q = new StringBuilder();
        if (StrUtil.isNotBlank(codes)) {
            q.append(codes);
        }
        if (StrUtil.isNotBlank(joinedSnippets)) {
            if (q.length() > 0) {
                q.append(' ');
            }
            q.append(joinedSnippets);
        }
        // 有有效摘录时不再拼接「遇到如图…该怎么解决」等泛化用户话，避免冲淡 36330 等信号
        if (q.length() == 0 && StrUtil.isNotBlank(user)) {
            q.append(user);
        }
        return q.toString().trim();
    }

    /** 从摘录中提取 4～6 位数字报警码（去重保序），如 36330、36370。 */
    private static String extractAlarmCodes(String text) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        LinkedHashSet<String> codes = new LinkedHashSet<>();
        Matcher m = ALARM_CODE.matcher(text);
        while (m.find()) {
            codes.add(m.group(1));
            if (codes.size() >= 5) {
                break;
            }
        }
        return String.join(" ", codes);
    }

    private boolean isGenericQuery(String userMessage, ChatTurnConfig.AttachmentRetrieval cfg) {
        if (!cfg.isGenericQueryPrioritizeAttachment()) {
            return false;
        }
        if (StrUtil.isBlank(userMessage)) {
            return true;
        }
        String msg = userMessage.trim();
        if (msg.length() <= 12) {
            for (Pattern p : resolveGenericPatterns(cfg)) {
                if (p.matcher(msg).find()) {
                    return true;
                }
            }
        }
        for (Pattern p : resolveGenericPatterns(cfg)) {
            if (p.matcher(msg).find()) {
                return true;
            }
        }
        return false;
    }

    private List<Pattern> resolveGenericPatterns(ChatTurnConfig.AttachmentRetrieval cfg) {
        if (CollUtil.isEmpty(cfg.getGenericQueryPatterns())) {
            return DEFAULT_GENERIC_PATTERNS;
        }
        List<Pattern> patterns = new ArrayList<>();
        for (String raw : cfg.getGenericQueryPatterns()) {
            if (StrUtil.isNotBlank(raw)) {
                patterns.add(Pattern.compile(raw.trim()));
            }
        }
        return patterns.isEmpty() ? DEFAULT_GENERIC_PATTERNS : patterns;
    }

    private static String truncate(String text, int maxChars) {
        if (text == null || maxChars <= 0) {
            return "";
        }
        if (text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars);
    }
}
