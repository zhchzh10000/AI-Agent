package com.wanji.know.document.markdown;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.Paragraph;
import org.apache.poi.hwpf.usermodel.Range;
import org.apache.poi.hwpf.usermodel.Table;
import org.apache.poi.hwpf.usermodel.TableRow;

import java.io.File;
import java.io.InputStream;
import java.util.regex.Pattern;

/**
 * DOC → Markdown 解析器（Apache POI HWPF）。
 *
 * <p>旧版 .doc（OLE2 二进制）走 HWPF 直解，按 Word 表格单元格边界输出标准 Markdown 表格，
 * 空单元格显式占位（{@code | |}），避免「.doc→PDF→坐标反推」链路把空列合并/丢失
 * （如报价表「响应报价」空列被并入「最高限价」列，导致模型误读）。</p>
 *
 * <p><b>遍历模型</b>：HWPF 无 {@code getBodyElements()} 保序接口，用 {@link Range} 顺序遍历段落；
 * 段落 {@link Paragraph#isInTable()} 标记表格起点，{@link Range#getTable(Paragraph)} 取整表，
 * 表格内段落通过游标跳过，避免重复输出。{@code range.getTable} 仅对表格首段合法，
 * 对表内后续段落会抛 {@link IllegalArgumentException}，故用 try/catch 区分。</p>
 *
 * <p>标题/列表逻辑与 {@link MarkdownDocxParser} 对齐，适配 HWPF 的 {@code Paragraph} API。
 * HWPF 对合并单元格/嵌套表支持弱于 XWPF，但规则表（如报价表、参数响应表）解析保真度足够。</p>
 *
 * @author wanji
 * @date 2026-08-18
 */
@Slf4j
public class MarkdownDocParser {

    /** HWPF 表格段落含单元格结束符()等控制字符，需清理 */
    private static final Pattern CELL_CTRL = Pattern.compile("[\\u0007\\u0008\\r]");

    public String parse(File file) throws Exception {
        try (InputStream is = java.nio.file.Files.newInputStream(file.toPath());
             HWPFDocument document = new HWPFDocument(is)) {
            return parse(document);
        }
    }

    public String parse(InputStream is) throws Exception {
        try (HWPFDocument document = new HWPFDocument(is)) {
            return parse(document);
        }
    }

    private String parse(HWPFDocument document) throws Exception {
        StringBuilder sb = new StringBuilder();
        Range range = document.getRange();
        int numParagraphs = range.numParagraphs();

        int p = 0;
        while (p < numParagraphs) {
            Paragraph paragraph = range.getParagraph(p);

            // 表格起点：仅表格首段 getTable 合法；取整表后直接按 Table 自身段落跨度推进游标。
            if (paragraph.isInTable()) {
                Table table = tryGetTable(range, p);
                if (table != null) {
                    sb.append(formatTable(table));
                    // 直接用 Table 自身 numParagraphs() 跳过整表覆盖的段落。
                    // 旧实现 skipTableParagraphs 靠「getTable 是否抛异常」试探表内段，
                    // 但 HWPF 对表内非首段 getTable 不必然抛异常（可能返回从该段起的截断表视图），
                    // 导致外层循环误判「遇到下一张表」提前返回，表格从不同起点被截断重复输出
                    // （靠后行出现210次/靠前行194次的递减指纹即此 BUG）。
                    int tableParas = table.numParagraphs();
                    p += Math.max(1, tableParas);
                    continue;
                }
            }

            String text = cleanText(paragraph.text());
            if (text.isBlank()) {
                sb.append('\n');
                p++;
                continue;
            }

            int headingLevel = detectHeadingLevel(paragraph, text);
            if (headingLevel > 0) {
                sb.append("#".repeat(Math.min(headingLevel, 6)))
                        .append(' ').append(text).append('\n');
                p++;
                continue;
            }

            String listPrefix = getListPrefix(text);
            if (!listPrefix.isEmpty()) {
                sb.append(listPrefix).append(' ').append(text).append('\n');
                p++;
                continue;
            }

            sb.append(text).append("\n\n");
            p++;
        }

        return MarkdownCleaner.clean(sb.toString());
    }

    /** 安全取表：首段返回 Table，表内非首段抛异常时返回 null */
    private Table tryGetTable(Range range, int paraIdx) {
        try {
            return range.getTable(range.getParagraph(paraIdx));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ── DOC 表格 ────────────────────────────────────

    /**
     * 表格 → Markdown 表格（第一行为表头 + 分隔行）。空单元格显式输出为空，保留列对齐。
     */
    private String formatTable(Table table) {
        StringBuilder sb = new StringBuilder("\n");
        int numRows = table.numRows();
        if (numRows == 0) return "";

        int maxCols = 0;
        for (int r = 0; r < numRows; r++) {
            if (table.getRow(r).numCells() > maxCols) {
                maxCols = table.getRow(r).numCells();
            }
        }
        if (maxCols == 0) return "";

        for (int r = 0; r < numRows; r++) {
            TableRow row = table.getRow(r);
            StringBuilder rowSb = new StringBuilder("|");
            int cells = row.numCells();
            for (int c = 0; c < maxCols; c++) {
                String cellText = "";
                if (c < cells) {
                    cellText = cleanText(row.getCell(c).text()).replace("\n", " ");
                }
                rowSb.append(' ').append(cellText).append(" |");
            }
            sb.append(rowSb).append('\n');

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

    // ── 文本/标题/列表辅助 ────────────────────────────

    private String cleanText(String text) {
        if (text == null) return "";
        return CELL_CTRL.matcher(text).replaceAll("").trim();
    }

    /**
     * 检测段落标题层级。HWPF 取样式名需经 StyleSheet + StyleDescription 较绕，且 .doc 标题样式名
     * 不一定规范，故仅用编号模式推断（与 MarkdownDocxParser 的兜底逻辑一致）。
     * 返回 1-6，0 表示非标题。
     */
    private int detectHeadingLevel(Paragraph paragraph, String text) {
        if (text.length() < 200) {
            int patternLevel = detectNumberedHeadingLevel(text);
            if (patternLevel > 0) return patternLevel;
        }
        return 0;
    }

    /** 从文本编号模式推断标题层级（与 MarkdownDocxParser 对齐） */
    private int detectNumberedHeadingLevel(String text) {
        if (text == null || text.isEmpty()) return 0;
        if (text.matches("^\\d+\\.[\\s\\u00A0].*")) return 2;
        if (text.matches("^\\d+\\.\\d+[.\\s].*")) return 3;
        if (text.matches("^\\d+\\.\\d+\\.\\d+[.\\s].*")) return 4;
        if (text.matches("^[一二三四五六七八九十]+[、\\s].*")) return 2;
        if (text.matches("^[（(][一二三四五六七八九十]+[）)].*")) return 3;
        return 0;
    }

    /** 列表前缀：基于编号模式（HWPF 列表样式识别不可靠，仅做模式推断） */
    private String getListPrefix(String text) {
        if (text == null) return "";
        if (text.matches("^[•·\\-]\\s+.*")) return "-";
        if (text.matches("^\\d+[)）]\\s+.*")) return "1.";
        return "";
    }
}
