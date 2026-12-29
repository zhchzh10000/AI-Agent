package com.wanji.know.chat.citation;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.dto.response.KbDocumentResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 句末溯源解析器：把模型生成的 <code>[N]</code>（或全角 <code>【N】</code>）标注解析为结构化句级引用。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>标注只识别<b>句尾/行尾</b>的连续标注组（如 <code>这是结论。[1]</code>、<code>这是结论。[1][3]</code>）；
 *       句中方括号（如 <code>arr[1]</code>、参考文档[3]写得很详细）不视为标注。</li>
 *   <li>fenced code block（``` 围拢）与行内 code span（`...`）内的 <code>[N]</code> 一概跳过，
 *       既不做标注也不删除 code 内容。</li>
 *   <li>编号经 {@code uniqueDocuments} 映射，越界（&lt;=0 或 &gt; 列表大小）视为模型幻觉丢弃。
 *       越界丢弃、位置不符残留、超上限截断均记 info 日志，供观测提示词位置规则与编号约束的实际表现。</li>
 *   <li>相邻句子引用同一组文档、且之间只隔空白时合并为一条（见 {@link #mergeAdjacentSameSource}），
 *       避免列表类回答逐句各出一张内容相同的「原文」卡片。</li>
 *   <li>清洗后正文 = 原正文去掉全部标注标记；偏移在清洗后正文上计算。</li>
 *   <li><b>正文口径</b>：句级定位只基于「最终回答正文」——原始正文非贪婪剥掉全部
 *       <code>&lt;thinking&gt;…&lt;/thinking&gt;</code>（兼容未闭合）后再 trim。思考草稿里的标注只从
 *       正文中剔除、不产引用；<code>startOffset</code>/<code>endOffset</code> 即相对该正文的
 *       0-based 偏移（<code>endOffset</code> 闭区间），前端切段时必须使用同一口径
 *       （先剥思考块、再 trim），或先按 {@code sentenceText} 反查校验。</li>
 * </ul>
 */
@Component
@Slf4j
public class SentenceCitationParser {

    /** 每句引用原文上限（字符数） */
    private static final int QUOTE_MAX_CHARS = 800;
    /** 每条消息句级引用上限（条数） */
    private static final int MAX_SENTENCE_REFS = 20;

    /** 标注标记：半角 [N] 或全角 【N】 */
    private static final Pattern MARKER = Pattern.compile("\\[(\\d+)\\]|【(\\d+)】");
    /** 句子分隔符（句末标点或换行） */
    private static final String TERMINATORS = "。！？!?\n";
    /** 分句级标点（用于放宽句末判定，吸收「如下：[1]」「（xxx）[1]」等模型常见位置）：冒号/逗号/分号/顿号/右括号/引号等 */
    private static final String CLAUSE_BOUNDARY = "：:，,、；;）)】]》〉」』\"'";

    /**
     * 解析正文中的句末引用标注。
     *
     * @param rawReply         模型原始正文（可能含 [N] 标注）；无标注时原文返回
     * @param uniqueDocuments  本轮检索去重后的文档列表（即 prompt 中【文档N】的同一份列表）
     * @return 清洗后正文 + 句级引用列表；无合法标注时 sentenceRefs 为空
     */
    public CitationResult parse(String rawReply, List<KbDocumentResponse> uniqueDocuments) {
        if (StrUtil.isBlank(rawReply)) {
            return CitationResult.builder().cleanContent(StrUtil.nullToEmpty(rawReply)).sentenceRefs(List.of()).build();
        }
        String raw = rawReply;
        int n = raw.length();
        try {
            boolean[] inCode = computeCodeMask(raw);
            List<int[]> markers = findMarkers(raw, inCode);
            if (markers.isEmpty()) {
                return CitationResult.builder().cleanContent(raw).sentenceRefs(List.of()).build();
            }
            // 思考区掩码：思考草稿里的标注不参与句级定位（正文口径见类注释）。
            boolean[] inThinking = computeThinkingMask(raw);

            List<List<int[]>> groups = groupMarkers(raw, markers);
            // 标注标记的待移除区间 [start,end) → 该组命中的 CitationRef 列表
            Map<Integer, List<CitationRef>> citesBySpanStart = new LinkedHashMap<>();
            // 标注组的锚点：其所属句子在 raw 中以哪个 terminator 结尾（-1 表示无前驱 terminator，即行尾情形）
            Map<Integer, Integer> anchorTermBySpanStart = new LinkedHashMap<>();
            List<int[]> removeSpans = new ArrayList<>();
            int residualGroups = 0;
            int thinkingGroups = 0;
            for (List<int[]> group : groups) {
                int firstStart = group.get(0)[0];
                int lastEnd = group.get(group.size() - 1)[1];
                if (!isTrailingAnnotation(group, raw)) {
                    residualGroups++;
                    continue;
                }
                // 标注的剔除范围保持历史口径（含思考区），保证 cleanContent 与改动前逐字一致
                removeSpans.add(new int[]{firstStart, lastEnd});
                if (inThinking[firstStart]) {
                    // 思考草稿里的标注：只从正文剔除，不产引用
                    thinkingGroups++;
                    continue;
                }
                List<CitationRef> citations = new ArrayList<>();
                for (int[] mk : group) {
                    CitationRef ref = mapToCitation(mk[2], uniqueDocuments);
                    if (ref != null) {
                        citations.add(ref);
                    }
                }
                // 同一句内重复标注（[1][1]、两组标注落到同一句）只保留一条
                citations = dedupeCitations(citations);
                if (citations.isEmpty()) {
                    // 整组越界：仍视为标注，从正文剔除但无引用
                    continue;
                }
                citesBySpanStart.put(firstStart, citations);
                anchorTermBySpanStart.put(firstStart, findAnchorTerminator(raw, firstStart));
            }
            if (residualGroups > 0) {
                // 位置不符（标点前/句中/表格内）的标注解析不到、原样留在正文——该计数是提示词位置规则
                // 是否生效的直接观测指标，若持续偏高需回看提示词。
                log.info("[SentenceCite] {} 组标注位置不符（标点前/句中/表格内），未解析、保留在正文", residualGroups);
            }
            if (thinkingGroups > 0) {
                // 思考草稿里的标注：已从正文剔除但不产引用。持续偏高说明模型在思考阶段就写了标注，
                // 属预期行为（最终引用只认正文），该计数仅用于观测。
                log.info("[SentenceCite] {} 组标注位于思考区（thinking），已剔除、不产引用", thinkingGroups);
            }
            if (removeSpans.isEmpty()) {
                return CitationResult.builder().cleanContent(raw).sentenceRefs(List.of()).build();
            }
            removeSpans.sort(Comparator.comparingInt(s -> s[0]));

            // 构建清洗后正文 + raw→clean 偏移映射
            int[] rawToClean = new int[n];
            java.util.Arrays.fill(rawToClean, -1);
            StringBuilder clean = new StringBuilder();
            int i = 0;
            int ri = 0;
            for (int[] span : removeSpans) {
                while (i < span[0]) {
                    clean.append(raw.charAt(i));
                    rawToClean[i] = clean.length() - 1;
                    i++;
                }
                i = span[1]; // 跳过标注区间
            }
            while (i < n) {
                clean.append(raw.charAt(i));
                rawToClean[i] = clean.length() - 1;
                i++;
            }
            String cleanContent = clean.toString();

            List<SentenceRef> sentenceRefs = buildSentenceRefs(raw, cleanContent, rawToClean, inThinking, n,
                    citesBySpanStart, anchorTermBySpanStart);
            return CitationResult.builder().cleanContent(cleanContent).sentenceRefs(sentenceRefs).build();
        } catch (Exception e) {
            log.warn("[SentenceCite] 解析句末标注失败，降级为原正文: {}", e.getMessage());
            return CitationResult.builder().cleanContent(raw).sentenceRefs(List.of()).build();
        }
    }

    /** 计算 code 掩码：fenced code block 与行内 code span 内的字符标记为 true（其内 [N] 不是标注）。 */
    private boolean[] computeCodeMask(String raw) {
        int n = raw.length();
        boolean[] inCode = new boolean[n];
        // fenced code blocks：``` ... ```
        int i = 0;
        while (i < n) {
            int fence = raw.indexOf("```", i);
            if (fence < 0) {
                break;
            }
            int close = raw.indexOf("```", fence + 3);
            if (close < 0) {
                close = n;
            }
            for (int j = fence; j < Math.min(close + 3, n); j++) {
                inCode[j] = true;
            }
            i = close + 3;
        }
        // 行内 code span：` ... `（不落在 fenced 区域内的反引号）
        i = 0;
        while (i < n) {
            if (inCode[i]) {
                i++;
                continue;
            }
            int open = raw.indexOf('`', i);
            if (open < 0) {
                break;
            }
            if (inCode[open]) {
                i = open + 1;
                continue;
            }
            int close = raw.indexOf('`', open + 1);
            if (close < 0) {
                i = open + 1;
                continue;
            }
            for (int j = open; j <= close; j++) {
                inCode[j] = true;
            }
            i = close + 1;
        }
        return inCode;
    }

    /**
     * 计算思考区掩码：{@code <thinking>…</thinking>}（非贪婪）覆盖的字符标记为 true。
     *
     * <p>与 {@code AiChatServiceImpl.stripThinking} 语义一致：逐个匹配最近的闭合标签；未闭合的
     * {@code <thinking>} 视为覆盖到文本末尾（流被切断时的兜底）。无标签时返回全 false，
     * 因此不带思考链的模型行为与改动前完全一致。</p>
     */
    private boolean[] computeThinkingMask(String raw) {
        int n = raw.length();
        boolean[] inThinking = new boolean[n];
        int i = 0;
        while (i < n) {
            int open = raw.indexOf("<thinking>", i);
            if (open < 0) {
                break;
            }
            int close = raw.indexOf("</thinking>", open + "<thinking>".length());
            int end = close < 0 ? n : Math.min(close + "</thinking>".length(), n);
            for (int j = open; j < end; j++) {
                inThinking[j] = true;
            }
            i = end;
        }
        return inThinking;
    }

    /** 找出所有 code 区域之外的标注标记：[start, end, num]。 */
    private List<int[]> findMarkers(String raw, boolean[] inCode) {
        List<int[]> markers = new ArrayList<>();
        Matcher m = MARKER.matcher(raw);
        while (m.find()) {
            int start = m.start();
            if (inCode[start]) {
                continue;
            }
            String numStr = m.group(1) != null ? m.group(1) : m.group(2);
            if (numStr.length() > 4) {
                continue; // 防超长数字
            }
            int num;
            try {
                num = Integer.parseInt(numStr);
            } catch (NumberFormatException e) {
                continue;
            }
            markers.add(new int[]{start, m.end(), num});
        }
        return markers;
    }

    /** 把相邻（仅空格/制表分隔）的标记归为同组，作为「一句多标」处理。 */
    private List<List<int[]>> groupMarkers(String raw, List<int[]> markers) {
        List<List<int[]>> groups = new ArrayList<>();
        List<int[]> cur = null;
        int prevEnd = -1;
        for (int[] mk : markers) {
            if (cur == null) {
                cur = new ArrayList<>();
                cur.add(mk);
                groups.add(cur);
            } else {
                String gap = raw.substring(prevEnd, mk[0]);
                boolean adjacent = gap.length() <= 4 && gap.matches("[ \t]*");
                if (adjacent) {
                    cur.add(mk);
                } else {
                    cur = new ArrayList<>();
                    cur.add(mk);
                    groups.add(cur);
                }
            }
            prevEnd = mk[1];
        }
        return groups;
    }

    /**
     * 判断一组标记是否为「句尾/行尾」的标注：
     * <ul>
     *   <li>前驱（跳过空格/制表）是句子分隔符；或</li>
     *   <li>前驱是分句级标点（冒号/逗号/分号/右括号/引号等，放宽吸收「如下：[1]」「（xx）[1]」）；或</li>
     *   <li>该组之后（跳过空格/制表）是换行或文本结尾。</li>
     * </ul>
     * 注意：前驱为字母/数字的句中括号（如 {@code arr[1]}）一律不视为标注。
     */
    private boolean isTrailingAnnotation(List<int[]> group, String raw) {
        int firstStart = group.get(0)[0];
        // 前驱非空字符
        int p = firstStart - 1;
        while (p >= 0 && (raw.charAt(p) == ' ' || raw.charAt(p) == '\t')) {
            p--;
        }
        if (p < 0 || isTerminator(raw.charAt(p))) {
            return true;
        }
        // 放宽：前驱是分句级标点时也视为句末标注（吸收冒号/括号后紧跟 [N] 的常见位置）
        if (isClauseBoundary(raw.charAt(p))) {
            return true;
        }
        // 组后是否行尾/结尾，或紧跟句末标点。
        // 模型经常把标注写在句号前（如「程序坐标错误[9]。」），与提示词要求的「标点之后」不符；
        // 这种位置仍能无歧义地归属到当前句，这里做容错，避免整轮溯源因位置问题全部丢失。
        int q = group.get(group.size() - 1)[1];
        while (q < raw.length() && (raw.charAt(q) == ' ' || raw.charAt(q) == '\t')) {
            q++;
        }
        return q >= raw.length() || raw.charAt(q) == '\n' || isTerminator(raw.charAt(q));
    }

    /** 编号 → 引用：越界返回 null（视为模型幻觉，info 日志供观测幻觉率）。 */
    private CitationRef mapToCitation(int num, List<KbDocumentResponse> uniqueDocuments) {
        if (num <= 0 || CollUtil.isEmpty(uniqueDocuments) || num > uniqueDocuments.size()) {
            log.info("[SentenceCite] 越界标注 [{}] 丢弃（共 {} 篇）", num, CollUtil.size(uniqueDocuments));
            return null;
        }
        KbDocumentResponse doc = uniqueDocuments.get(num - 1);
        String content = stripTitlePrefix(doc.getContent(), doc.getTitle());
        String quote = content != null && !content.isEmpty()
                ? content.substring(0, Math.min(QUOTE_MAX_CHARS, content.length()))
                : "";
        return new CitationRef(num,
                doc.getDocumentId() != null ? String.valueOf(doc.getDocumentId()) : "",
                StrUtil.blankToDefault(doc.getTitle(), ""),
                quote,
                doc.getPageNumber() != null ? doc.getPageNumber() : 0);
    }

    /** 找到标注组所归属句子的结尾 terminator 在 raw 中的下标；无前驱 terminator 时返回 -1（行尾情形）。 */
    private int findAnchorTerminator(String raw, int groupStart) {
        int p = groupStart - 1;
        while (p >= 0 && (raw.charAt(p) == ' ' || raw.charAt(p) == '\t')) {
            p--;
        }
        if (p >= 0 && isTerminator(raw.charAt(p))) {
            return p;
        }
        return -1;
    }

    /**
     * 依据「最终回答正文」产出句级引用列表（≤ MAX_SENTENCE_REFS 条）。
     *
     * <p>正文 = 清洗后正文剥掉 {@code <thinking>} 块后 trim，切句与偏移都在正文上计算。
     * 思考区内的标注组不会进入 {@code citesBySpanStart}，此处仍按正文区间做一次防御性过滤。</p>
     */
    private List<SentenceRef> buildSentenceRefs(String raw, String cleanContent, int[] rawToClean,
            boolean[] inThinking, int rawLen,
            Map<Integer, List<CitationRef>> citesBySpanStart,
            Map<Integer, Integer> anchorTermBySpanStart) {
        AnswerBody body = extractAnswerBody(cleanContent, rawToClean, inThinking, rawLen);
        if (body == null) {
            // 正文为空（只有思考、或未闭合 thinking）：不产任何引用
            return List.of();
        }
        // 先按正文的句子分隔符切句：sentence[k] 的正文区间 [start,end]
        List<int[]> sentences = splitSentences(body.text);
        if (sentences.isEmpty()) {
            return List.of();
        }
        int limit = Math.min(MAX_SENTENCE_REFS, Math.max(citesBySpanStart.size(), 1));

        // 每组标注 → 锚点在正文中的偏移
        List<Integer[]> anchors = new ArrayList<>(); // [bodyAnchor, spanStart]
        for (Map.Entry<Integer, List<CitationRef>> e : citesBySpanStart.entrySet()) {
            int spanStart = e.getKey();
            int bodyAnchor = resolveBodyAnchor(raw, rawToClean, inThinking, rawLen, body, spanStart,
                    anchorTermBySpanStart.getOrDefault(spanStart, -1));
            if (bodyAnchor < 0) {
                continue;
            }
            anchors.add(new Integer[]{bodyAnchor, spanStart});
        }
        anchors.sort(Comparator.comparingInt(a -> a[0]));

        // 合并同一句的多组标注
        Map<Integer, List<CitationRef>> citesBySentenceEnd = new LinkedHashMap<>();
        for (Integer[] a : anchors) {
            int sentenceEnd = findSentenceEndForAnchor(sentences, a[0]);
            if (sentenceEnd < 0) {
                continue;
            }
            citesBySentenceEnd.computeIfAbsent(sentenceEnd, k -> new ArrayList<>())
                    .addAll(citesBySpanStart.get(a[1]));
        }

        List<SentenceRef> refs = new ArrayList<>();
        for (Map.Entry<Integer, List<CitationRef>> e : citesBySentenceEnd.entrySet()) {
            if (refs.size() >= limit) {
                // 超上限截断：超出句的标注仍已从正文剔除但不落引用——上限与 TEXT 列容量绑定（≤20 条/消息，
                // 见设计文档「已决策」），此日志用于观测截断频率，持续出现需评估迁移 MEDIUMTEXT。
                log.info("[SentenceCite] 句级引用命中 {} 句，超上限 {} 条，其余已截断（标注已从正文剔除）",
                        citesBySentenceEnd.size(), limit);
                break;
            }
            // 注意：e.getKey() 是句子下标（findSentenceEndForAnchor 返回），需回查该句的 [起始, 结束] 字符区间
            int[] seg = sentences.get(e.getKey());
            int start = seg[0];
            int end = seg[1];
            // 句尾空白（连续换行等）不进入 sentenceText：前端会 trim，带尾随换行会破坏精确匹配
            while (end >= start && Character.isWhitespace(body.text.charAt(end))) {
                end--;
            }
            if (end < start) {
                continue; // 纯空白句子（连续换行）不产引用
            }
            String sentenceText = body.text.substring(start, end + 1);
            // 契约自检：sentenceText 必须正好是正文在 [start,end] 的切片，否则丢弃（宁缺勿错位）
            if (!body.text.startsWith(sentenceText, start)) {
                continue;
            }
            refs.add(new SentenceRef(sentenceText, start, end, dedupeCitations(e.getValue())));
        }
        refs.sort(Comparator.comparingInt(SentenceRef::getStartOffset));
        return mergeAdjacentSameSource(refs, body.text);
    }

    /**
     * 最终回答正文及其到 cleanContent 的下标映射。
     *
     * <p>正文 = cleanContent 去掉 {@code <thinking>} 区（对应 raw 中被掩码的字符）后 trim。
     * {@code cleanToBody[ci]} 给出 cleanContent 下标 ci 在正文中的下标；不在正文内（思考区、
     * 被 trim 的首尾空白）为 -1。</p>
     */
    private static final class AnswerBody {
        /** 正文文本（已 trim） */
        private final String text;
        /** cleanContent 下标 → 正文下标 */
        private final int[] cleanToBody;

        private AnswerBody(String text, int[] cleanToBody) {
            this.text = text;
            this.cleanToBody = cleanToBody;
        }
    }

    /** 从清洗后正文中截出「最终回答正文」，并建立 cleanContent → 正文的下标映射。 */
    private AnswerBody extractAnswerBody(String cleanContent, int[] rawToClean, boolean[] inThinking, int rawLen) {
        int cleanLen = cleanContent.length();
        int[] cleanToBody = new int[cleanLen];
        java.util.Arrays.fill(cleanToBody, -1);
        StringBuilder sb = new StringBuilder(cleanLen);
        // raw 下标递增时 clean 下标单调递增，按 raw 顺序追加即为正文顺序
        for (int i = 0; i < rawLen; i++) {
            if (inThinking[i]) {
                continue;
            }
            int ci = rawToClean[i];
            if (ci < 0) {
                continue;
            }
            cleanToBody[ci] = sb.length();
            sb.append(cleanContent.charAt(ci));
        }
        if (sb.length() == 0) {
            return null;
        }
        int first = 0;
        int last = sb.length() - 1;
        // 用 Character.isWhitespace 而非 String.trim()：与前端 JS trim 的口径更接近（含全角空格）
        while (first <= last && Character.isWhitespace(sb.charAt(first))) {
            first++;
        }
        while (last >= first && Character.isWhitespace(sb.charAt(last))) {
            last--;
        }
        if (first > last) {
            return null;
        }
        if (first > 0) {
            for (int ci = 0; ci < cleanLen; ci++) {
                if (cleanToBody[ci] >= 0) {
                    cleanToBody[ci] -= first;
                }
            }
        }
        return new AnswerBody(sb.substring(first, last + 1), cleanToBody);
    }

    /**
     * 把标注组映射到正文内的锚点下标。
     *
     * <p>优先取标注前的句末标点（兼容「结论[1]。」的位置容错），其次取标注前最后一个正文可见字符；
     * 若锚点落在思考区/已被剔除的区间（如标注位于正文开头），改取标注之后第一个正文字符。
     * 正文为空或完全找不到锚点时返回 -1。</p>
     */
    private int resolveBodyAnchor(String raw, int[] rawToClean, boolean[] inThinking, int rawLen,
            AnswerBody body, int spanStart, int termRaw) {
        int cleanAnchor = -1;
        if (termRaw >= 0 && rawToClean[termRaw] >= 0) {
            cleanAnchor = rawToClean[termRaw];
        } else {
            int p = spanStart - 1;
            while (p >= 0 && (raw.charAt(p) == ' ' || raw.charAt(p) == '\t')) {
                p--;
            }
            if (p >= 0 && rawToClean[p] >= 0) {
                cleanAnchor = rawToClean[p];
            }
        }
        if (cleanAnchor >= 0 && cleanAnchor < body.cleanToBody.length) {
            int bi = body.cleanToBody[cleanAnchor];
            if (bi >= 0 && bi < body.text.length()) {
                return bi;
            }
        }
        // 兜底：标注位于正文开头（或锚点落在思考区），取其后第一个正文字符
        for (int q = spanStart; q < rawLen; q++) {
            if (inThinking[q]) {
                continue;
            }
            int ci = rawToClean[q];
            if (ci < 0 || ci >= body.cleanToBody.length) {
                continue;
            }
            int bi = body.cleanToBody[ci];
            if (bi >= 0 && bi < body.text.length()) {
                return bi;
            }
        }
        return -1;
    }

    /** 引用去重：同一句内重复标注（如 [1][1]、两组标注落到同一句）只保留一条。 */
    private List<CitationRef> dedupeCitations(List<CitationRef> citations) {
        if (CollUtil.isEmpty(citations) || citations.size() == 1) {
            return citations;
        }
        Map<String, CitationRef> unique = new LinkedHashMap<>();
        for (CitationRef citation : citations) {
            if (citation != null) {
                unique.putIfAbsent(citationKey(citation), citation);
            }
        }
        return new ArrayList<>(unique.values());
    }

    /** 去重键：documentId + pageNumber + quote（与前端建议口径一致）。 */
    private String citationKey(CitationRef citation) {
        return StrUtil.nullToEmpty(citation.getDocumentId()) + '\u0001'
                + citation.getPageNumber() + '\u0001' + StrUtil.nullToEmpty(citation.getQuote());
    }

    /**
     * 合并「连续引用同一组文档」的相邻句子。
     *
     * <p>前端为每条 SentenceRef 渲染一张「原文」卡片，而 quote 是文档级摘录（同一文档的每条引用内容完全相同），
     * 逐句各生成一条会在列表类回答中出现成排的重复卡片。合并条件（需同时满足）：</p>
     * <ul>
     *   <li>两条的引用文档集合相同（与标注顺序无关，如 [1][2] 与 [2][1] 视为同源）；</li>
     *   <li>两句之间只隔空白（换行、列表项之间的空行等）。中间夹有无引用正文时保持分开，
     *       否则卡片会被推到远处、与其支撑的句子脱节。</li>
     * </ul>
     * 合并后 {@code startOffset} 取前者、{@code endOffset} 取后者；{@code sentenceText} 按最终回答正文
     * 重新截取——不能用两段 sentenceText 拼接，前端依赖它在正文中精确反查定位。
     */
    private List<SentenceRef> mergeAdjacentSameSource(List<SentenceRef> refs, String bodyText) {
        if (refs.size() < 2) {
            return refs;
        }
        List<SentenceRef> merged = new ArrayList<>(refs.size());
        SentenceRef current = null;
        String currentSignature = null;
        int mergedTimes = 0;
        for (SentenceRef ref : refs) {
            String signature = citationSignature(ref.getCitations());
            if (current != null && signature != null && signature.equals(currentSignature)
                    && isBlankBetween(bodyText, current.getEndOffset(), ref.getStartOffset())) {
                current.setEndOffset(ref.getEndOffset());
                current.setSentenceText(bodyText.substring(current.getStartOffset(), current.getEndOffset() + 1));
                mergedTimes++;
                continue;
            }
            current = ref;
            currentSignature = signature;
            merged.add(current);
        }
        if (mergedTimes > 0) {
            log.info("[SentenceCite] 相邻同源引用合并 {} 处（{} 条 → {} 条）",
                    mergedTimes, refs.size(), merged.size());
        }
        return merged;
    }

    /** 区间 {@code [prevEnd+1, nextStart)} 是否只含空白（不含正文）；区间重叠等异常情况返回 false。 */
    private boolean isBlankBetween(String content, int prevEnd, int nextStart) {
        if (nextStart < prevEnd + 1) {
            return false;
        }
        for (int i = prevEnd + 1; i < nextStart; i++) {
            if (!Character.isWhitespace(content.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** 引用签名：文档 id 集合（缺 id 时退回编号），与标注顺序无关；无法比较时返回 null（不合并）。 */
    private String citationSignature(List<CitationRef> citations) {
        if (CollUtil.isEmpty(citations)) {
            return null;
        }
        List<String> keys = new ArrayList<>(citations.size());
        for (CitationRef citation : citations) {
            if (citation != null) {
                keys.add(StrUtil.isNotBlank(citation.getDocumentId())
                        ? citation.getDocumentId()
                        : "#" + citation.getDocIndex());
            }
        }
        if (keys.isEmpty()) {
            return null;
        }
        keys.sort(Comparator.naturalOrder());
        return String.join("|", keys);
    }

    /** 按句子分隔符把 cleanContent 切分：返回第 k 句（以各 terminator 结尾）的 [start,end]。 */
    private List<int[]> splitSentences(String content) {
        List<int[]> sentences = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < content.length(); i++) {
            if (isTerminator(content.charAt(i))) {
                sentences.add(new int[]{start, i});
                start = i + 1;
            }
        }
        // 末尾无 terminator 的尾巴
        if (start < content.length()) {
            sentences.add(new int[]{start, content.length() - 1});
        }
        return sentences;
    }

    /** 找锚点（terminator 在 clean 中的位置）所属的句子下标；找不到返回 -1。 */
    private int findSentenceEndForAnchor(List<int[]> sentences, int cleanAnchor) {
        for (int idx = 0; idx < sentences.size(); idx++) {
            int[] s = sentences.get(idx);
            if (cleanAnchor >= s[0] && cleanAnchor <= s[1]) {
                return idx;
            }
        }
        return -1;
    }

    private boolean isTerminator(char c) {
        return TERMINATORS.indexOf(c) >= 0;
    }

    /** 是否为分句级标点（用于放宽句末标注判定，避免把 arr[1] 这类前驱为字母/数字的句中括号误判为标注）。 */
    private boolean isClauseBoundary(char c) {
        return CLAUSE_BOUNDARY.indexOf(c) >= 0;
    }

    /** 去掉检索正文拼接的「标题：…\n」前缀（与 AiChatServiceImpl/TaskOrchestrator 同款私有副本）。 */
    private String stripTitlePrefix(String content, String title) {
        if (content == null || StrUtil.isBlank(title)) {
            return content;
        }
        String prefix = "标题：" + title + "\n";
        return content.startsWith(prefix) ? content.substring(prefix.length()) : content;
    }
}
