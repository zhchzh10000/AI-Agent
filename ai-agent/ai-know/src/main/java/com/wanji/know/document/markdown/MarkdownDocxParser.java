package com.wanji.know.document.markdown;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.xwpf.usermodel.*;

import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DOCX → Markdown 解析器（Apache POI XWPF）。
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl.parseDocx 及其辅助方法移植。
 * 用 {@code getBodyElements()} 保序遍历段落与表格，逐元素转 Markdown，保留：
 * 标题大纲级别、行内格式（粗/斜/等宽/超链接）、{@code w:br} 软换行、代码块识别、列表缩进、表格。</p>
 *
 * <p>入参由 {@code MultipartFile} 改为 {@link File} / {@link InputStream}，适配附件落盘后的本地文件。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Slf4j
public class MarkdownDocxParser {

    // 匹配 w:t 中的文本 或 w:br / w:cr 空元素
    private static final Pattern RUN_BREAK_PATTERN =
            Pattern.compile("<w:t[^>]*>([^<]*)</w:t>|<w:br\\s*/>|<w:cr\\s*/>");

    /**
     * 打开 docx 前关闭 POI 的压缩率 zip-bomb 误报。
     *
     * <p>Office 内嵌的矢量图（word/media/*.emf）压缩率常远低于默认 0.01 阈值，会被
     * {@link ZipSecureFile} 误判为 zip 炸弹而拒绝打开，导致合法文档确定性失败（如 docx 反复重试失败）。
     * 本解析器仅提取文本、不读图片，故放宽压缩率门槛是安全的；{@code setMaxEntrySize} 内存上限仍在。</p>
     */
    private static void disableZipBombCheck() {
        try {
            ZipSecureFile.setMinInflateRatio(0);
        } catch (Exception e) {
            log.warn("设置 ZipSecureFile 最低膨胀比失败，docx 解析将按默认安全阈值进行: {}", e.toString());
        }
    }

    public String parse(File file) throws Exception {
        disableZipBombCheck();
        try (InputStream is = java.nio.file.Files.newInputStream(file.toPath());
             XWPFDocument document = new XWPFDocument(is)) {
            return parse(document);
        }
    }

    public String parse(InputStream is) throws Exception {
        disableZipBombCheck();
        try (XWPFDocument document = new XWPFDocument(is)) {
            return parse(document);
        }
    }

    private String parse(XWPFDocument document) throws Exception {
        StringBuilder sb = new StringBuilder();

        // 使用 getBodyElements() 保持段落和表格的原始顺序
        for (IBodyElement element : document.getBodyElements()) {
            if (element instanceof XWPFTable table) {
                sb.append(formatTable(table));
            } else if (element instanceof XWPFParagraph paragraph) {
                String style = paragraph.getStyle();
                String styleLower = (style != null) ? style.toLowerCase() : "";

                // 空段落
                if (paragraph.getText() == null || paragraph.getText().isBlank()) {
                    sb.append('\n');
                    continue;
                }

                // 标题检测：outlineLvl > 样式名 > "heading"/"标题"
                int headingLevel = detectHeadingLevel(paragraph, styleLower);
                if (headingLevel > 0) {
                    sb.append("#".repeat(Math.min(headingLevel, 6)))
                            .append(' ')
                            .append(formatInlineRuns(paragraph))
                            .append('\n');
                    continue;
                }

                // 列表项
                String listPrefix = getListPrefix(paragraph, styleLower);
                if (!listPrefix.isEmpty()) {
                    sb.append(listPrefix).append(' ')
                            .append(formatInlineRuns(paragraph))
                            .append('\n');
                    continue;
                }

                // 代码块检测
                if (isCodeBlock(paragraph)) {
                    sb.append("```\n")
                            .append(extractCodeText(paragraph))
                            .append("\n```\n\n");
                    continue;
                }

                // 普通段落
                sb.append(formatInlineRuns(paragraph)).append("\n\n");
            }
        }

        return MarkdownCleaner.clean(sb.toString());
    }

    // ── DOCX 辅助方法 ────────────────────────────────────

    /**
     * 解析段落内的 inline 格式：粗体 / 斜体 / 行内代码 / 超链接 / 换行。
     *
     * <p>换行处理：对含有 w:br 的 run，用正则解析其 XML 文本，
     * 按文档顺序提取 w:t 和 w:br，避免 run.text() 拼接丢失换行位置。</p>
     */
    private String formatInlineRuns(XWPFParagraph paragraph) {
        StringBuilder sb = new StringBuilder();
        List<XWPFRun> runs = paragraph.getRuns();

        for (XWPFRun run : runs) {
            // 超链接 run
            if (run instanceof XWPFHyperlinkRun) {
                String text = run.text();
                if (text != null && !text.isEmpty()) {
                    sb.append('[').append(text).append(']').append("()");
                }
                continue;
            }

            String text = run.text();
            if (text == null || text.isEmpty()) continue;

            // 检测此 run 是否包含 w:br
            if (runHasBreak(run)) {
                appendRunWithBreaks(sb, run);
            } else {
                sb.append(applyInlineFormat(run, text));
            }
        }

        return sb.toString();
    }

    /**
     * 判断 XWPFRun 是否包含换行元素（w:br）
     */
    private boolean runHasBreak(XWPFRun run) {
        try {
            return !run.getCTR().getBrList().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 用正则解析 run 的 XML，按 w:t / w:br 原始顺序输出
     */
    private void appendRunWithBreaks(StringBuilder sb, XWPFRun run) {
        try {
            String xml = run.getCTR().xmlText();
            Matcher m = RUN_BREAK_PATTERN.matcher(xml);
            while (m.find()) {
                String seg = m.group(1);
                if (seg != null) {
                    // w:t — 文本段
                    if (!seg.isEmpty()) {
                        sb.append(applyInlineFormat(run, seg));
                    }
                } else {
                    // w:br / w:cr — 换行
                    sb.append('\n');
                }
            }
        } catch (Exception e) {
            // 退化：直接用 run.text() 拼接
            String text = run.text();
            if (text != null && !text.isEmpty()) {
                sb.append(applyInlineFormat(run, text));
            }
        }
    }

    /**
     * 对单段纯文本应用 inline 格式标记
     */
    private String applyInlineFormat(XWPFRun run, String text) {
        if (run == null) return text;

        boolean isBold = run.isBold();
        boolean isItalic = run.isItalic();
        boolean isMono = isMonospaceFont(run);

        if (isMono) return "`" + text + "`";
        if (isBold && isItalic) return "***" + text + "***";
        if (isBold) return "**" + text + "**";
        if (isItalic) return "*" + text + "*";
        return text;
    }

    /**
     * 表格 → Markdown 表格（第一行为表头 + 分隔行）
     */
    private String formatTable(XWPFTable table) {
        StringBuilder sb = new StringBuilder("\n");
        int numRows = table.getRows().size();
        if (numRows == 0) return "";

        // 计算列数（取所有行的最大列数）
        int maxCols = 0;
        for (XWPFTableRow row : table.getRows()) {
            if (row.getTableCells().size() > maxCols) {
                maxCols = row.getTableCells().size();
            }
        }
        if (maxCols == 0) return "";

        for (int r = 0; r < numRows; r++) {
            XWPFTableRow row = table.getRow(r);
            StringBuilder rowSb = new StringBuilder("|");
            for (int c = 0; c < maxCols; c++) {
                String cellText = "";
                if (c < row.getTableCells().size()) {
                    cellText = row.getCell(c).getText().trim()
                            .replace("\n", " ");
                }
                rowSb.append(' ').append(cellText).append(" |");
            }
            sb.append(rowSb).append('\n');

            // 表头后添加分隔行
            if (r == 0) {
                StringBuilder sep = new StringBuilder("|");
                for (int c = 0; c < maxCols; c++) {
                    sep.append(" --- |");
                }
                sb.append(sep).append('\n');
            }
        }
        sb.append('\n');
        return sb.toString();
    }

    /**
     * 判断段落是否是列表项，返回 Markdown 列表前缀（空字符串表示不是列表）
     */
    private String getListPrefix(XWPFParagraph paragraph, String styleLower) {
        // 通过样式判断
        if (styleLower.contains("list") || styleLower.contains("bullet")) {
            int indent = getListIndent(paragraph);
            return "    ".repeat(indent) + "-";
        }
        if (styleLower.contains("number")) {
            int indent = getListIndent(paragraph);
            return "    ".repeat(indent) + "1.";
        }

        // 通过 XML 是否有 numPr 判断（无法区分编号/项目符号，默认用 -）
        if (paragraph.getCTP() != null && paragraph.getCTP().getPPr() != null) {
            var numPr = paragraph.getCTP().getPPr().getNumPr();
            if (numPr != null && numPr.getNumId() != null) {
                int indent = getListIndent(paragraph);
                return "    ".repeat(indent) + "-";
            }
        }

        return "";
    }

    /**
     * 获取列表缩进层级（0 起始）
     */
    private int getListIndent(XWPFParagraph paragraph) {
        if (paragraph.getCTP() != null
                && paragraph.getCTP().getPPr() != null
                && paragraph.getCTP().getPPr().getNumPr() != null
                && paragraph.getCTP().getPPr().getNumPr().getIlvl() != null) {
            return paragraph.getCTP().getPPr().getNumPr().getIlvl().getVal().intValue();
        }
        return 0;
    }

    /**
     * 判断段落是否是代码块：
     * 1. 样式名包含 code / html / pre / src / source / 源代码
     * 2. 段落有底色（w:shd）且所有 run 是等宽字体
     * 3. 所有 run 均为等宽字体
     */
    private boolean isCodeBlock(XWPFParagraph paragraph) {
        // 通过样式名判断
        String style = paragraph.getStyle();
        if (style != null) {
            String s = style.toLowerCase();
            if (s.contains("code") || s.contains("html")
                    || s.contains("pre") || s.contains("src")
                    || s.contains("source") || s.contains("源代码")
                    || s.contains("program")) {
                return true;
            }
        }

        List<XWPFRun> runs = paragraph.getRuns();
        if (runs.isEmpty()) return false;

        // 通过段落底纹判断（Word 代码块通常有灰色/深色底纹）
        boolean hasShading = false;
        try {
            if (paragraph.getCTP() != null
                    && paragraph.getCTP().getPPr() != null
                    && paragraph.getCTP().getPPr().getShd() != null) {
                hasShading = true;
            }
        } catch (Exception ignored) {
        }

        // 等宽字体检测
        boolean allMono = true;
        boolean anyMono = false;
        for (XWPFRun run : runs) {
            if (run.text() != null && !run.text().isBlank()) {
                if (isMonospaceFont(run)) {
                    anyMono = true;
                } else {
                    allMono = false;
                }
            }
        }

        // 有底纹 + 至少部分是等宽字体 → 代码块
        if (hasShading && anyMono) return true;

        // 全部等宽字体 → 代码块
        return allMono && anyMono;
    }

    /**
     * 判断 run 是否使用等宽字体（Courier / Consolas / monospace / Menlo / Monaco）
     */
    private boolean isMonospaceFont(XWPFRun run) {
        String font = run.getFontFamily();
        if (font == null) return false;
        String f = font.toLowerCase();
        return f.contains("courier")
                || f.contains("consolas")
                || f.contains("monaco")
                || f.contains("menlo")
                || f.contains("monospace")
                || f.contains("source code")
                || f.contains("fira code")
                || f.contains("jetbrains");
    }

    /**
     * 提取代码块文本，保留行内换行（w:br）。对每个 run 的 XML 用正则解析。
     */
    private String extractCodeText(XWPFParagraph paragraph) {
        StringBuilder sb = new StringBuilder();
        for (XWPFRun run : paragraph.getRuns()) {
            String text = run.text();
            if (text == null || text.isEmpty()) continue;

            if (runHasBreak(run)) {
                try {
                    String xml = run.getCTR().xmlText();
                    Matcher m = RUN_BREAK_PATTERN.matcher(xml);
                    while (m.find()) {
                        String seg = m.group(1);
                        if (seg != null) {
                            if (!seg.isEmpty()) sb.append(seg);
                        } else {
                            sb.append('\n');
                        }
                    }
                } catch (Exception e) {
                    sb.append(text);
                }
            } else {
                sb.append(text);
            }
        }
        return sb.toString().trim();
    }

    /**
     * 检测段落标题层级。优先级：
     * 1. 段落 outlineLvl 属性（最可靠，Word 标题样式必设此值）
     * 2. 样式名含 "heading" → 提取数字
     * 3. 样式名含 "标题"  → 提取数字（中文 Word 样式）
     * 4. 编号模式 + 加粗/大字 → 自动推断层级
     * 返回 1-6 表示标题层级，0 表示非标题
     */
    private int detectHeadingLevel(XWPFParagraph paragraph, String styleLower) {
        // 1. 段落属性 outlineLvl（0 基准 → 1 基准）
        try {
            if (paragraph.getCTP() != null
                    && paragraph.getCTP().getPPr() != null
                    && paragraph.getCTP().getPPr().getOutlineLvl() != null) {
                int level = paragraph.getCTP().getPPr().getOutlineLvl().getVal().intValue() + 1;
                return Math.min(level, 6);
            }
        } catch (Exception ignored) {
        }

        // 2. 样式名包含 "heading" → 提取数字
        if (styleLower.contains("heading")) {
            try {
                return Integer.parseInt(styleLower.replaceAll("[^0-9]", ""));
            } catch (NumberFormatException e) {
                return 1;
            }
        }

        // 3. 样式名包含 "标题" → 提取数字（中文 Word 样式）
        if (styleLower.contains("标题")) {
            try {
                return Integer.parseInt(styleLower.replaceAll("[^0-9]", ""));
            } catch (NumberFormatException e) {
                return 1;
            }
        }

        // 4. 编号模式推断 — 仅当文字较短时生效（标题特征：通常 < 200 字）
        String plainText = paragraph.getText().trim();
        int patternLevel = detectNumberedHeadingLevel(plainText);
        if (patternLevel > 0 && plainText.length() < 200) {
            return patternLevel;
        }

        return 0;
    }

    /**
     * 从文本的编号模式推断标题层级。
     * "5. xxx" / "一、" → depth 1 → 返回 2
     * "5.1 xxx" / "（一）" → depth 2 → 返回 3
     * "5.1.1 xxx" → depth 3 → 返回 4
     * 不匹配返回 0
     */
    private int detectNumberedHeadingLevel(String text) {
        if (text == null || text.isEmpty()) return 0;

        // 数字编号：5. / 5.1 / 5.1.1 / 5.1.1.
        if (text.matches("^\\d+\\.[\\s\\u00A0].*")) return 2;
        if (text.matches("^\\d+\\.\\d+[.\\s].*")) return 3;
        if (text.matches("^\\d+\\.\\d+\\.\\d+[.\\s].*")) return 4;

        // 中文编号：一、 / 二、 → 一级； （一） / （二） → 二级
        if (text.matches("^[一二三四五六七八九十]+[、\\s].*")) return 2;
        if (text.matches("^[（(][一二三四五六七八九十]+[）)].*")) return 3;

        return 0;
    }
}
