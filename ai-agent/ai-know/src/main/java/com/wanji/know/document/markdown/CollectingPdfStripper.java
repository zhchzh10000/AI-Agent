package com.wanji.know.document.markdown;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 自定义 PDFTextStripper：通过覆盖 {@code writeString(text, positions)}
 * 拦截 PDFBox 已经按 Y 坐标分好行的文本，从 TextPosition 提取字体元数据，
 * 最后由 {@code buildMarkdown()} 统一格式化为 Markdown。
 *
 * <p><b>核心设计：</b>不覆盖 {@code processTextPosition} ——
 * 让父类完整执行行检测逻辑（基于 Y 坐标变化），
 * 只在 {@code writeString / writeLineSeparator} 出口拦截结果。
 * 如果覆盖 {@code processTextPosition} 且不调用 super，
 * 父类将无法检测换行，所有文本合并为一个 blob。</p>
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl.CollectingPDFStripper 移植为独立顶级类。
 * 图片合并逻辑（{@link #mergeImagesByPosition}）在本场景置为空实现——附件解析不上传图片到对象存储，
 * 图片走 Vision OCR 由 {@link MarkdownPdfParser} 在扫描页路径处理。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Slf4j
public class CollectingPdfStripper extends PDFTextStripper {

    private final List<PdfLine> lines = new ArrayList<>();
    /** 连续 writeLineSeparator 计数 → 段落间隔 */
    private int consecutiveSeparators = 0;
    /** 上一行（已 flush 的行）的 Y 坐标，用于段落间距检测 */
    private float prevLineY = Float.NaN;
    /** 行间距的指数移动平均 */
    private float runningLineGap = 0;
    /** 各页图片的位置信息，本场景始终为空（不上传图片），保留签名供后续预留 */
    private Map<Integer, List<ImagePlacement>> pageImages;

    // ── 当前行累积器（PDFBox writeString 是逐词调用的，需要累积完整行后再做列检测） ──
    private final StringBuilder curText = new StringBuilder();
    private final List<TextPosition> curPositions = new ArrayList<>();
    private float curMaxFontSize = 0;
    private boolean curIsBold = false;
    private boolean curIsMono = false;
    private float curY = Float.NaN;

    public CollectingPdfStripper() throws IOException {
        super();
        setSortByPosition(true);
        setAddMoreFormatting(false);
        setSuppressDuplicateOverlappingText(true);
    }

    public void setImagePlacements(Map<Integer, List<ImagePlacement>> pageImages) {
        this.pageImages = pageImages;
    }

    /**
     * PDFBox 对同一行内的每个「词」（由空格/大间隙分隔的连续文本）调用一次此方法。
     * 我们不直接生成 PdfLine —— 先累积文本和 TextPosition，
     * 等 writeLineSeparator() 通知行结束时再 flush，这样才能在完整行的基础上做列检测。
     */
    @Override
    protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
        String cleaned = text.stripTrailing();
        if (cleaned.isEmpty()) return;

        // 防御：如果 Y 坐标明显变化（> 2pt），说明 PDFBox 未插入 writeLineSeparator 就开始了新行
        float maxY = Float.NaN;
        for (TextPosition tp : textPositions) {
            float y = tp.getYDirAdj();
            if (Float.isNaN(maxY) || y > maxY) maxY = y;
        }
        if (!Float.isNaN(curY) && !Float.isNaN(maxY) && Math.abs(maxY - curY) > 2f) {
            flushCurrentLine();
        }

        // 累积文本（词间加空格）
        if (curText.length() > 0) curText.append(' ');
        curText.append(cleaned);
        curPositions.addAll(textPositions);

        // 累积字体元数据
        for (TextPosition tp : textPositions) {
            float fs = tp.getFontSizeInPt();
            if (fs > curMaxFontSize) curMaxFontSize = fs;
            float y = tp.getYDirAdj();
            if (Float.isNaN(curY) || y > curY) curY = y;
            if (tp.getFont() != null) {
                String fn = tp.getFont().getName().toLowerCase();
                if (fn.contains("bold") || fn.contains("semibold")
                        || fn.contains("heavy") || fn.contains("black")) {
                    curIsBold = true;
                }
                if (isMonospacePdfFont(fn)) {
                    curIsMono = true;
                }
            }
        }
    }

    /**
     * 基于 TextPosition 的 X 坐标检测表格列。
     * 如果在同一行中检测到多个明显的水平间隙（> 12pt），
     * 则判定为表格行，拆分出各列文本。
     */
    private void detectTableColumns(PdfLine line, List<TextPosition> positions) {
        if (positions.size() < 3) return; // 太少片段，不足以形成表格

        // 按 X 坐标排序
        List<TextPosition> sorted = new ArrayList<>(positions);
        sorted.sort(Comparator.comparingDouble(TextPosition::getXDirAdj));

        // 始终存储原始排序后的位置数据，供后续 deteTableGroups 做模板列重分配
        line.posXs = new float[sorted.size()];
        line.posTexts = new String[sorted.size()];
        for (int i = 0; i < sorted.size(); i++) {
            line.posXs[i] = sorted.get(i).getXDirAdj();
            line.posTexts[i] = sorted.get(i).getUnicode();
        }

        // 第一遍：找出列间隙（X 间距 > 12pt 的位置）
        List<Integer> gapBefore = new ArrayList<>();
        float prevEndX = -Float.MAX_VALUE;
        for (int i = 0; i < sorted.size(); i++) {
            TextPosition tp = sorted.get(i);
            float x = tp.getXDirAdj();
            if (i > 0 && prevEndX > 0 && x - prevEndX > 12f) {
                gapBefore.add(i);
            }
            prevEndX = Math.max(prevEndX, x + tp.getWidthDirAdj());
        }

        // 需要至少 1 个间隙 → 至少 2 列
        if (gapBefore.isEmpty()) return;

        // 第二遍：提取各列文本
        int colCount = gapBefore.size() + 1;
        StringBuilder[] colTexts = new StringBuilder[colCount];
        float[] colX = new float[colCount];
        Arrays.setAll(colTexts, i -> new StringBuilder());

        int col = 0;
        for (int i = 0; i < sorted.size(); i++) {
            while (col < gapBefore.size() && i == gapBefore.get(col)) {
                col++;
            }
            if (colTexts[col].length() == 0) {
                colX[col] = sorted.get(i).getXDirAdj();
            }
            colTexts[col].append(sorted.get(i).getUnicode());
        }

        // 清洗各列文本
        String[] cols = new String[colCount];
        for (int c = 0; c < colCount; c++) {
            cols[c] = colTexts[c].toString().strip();
        }

        line.columns = cols;
        line.columnX = colX;
    }

    /**
     * 检查上一个非空行是否以中文句子结束标点结尾（。！？）
     */
    private boolean prevLineEndsWithSentencePunct() {
        for (int i = lines.size() - 1; i >= 0; i--) {
            String t = lines.get(i).text;
            if (t.isEmpty() || t.startsWith("__PAGE_BREAK__")) continue;
            return t.matches(".*[。！？]$");
        }
        return false;
    }

    /**
     * 检查当前行是否看起来像是一个新章节的开始。
     * 中文 PDF 中常见的新段落/新小节开头标记。
     */
    private boolean looksLikeSectionStart(String text) {
        if (text == null || text.isEmpty()) return false;
        // 中文编号：一、二、三...
        if (text.matches("^[一二三四五六七八九十]+[、，\\s].*")) return true;
        // 数字编号：1. 2. 3. 或 1、2、3、
        if (text.matches("^\\d+[.、)]\\s.*")) return true;
        // 常见新章节关键词
        if (text.matches("^(推荐|使用|示例|注意|提示|说明|总结|总之|因此|所以|另外|此外|同时|然而|但是|首先|其次|最后|然后|接着|接下来|配置|方案|步骤|问题|优势|特点|定义|背景|目标|需求|实现|测试|部署|运维|监控|参考).*")) return true;
        return false;
    }

    /**
     * 检查前一行是否是一个「短独立行」（≤ 15 字符 + 以。！？结尾）。
     * 这类行通常是迷你标题或独立陈述，后面应该接新段落。
     * 例如：「用工具在线建索引。」、「配置变更。」、「前言」
     */
    private boolean isPrevLineShortStandalone() {
        PdfLine prev = null;
        for (int i = lines.size() - 1; i >= 0; i--) {
            String t = lines.get(i).text;
            if (t.isEmpty() || t.startsWith("__PAGE_BREAK__")) continue;
            prev = lines.get(i);
            break;
        }
        if (prev == null) return false;
        String t = prev.text.strip();
        // 短行（≤ 15 字符）且以句子结束标点结尾 → 独立行
        if (t.length() <= 15 && t.matches(".*[。！？]$")) {
            return true;
        }
        // 短行（≤ 10 字符）即使没有标点也可能是独立行
        // （如 PDF 中因截断导致后面无标点，但内容本身是独立陈述）
        if (t.length() <= 10 && (t.matches(".*[。！？]$") || t.endsWith("）"))) {
            return true;
        }
        return false;
    }

    /**
     * PDFBox 每行结束后调用。
     * 先 flush 累积的当前行，再递增分隔计数。
     */
    @Override
    protected void writeLineSeparator() throws IOException {
        flushCurrentLine();
        consecutiveSeparators++;
    }

    /**
     * 将当前累积行（跨多个 writeString 调用的所有词 + TextPosition） flush 为一条 PdfLine。
     * 此时 curPositions 包含完整行所有字符位置 → 列检测能正确工作。
     */
    private void flushCurrentLine() {
        if (curText.length() == 0) return;

        String text = curText.toString();
        float lineY = curY;

        // ── 段落边界检测（逻辑与旧 writeString 相同，只是作用在累积完成的整行上） ──
        boolean isParagraphBreak = false;

        // 方法 A: Y 间距检测
        if (!Float.isNaN(prevLineY) && !Float.isNaN(lineY)) {
            float gap = lineY - prevLineY;
            if (gap > 0 && runningLineGap > 0) {
                if (gap > runningLineGap * 1.8f) {
                    isParagraphBreak = true;
                } else if (gap > runningLineGap * 1.25f && prevLineEndsWithSentencePunct()) {
                    isParagraphBreak = true;
                }
            }
            if (gap > 0 && runningLineGap > 0 && gap <= runningLineGap * 1.5f) {
                runningLineGap = runningLineGap * 0.7f + gap * 0.3f;
            } else if (gap > 0 && runningLineGap == 0) {
                runningLineGap = gap;
            }
        }
        prevLineY = lineY;

        // 方法 B: 文本特征检测
        if (!isParagraphBreak && prevLineEndsWithSentencePunct()) {
            String ct = text.strip();
            if (ct.length() <= 15 && !ct.matches("^[\\d•\\-].*")) {
                isParagraphBreak = true;
            } else if (looksLikeSectionStart(ct)) {
                isParagraphBreak = true;
            }
        }

        // 方法 C: 前一行是短独立行
        if (!isParagraphBreak && isPrevLineShortStandalone()) {
            isParagraphBreak = true;
        }

        // 连续空行 / 段落分隔 → 插入空行
        if ((consecutiveSeparators >= 2 || isParagraphBreak) && !lines.isEmpty()) {
            lines.add(new PdfLine("", 0, false, false));
        }
        consecutiveSeparators = 0;

        // 列检测：curPositions 包含整行所有字符 → 能跨列间隙检测
        PdfLine pdfLine = new PdfLine(text, curMaxFontSize, curIsBold, curIsMono, lineY);
        detectTableColumns(pdfLine, curPositions);
        lines.add(pdfLine);

        // 重置当前行累积器
        curText.setLength(0);
        curPositions.clear();
        curMaxFontSize = 0;
        curIsBold = false;
        curIsMono = false;
        curY = Float.NaN;
    }

    /**
     * PDFBox 每页结束后调用。
     * Flush 当前行 → 插入页面边界标记 → 重置 Y 追踪。
     */
    @Override
    protected void writePageEnd() throws IOException {
        super.writePageEnd();
        flushCurrentLine();
        int pageNum = getCurrentPageNo();
        lines.add(new PdfLine("__PAGE_BREAK__" + pageNum, 0, false, false));
        prevLineY = Float.NaN;
        runningLineGap = 0;
    }

    /**
     * 提取并构建 Markdown。调用前需先用 {@link #writeText} 填充 lines，
     * 或由外部直接调用 {@link #getText(PDDocument)}。
     */
    public String getText(PDDocument doc) throws IOException {
        lines.clear();
        consecutiveSeparators = 0;
        curText.setLength(0);
        curPositions.clear();
        curMaxFontSize = 0;
        curIsBold = false;
        curIsMono = false;
        curY = Float.NaN;

        // 使用父类的完整管道（含 processTextPosition 行检测）
        try (StringWriter sw = new StringWriter()) {
            writeText(doc, sw);
        }

        if (lines.isEmpty()) return "";

        // 始终合并页面边界：有图片时按 Y 穿插入 ![](url)，无图片时至少清理 __PAGE_BREAK__ 标记
        mergeImagesByPosition();

        // 基于收集到的行和字体元数据构建 Markdown
        return buildMarkdown();
    }

    /**
     * 将各页图片按 Y 坐标插入到对应页面的文本行之间。
     *
     * <p>本场景附件解析不上传图片到对象存储，{@link #pageImages} 始终为空，
     * 此方法仅清理 {@code __PAGE_BREAK__} 标记。保留方法签名与逻辑，为后续接入对象存储预留。</p>
     */
    private void mergeImagesByPosition() {
        List<PdfLine> merged = new ArrayList<>();
        int currentPage = -1;
        int pageStart = 0;

        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).text.startsWith("__PAGE_BREAK__")) {
                // 合并当前页的文本和图片
                mergePageLines(currentPage + 1, pageStart, i, merged);
                currentPage++;
                pageStart = i + 1; // 跳过 PAGE_BREAK 标记
            }
        }
        // 最后一页
        if (pageStart < lines.size()) {
            mergePageLines(currentPage + 1, pageStart, lines.size(), merged);
        }

        lines.clear();
        lines.addAll(merged);
    }

    /**
     * 将单页的文本行与图片按 Y 坐标合并。
     */
    private void mergePageLines(int pageNum, int fromIdx, int toIdx, List<PdfLine> output) {
        List<ImagePlacement> images = (pageImages != null) ? pageImages.get(pageNum) : null;

        if (images == null || images.isEmpty()) {
            // 无图片：不再丢弃页边界，而是保留为可见的【第N页】标记，
            // 使长附件正文/后续切片具备页级结构感知（附件场景 pageImages 恒空，走此分支）。
            if (fromIdx < toIdx) { // 该页确有内容
                // pageNum 是 0 基索引（与 pageImages 的 key 一致），用户视角补 1 展示
                output.add(new PdfLine("【第" + (pageNum + 1) + "页】", 0, false, false));
                output.add(new PdfLine("", 0, false, false));
            }
            for (int i = fromIdx; i < toIdx; i++) {
                output.add(lines.get(i));
            }
            return;
        }

        // 图片已按 Y 排序（在 extractAndUploadImages 中）
        int imgIdx = 0;
        for (int i = fromIdx; i < toIdx; i++) {
            PdfLine line = lines.get(i);

            // 将 Y 坐标 ≤ 当前文本行的图片全部插入
            while (imgIdx < images.size()
                    && !Float.isNaN(line.y)
                    && images.get(imgIdx).y <= line.y) {
                ImagePlacement img = images.get(imgIdx);
                output.add(new PdfLine("![](" + img.url + ")", 0, false, false));
                output.add(new PdfLine("", 0, false, false)); // 图片后加空行分隔
                imgIdx++;
            }

            output.add(line);
        }

        // 剩余图片（Y 坐标在页面所有文本之后）
        while (imgIdx < images.size()) {
            ImagePlacement img = images.get(imgIdx);
            output.add(new PdfLine("![](" + img.url + ")", 0, false, false));
            output.add(new PdfLine("", 0, false, false));
            imgIdx++;
        }
    }

    /**
     * 预处理整个 lines 列表：
     * 1. 将 PDFBox 拼合的多个列表项拆分为独立行
     * 2. 将 • 转换为 "- "（标准 markdown 列表语法）
     *
     * <p>必须在 buildMarkdown 的代码检测 / 格式化之前执行，
     * 确保拆分后的行作为独立单元参与后续处理。</p>
     */
    private void normalizeBulletLists() {
        List<PdfLine> normalized = new ArrayList<>();
        for (PdfLine line : lines) {
            if (line.text.isEmpty()) {
                normalized.add(line);
                continue;
            }

            // 按 • 拆分（前面至少有 1 个非 • 字符时才拆，避免开头 • 产生空串）
            String[] parts = line.text.split("(?<=[^•])(?=•)");
            if (parts.length <= 1) {
                // 无合并项：直接转换 • → -
                normalized.add(convertBullet(line));
            } else {
                for (String part : parts) {
                    String trimmed = part.strip();
                    if (!trimmed.isEmpty()) {
                        normalized.add(convertBullet(
                                new PdfLine(trimmed, line.fontSize, line.isBold, false)));
                    }
                }
            }
        }
        lines.clear();
        lines.addAll(normalized);
    }

    /** 将 • 开头的行转换为 "- " 开头的标准 markdown 列表项 */
    private static PdfLine convertBullet(PdfLine line) {
        String t = line.text;
        if (t.startsWith("• ") || t.startsWith("•\t")) {
            return new PdfLine("- " + t.substring(2), line.fontSize, line.isBold, false);
        } else if (t.startsWith("•")) {
            return new PdfLine("- " + t.substring(1).stripLeading(), line.fontSize, line.isBold, false);
        }
        return line;
    }

    /**
     * 基于收集到的行信息字体元数据构建格式化的 Markdown
     */
    private String buildMarkdown() {
        // Step 0: 预处理 —— 拆分 PDFBox 合并的列表项，转换 • → - markdown 列表语法
        normalizeBulletLists();

        float baseFontSize = computeBaseFontSize();

        // Step 1: 预计算每行的代码标识
        boolean[] isCodeLine = new boolean[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            PdfLine line = lines.get(i);
            if (!line.text.isEmpty()) {
                isCodeLine[i] = line.isMono || looksLikeCodeLine(line.text);
            }
        }

        // Step 1.5: 填补代码段之间的 ≤1 行间隙
        fillCodeSegmentGaps(isCodeLine);

        // Step 2: 合并连续代码行为代码块（至少 2 行才成块）
        boolean[] inCodeBlock = new boolean[lines.size()];
        int i = 0;
        while (i < isCodeLine.length) {
            if (isCodeLine[i]) {
                // 找到连续代码段的起止
                int start = i;
                while (i < isCodeLine.length && isCodeLine[i]) i++;
                int end = i;
                // 至少 2 行连续代码行 → 标记为代码块
                if (end - start >= 2) {
                    for (int j = start; j < end; j++) {
                        inCodeBlock[j] = true;
                    }
                }
            } else {
                i++;
            }
        }

        // Step 2.5: 将强代码特征的孤立单行也提升为代码块
        // （如单行 SQL: "ALTER TABLE ... ;"）
        for (i = 0; i < lines.size(); i++) {
            if (isCodeLine[i] && !inCodeBlock[i]
                    && isStrongIsolatedCodeLine(lines.get(i).text)) {
                inCodeBlock[i] = true;
            }
        }

        // Step 2.6: 检测并格式化表格
        // key=起始行索引, value=预格式化的 Markdown 表格文本
        Map<Integer, String> tableBlocks = detectTableGroups();

        // Step 3: 构建 Markdown 输出
        StringBuilder md = new StringBuilder();
        boolean opened = false;
        boolean prevWasBullet = false; // 上一个非空行是否为列表项（- 开头）
        int tableSkipUntil = -1;       // 跳过表格行（已预格式化）

        for (i = 0; i < lines.size(); i++) {
            // 表格块：输出预格式化的 Markdown 表格，跳过原始行
            if (tableBlocks.containsKey(i)) {
                if (opened) { md.append("```\n"); opened = false; }
                md.append('\n').append(tableBlocks.get(i)).append('\n');
                // 跳到表格结束后的下一行
                while (i + 1 < lines.size() && lines.get(i + 1).columns != null) {
                    i++;
                }
                prevWasBullet = false;
                continue;
            }

            PdfLine line = lines.get(i);

            // 空行处理：代码块内的空行保留在 fence 内，块外的空行关闭 fence
            if (line.text.isEmpty()) {
                if (inCodeBlock[i]) {
                    // 代码块内的空白行 → 输出空行保持代码间距，不关闭代码块
                    md.append('\n');
                    continue;
                }
                if (opened) {
                    md.append("```\n");
                    opened = false;
                }
                md.append('\n');
                prevWasBullet = false;
                continue;
            }

            // 代码块输出
            if (inCodeBlock[i]) {
                // 跳过代码块内的独立语言标签行（"java", "text" 等）
                if (isLangLabelWord(line.text)) continue;

                if (!opened) {
                    String lang = guessCodeLanguage(inCodeBlock, i);
                    md.append("\n```").append(lang).append('\n');
                    opened = true;
                }
                md.append(line.text).append('\n');
                continue;
            } else if (opened) {
                md.append("```\n");
                opened = false;
            }

            // 非代码行：检查是否为代码块前的独立语言标签（如 "JAVA", "XML"）
            // 如果是，跳过该行（语言标签已整合到 fence 中）
            if (isStandaloneLangLabel(line.text, i, inCodeBlock)) {
                continue;
            }

            // 标题检测：跳过纯符号行（中文标题可能只有 2-4 字）
            int headingLevel = 0;
            if (line.text.length() >= 2 && !line.text.matches("^[\\d•\\-+\\s]+$")) {
                headingLevel = computeHeadingLevel(line.fontSize, baseFontSize, line.isBold);
            }
            // 同字号加粗标题（level 6）：仅适用于短行（≤ 20 字符）
            // 长行加粗更可能是强调文字（如标语），不是标题
            if (headingLevel == 6 && line.text.length() > 20) {
                headingLevel = 0;
            }
            if (headingLevel > 0) {
                md.append("#".repeat(headingLevel)).append(' ');
            }

            // 行内样式
            String formatted = line.text;
            if (line.isBold && headingLevel == 0) {
                formatted = "**" + formatted + "**";
            }

            // 列表项 → 非列表项转换：需要空行分隔，否则 markdown 会将后续内容吸收进列表
            boolean isBullet = formatted.startsWith("- ");
            if (prevWasBullet && !isBullet && headingLevel == 0) {
                md.append('\n');
            }

            md.append(formatted).append('\n');
            prevWasBullet = (headingLevel == 0 && isBullet);
        }

        if (opened) {
            md.append("```\n");
        }

        return MarkdownCleaner.clean(md.toString());
    }

    /**
     * 扫描所有行，检测连续表格行组（列数相同、列 X 坐标对齐），
     * 并预格式化为 Markdown 表格。
     *
     * @return 起始行索引 → 预格式化的 Markdown 表格文本
     */
    private Map<Integer, String> detectTableGroups() {
        Map<Integer, String> result = new LinkedHashMap<>();

        for (int i = 0; i < lines.size(); i++) {
            PdfLine line = lines.get(i);
            if (line.columns == null || line.columns.length < 2) continue;
            float[] templateColX = line.columnX; // 第一行的列 X 位置作为模板

            // 找到连续表格行的结尾
            int start = i;
            int end = i + 1;
            while (end < lines.size()) {
                PdfLine nextLine = lines.get(end);

                // 尝试①：直接匹配（列数相同 + X 对齐）
                if (nextLine.columns != null
                        && nextLine.columns.length == line.columns.length
                        && columnsAligned(line.columns, line.columnX,
                                          nextLine.columns, nextLine.columnX)) {
                    end++;
                    continue;
                }

                // 尝试②：模板重分配 —— 处理单元格内有逗号/分号等
                // 产生小间隙误判为列边界、或空单元格导致列数不一致的行
                if (nextLine.posXs != null && nextLine.posTexts != null && templateColX != null) {
                    applyColumnTemplate(nextLine, templateColX);
                    if (nextLine.columns != null
                            && nextLine.columns.length == line.columns.length
                            && columnsAligned(line.columns, line.columnX,
                                              nextLine.columns, nextLine.columnX)) {
                        end++;
                        continue;
                    }
                }

                break;
            }

            int rowCount = end - start;
            if (rowCount < 2) { i = end - 1; continue; } // 单行不算表格

            // 确保所有行使用相同的列模板（第一行的 columnX）
            for (int r = start; r < end; r++) {
                PdfLine row = lines.get(r);
                if (row.columnX != templateColX) {
                    row.columnX = templateColX;
                }
            }

            // 格式化为 Markdown 表格
            StringBuilder table = new StringBuilder();

            for (int r = start; r < end; r++) {
                PdfLine row = lines.get(r);
                table.append("|");
                for (String col : row.columns) {
                    table.append(' ').append(col.isEmpty() ? " " : col).append(" |");
                }
                table.append('\n');

                // 表头后添加分隔行
                if (r == start) {
                    table.append("|");
                    for (int c = 0; c < row.columns.length; c++) {
                        table.append(" --- |");
                    }
                    table.append('\n');
                }
            }

            result.put(start, table.toString());
            i = end - 1; // 跳到表格组末尾
        }

        return result;
    }

    /**
     * 使用第一行的列 X 坐标模板，将本行的原始 TextPosition 重新分配到各列。
     * 用于修复以下场景：
     * <ul>
     *   <li>单元格内逗号 (，) 产生的微小间隙被误判为列边界</li>
     *   <li>空单元格导致行内缺少该 X 坐标的文本片段 → 列数偏少</li>
     * </ul>
     * <p>算法：将各 TextPosition 的 X 坐标与模板列中心比较，
     * 分配到最近的列。空列自然产生空字符串。</p>
     */
    private void applyColumnTemplate(PdfLine line, float[] templateColX) {
        if (line.posXs == null || line.posTexts == null || templateColX == null) return;
        if (templateColX.length < 2) return;

        // 计算列边界中点（用于将 TextPosition 分配到最近的列）
        float[] midpoints = new float[templateColX.length - 1];
        for (int i = 0; i < templateColX.length - 1; i++) {
            midpoints[i] = (templateColX[i] + templateColX[i + 1]) / 2;
        }

        StringBuilder[] colTexts = new StringBuilder[templateColX.length];
        Arrays.setAll(colTexts, i -> new StringBuilder());

        for (int i = 0; i < line.posXs.length; i++) {
            float x = line.posXs[i];
            String text = line.posTexts[i];

            // 二分查找所属列：找到第一个中点 > x，列索引 = 中点索引 + 1
            int col = templateColX.length - 1; // 默认最后一列
            for (int m = 0; m < midpoints.length; m++) {
                if (x <= midpoints[m]) {
                    col = m;
                    break;
                }
            }
            colTexts[col].append(text);
        }

        String[] cols = new String[templateColX.length];
        for (int c = 0; c < templateColX.length; c++) {
            cols[c] = colTexts[c].toString().strip();
        }

        line.columns = cols;
        line.columnX = templateColX;
    }

    /**
     * 检查两行的列 X 坐标是否对齐（误差 ≤ 5pt）。
     */
    private boolean columnsAligned(String[] colsA, float[] xA, String[] colsB, float[] xB) {
        if (xA == null || xB == null) return true; // 无 X 数据时宽容处理
        if (xA.length != xB.length) return false;
        for (int i = 0; i < xA.length; i++) {
            if (Math.abs(xA[i] - xB[i]) > 5f) return false;
        }
        return true;
    }

    /**
     * 基于内容特征判断一行是否为代码行（用于字体非等宽的 PDF）
     *
     * <p>不检查包含冒号的模式（如 YAML / 任务描述），避免误判。</p>
     */
    private boolean looksLikeCodeLine(String text) {
        String t = text.strip();

        // 单独的花括号是强代码信号（必须放在长度检查之前）
        if (t.equals("{") || t.equals("}")) return true;

        if (t.length() < 3) return false;

        // Java/C# 关键字或注解开头
        if (t.startsWith("public ") || t.startsWith("private ") || t.startsWith("protected ")
                || t.startsWith("class ") || t.startsWith("interface ") || t.startsWith("import ")
                || t.startsWith("package ") || t.startsWith("return ") || t.startsWith("throw ")
                || t.matches("^(@\\w+.*)")) {
            return true;
        }

        // 行末带 { } ; 是强代码信号
        if (t.endsWith("{") || t.endsWith("}") || t.endsWith(";")) {
            return true;
        }

        // 方法链式调用：以 . 开头（如 .antMatchers() / .permitAll()）
        if (t.startsWith(".") && t.length() > 2) {
            return true;
        }

        // 缩进行 + 含 ( ) = 或关键字
        if (t.matches("^\\s{2,}.*") && (t.contains("(") || t.contains("=")
                || t.matches(".*\\b(new|if|for|while|try|catch|throw|throws|extends|implements)\\b.*"))) {
            return true;
        }

        // XML / HTML 标签
        if (t.startsWith("<") && t.contains(">")) return true;    // <tag>...</tag>
        if (t.startsWith("</")) return true;                       // </tag>
        if (t.startsWith("<?xml")) return true;                    // <?xml ...?>

        // SQL 关键词开头（大写）
        if (t.matches("^(SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP|FROM|WHERE|ORDER BY|GROUP BY|HAVING|JOIN|LEFT JOIN|RIGHT JOIN)\\b.*")) {
            return true;
        }

        // 注释行
        if (t.startsWith("//") || t.startsWith("/*") || t.startsWith("* ") || t.startsWith("<!--")) {
            return true;
        }

        // 字符串字面量（代码方法的 String 参数）
        if (t.startsWith("\"") && (t.endsWith("\"") || t.endsWith("\","))) return true;
        // 枚举常量 / 静态引用（HttpMethod.GET, 等）
        if (t.matches("^\\w+\\.\\w+,?$") && t.length() > 5) return true;
        // URL 路径 / 通配符（"/job/**", "/*.html" 等代码参数）
        if (t.matches("^[ \"']*[/#.*\\-!\\w]+[ \"']*[,)]?$") && t.length() <= 60 && t.contains("/")) return true;

        // 命令行 / shell 命令：包含 --flag（CLI 长选项）或带有 = 赋值和引号的模式
        if (t.matches(".*\\s--\\w+.*")) return true;                     // pt-online-schema-change --alter "..." D=... --execute
        if (t.contains("\"") && t.contains("=") && !t.contains("：")     // 含引号+等号+无中文冒号 → 命令/配置
                && !t.matches(".*[\\u4e00-\\u9fff].*")) return true;

        return false;
    }

    /**
     * 判断一个孤立的代码行是否「足够强」，值得被单独包装成代码块。
     * <p>用于处理单行 SQL / 单行命令等场景（原本要求 ≥ 2 行才成块）。</p>
     */
    private boolean isStrongIsolatedCodeLine(String text) {
        String t = text.strip();

        // 语言标签行 + 代码内容混合（如 "SQL -- comment\nALTER TABLE ...;"）
        // 去除行首的语言标签后，检查剩余内容是否像代码
        String afterLabel = stripLeadingLangLabel(t);
        if (afterLabel != null && !afterLabel.isEmpty()) {
            // 剩下的内容以 SQL 关键字开头 → 强烈信号
            if (afterLabel.matches("^(SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP)\\b.*")) return true;
            // 以注释开头 + 后面有 SQL 关键字
            if (afterLabel.startsWith("--") || afterLabel.startsWith("//")) return true;
        }

        // 行中含有 SQL DDL（ALTER TABLE、CREATE TABLE、ADD INDEX 等），且以 ; 结尾
        if (t.endsWith(";") && t.matches(".*\\b(ALTER TABLE|CREATE TABLE|DROP TABLE|ADD INDEX|ADD COLUMN|CREATE INDEX)\\b.*")) return true;

        // 行首是语言标签 + 行末是 ; 或代码特征
        if (afterLabel != null && (t.endsWith(";") || t.endsWith("{") || t.endsWith("}"))) return true;

        // 行中含有配置/赋值（=） + 引号 + 无中文冒号 → 命令/配置行
        if (t.contains("=") && t.contains("\"") && !t.contains("：")
                && !t.matches(".*[\\u4e00-\\u9fff].*")) return true;

        return false;
    }

    /**
     * 如果文本以已知语言标签开头（大小写不敏感），去除标签并返回剩余内容；
     * 否则返回 null。
     */
    private String stripLeadingLangLabel(String text) {
        String t = text.strip();
        String lower = t.toLowerCase();
        for (String label : LANG_LABELS) {
            if (lower.startsWith(label)) {
                int end = label.length();
                // 标签后必须是空格、换行或注释符号
                if (end < t.length()) {
                    char next = t.charAt(end);
                    if (next == ' ' || next == '\t' || next == '-' || next == '/' || next == '\n') {
                        return t.substring(end).stripLeading();
                    }
                }
            }
        }
        return null;
    }

    /**
     * 扫描代码块的前几行，推断编程语言用于 Markdown fence。
     */
    private String guessCodeLanguage(boolean[] inCodeBlock, int fromIdx) {
        int end = fromIdx;
        while (end < inCodeBlock.length && inCodeBlock[end]) end++;

        int javaScore = 0, sqlScore = 0, xmlScore = 0;
        int checkLines = Math.min(end - fromIdx, 8);

        for (int i = fromIdx; i < fromIdx + checkLines; i++) {
            String t = lines.get(i).text.strip();
            if (t.matches(".*\\b(public|private|protected|class|void|import|package|super|this|return|static|final|new|try|catch|throw|throws|extends|implements|@Override|@Autowired|@Service|@Component|@Configuration|@Bean)\\b.*")) javaScore++;
            if (t.endsWith(";")) javaScore++;
            // SQL 关键词在行首
            if (t.matches("^\\s*(SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP|FROM|WHERE|ORDER BY|GROUP BY|HAVING|JOIN|LEFT JOIN|RIGHT JOIN)\\b.*")) sqlScore += 2;
            // SQL DDL 关键词在行中（如 "SQL -- comment\nALTER TABLE ..."）
            if (t.matches(".*\\b(ALTER TABLE|CREATE TABLE|DROP TABLE|ADD INDEX|ADD COLUMN|CREATE INDEX|DROP INDEX)\\b.*")) sqlScore += 3;
            if (t.startsWith("<?xml")) xmlScore += 3;
            else if (t.startsWith("</")) xmlScore += 2;
            else if (t.startsWith("<") && t.endsWith(">") && t.length() > 5) xmlScore++;
        }

        if (xmlScore > javaScore && xmlScore > sqlScore && xmlScore >= 2) return "xml";
        if (sqlScore > javaScore && sqlScore > xmlScore && sqlScore >= 2) return "sql";
        if (javaScore > 0) return "java";
        return "text";
    }

    /** 常见编程语言标签关键词 */
    private static final Set<String> LANG_LABELS = Set.of(
                "java", "xml", "sql", "python", "yaml", "json", "text", "bash", "shell",
                "javascript", "typescript", "html", "css", "kotlin", "groovy", "scala",
                "rust", "go", "c", "cpp", "ruby", "php", "swift", "markdown", "properties"
        );

    /**
     * 判断一行文本是否为独立的语言标签词（用于代码块内过滤）。
     */
    private boolean isLangLabelWord(String text) {
        String t = text.strip().toLowerCase();
        if (t.length() < 2 || t.length() > 20) return false;
        if (!t.matches("^[a-z#]+$")) return false;
        return LANG_LABELS.contains(t.startsWith("#") ? t.substring(1) : t);
    }

    private boolean isStandaloneLangLabel(String text, int idx, boolean[] inCodeBlock) {
        // 找到下一个非空行
        int peek = idx + 1;
        while (peek < lines.size() && lines.get(peek).text.isEmpty()) peek++;
        // 下一个非空行不是代码 → 不是标签
        // 放宽条件：即使不在代码块内，若下一行看起来像代码行也接受
        if (peek >= lines.size()) return false;
        if (!inCodeBlock[peek] && !looksLikeCodeLine(lines.get(peek).text)) return false;

        // 当前行是否为独立的语言标签（大小写不敏感）
        String t = text.strip().toLowerCase();
        if (t.length() < 2 || t.length() > 20) return false;
        // 去掉可能的 # 前缀
        if (t.startsWith("#")) t = t.substring(1);
        return LANG_LABELS.contains(t);
    }

    /**
     * 填补代码段之间的间隙。
     * <ul>
     *   <li>间隙 ≤ 2 行且均为 trivial → 直接合并</li>
     *   <li>代码上下文暗示是续行（前一行以 . ( , 结尾，或后一行以 . ) 开头）
     *       → 允许合并 ≤ 20 行的间隙</li>
     *   <li>其他情况不合并</li>
     * </ul>
     */
    private void fillCodeSegmentGaps(boolean[] isCode) {
        for (int i = 0; i < isCode.length; i++) {
            if (!isCode[i] || lines.get(i).text.isEmpty()) continue;

            // 找到当前代码段的结尾
            int segmentEnd = i;
            while (segmentEnd + 1 < isCode.length && isCode[segmentEnd + 1]
                    && !lines.get(segmentEnd + 1).text.isEmpty()) {
                segmentEnd++;
            }

            // 跳过真正的空行
            int gapStart = segmentEnd + 1;
            while (gapStart < isCode.length && lines.get(gapStart).text.isEmpty()) {
                gapStart++;
            }
            if (gapStart >= isCode.length) break;

            // 找到下一个代码段的开始
            int nextSegmentStart = gapStart;
            while (nextSegmentStart < isCode.length && !isCode[nextSegmentStart]) {
                nextSegmentStart++;
            }
            if (nextSegmentStart >= isCode.length) break;

            int gapLength = nextSegmentStart - gapStart;
            boolean isContinuation = isCodeContinuation(segmentEnd, nextSegmentStart);

            if (isContinuation && gapLength <= 20 && allTrivialGapLines(gapStart, nextSegmentStart)) {
                // 代码续行：允许大幅度合并，标记间隙内所有行（包括空行）为代码
                for (int j = segmentEnd + 1; j < nextSegmentStart; j++) {
                    isCode[j] = true;
                }
                i = nextSegmentStart - 1;
            } else if (!isContinuation && gapLength <= 2 && allTrivialGapLines(gapStart, nextSegmentStart)) {
                // 短间隙合并，标记间隙内所有行（包括空行）为代码
                for (int j = segmentEnd + 1; j < nextSegmentStart; j++) {
                    isCode[j] = true;
                }
                i = nextSegmentStart - 1;
            } else {
                i = segmentEnd;
            }
        }
    }

    /**
     * 判断两段代码之间是否为代码续行关系。
     * 前段以 . ( , 结尾（方法链未完成），或后段以 . ) 开头（方法链续接）。
     */
    private boolean isCodeContinuation(int beforeIdx, int afterIdx) {
        String before = lines.get(beforeIdx).text.strip();
        String after = lines.get(afterIdx).text.strip();
        return before.endsWith(".") || before.endsWith("(") || before.endsWith(",")
                || after.startsWith(".") || after.startsWith(")");
    }

    /**
     * 判断间隙行是否是「可合并」的 trivial 行：
     * 短文本、无中文、无自然语句标点 → 可能是代码排版产物（行号 / 分隔符等）
     * 长文本、含中文、有句号 → 真正的正文内容，不应合并
     */
    private boolean allTrivialGapLines(int from, int to) {
        for (int j = from; j < to; j++) {
            String t = lines.get(j).text.strip();
            if (t.isEmpty()) continue; // 空行放行
            // 页面边界标记 → 禁止合并到代码块
            if (t.startsWith("__PAGE_BREAK__")) return false;
            // 含中文字符 → 正文内容，禁止合并
            if (t.matches(".*[\\u4e00-\\u9fff].*")) return false;
            // 含自然语句标点 → 正文内容，禁止合并
            if (t.matches(".*[。！？；：、，…].*")) return false;
            // 超过 80 字符 → 正文内容，禁止合并
            if (t.length() > 80) return false;
            // 超过 8 个单词 → 正文语句，禁止合并
            if (t.split("\\s+").length > 8) return false;
        }
        return true;
    }

    /**
     * 计算正文基准字号：取 25 百分位字号。
     * 用中位数容易受标题大字号污染，导致正文基准偏高，标题检测不出来。
     */
    private float computeBaseFontSize() {
        List<Float> sizes = new ArrayList<>();
        for (PdfLine line : lines) {
            if (!line.text.isEmpty() && line.fontSize > 0) {
                sizes.add(line.fontSize);
            }
        }
        if (sizes.isEmpty()) return 12f;

        Collections.sort(sizes);
        // 取 25 百分位（下四分位）：正文行占主体，标题大字号在尾部
        int p25Index = Math.max(0, sizes.size() / 4);
        return sizes.get(p25Index);
    }

    /**
     * 基于字号比值推断标题层级（1-6），0 表示非标题。
     * 中文 PDF 中常以「同字号加粗」作为标题 —— 也需要识别。
     */
    private int computeHeadingLevel(float fontSize, float baseFontSize, boolean bold) {
        if (baseFontSize <= 0) return 0;
        float ratio = fontSize / baseFontSize;

        // 字号明显更大 → 标题
        if (ratio >= 2.0) return 1;
        if (ratio >= 1.6) return 2;
        if (ratio >= 1.35) return 3;
        if (ratio >= 1.2) return bold ? 4 : 0;
        if (ratio >= 1.1 && bold) return 5;

        // 同字号但加粗 → 中文 PDF 常见的标题样式（如「前言」「一、」等）
        if (ratio >= 0.95 && bold && fontSize >= 10f) return 6;

        return 0;
    }

    private boolean isMonospacePdfFont(String fontName) {
        return fontName.contains("courier")
                || fontName.contains("consolas")
                || fontName.contains("monaco")
                || fontName.contains("menlo")
                || fontName.contains("monospace")
                || fontName.contains("source code")
                || fontName.contains("fira code")
                || fontName.contains("jetbrains")
                || fontName.contains("dejavu sans mono")
                || fontName.contains("lucida console");
    }
}
