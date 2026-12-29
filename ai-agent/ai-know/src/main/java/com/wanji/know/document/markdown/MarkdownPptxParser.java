package com.wanji.know.document.markdown;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xslf.usermodel.*;

import java.io.File;
import java.io.InputStream;
import java.util.List;

/**
 * PPTX → Markdown 解析器（Apache POI XSLF）。
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl.parsePptx 及其辅助方法移植。
 * 遍历幻灯片 → 递归处理形状（组合形状递归、内嵌表格、文本框占位符判标题），逐 run 处理粗体/斜体/等宽。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Slf4j
public class MarkdownPptxParser {

    public String parse(File file) throws Exception {
        try (InputStream is = java.nio.file.Files.newInputStream(file.toPath());
             XMLSlideShow ppt = new XMLSlideShow(is)) {
            return parse(ppt);
        }
    }

    public String parse(InputStream is) throws Exception {
        try (XMLSlideShow ppt = new XMLSlideShow(is)) {
            return parse(ppt);
        }
    }

    private String parse(XMLSlideShow ppt) throws Exception {
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < ppt.getSlides().size(); i++) {
            var slide = ppt.getSlides().get(i);
            sb.append("## 幻灯片 ").append(i + 1).append('\n');

            // 递归处理所有形状（包括组合中的形状）
            processPptxShapes(slide.getShapes(), sb);
        }

        return MarkdownCleaner.clean(sb.toString());
    }

    /**
     * 递归处理 PPTX 形状列表
     */
    private void processPptxShapes(List<XSLFShape> shapes, StringBuilder sb) {
        for (XSLFShape shape : shapes) {
            if (shape instanceof XSLFGroupShape group) {
                // 组合形状：递归处理
                processPptxShapes(group.getShapes(), sb);
            } else if (shape instanceof XSLFTable table) {
                // 幻灯片内嵌表格
                sb.append(formatPptxTable(table));
            } else if (shape instanceof XSLFTextShape textShape) {
                String text = textShape.getText();
                if (text == null || text.isBlank()) continue;

                // 判断是否为标题（Placeholder.TITLE 或文本类型为标题）
                boolean isTitle = false;
                try {
                    var placeholder = textShape.getTextType();
                    if (placeholder != null) {
                        String phName = placeholder.name();
                        isTitle = phName.contains("TITLE") || phName.contains("CENTER");
                    }
                } catch (Exception ignored) {
                    // 某些形状没有 Placeholder
                }

                // 格式化文本（逐 run 处理粗体/斜体/等宽）
                String formatted = formatPptxParagraphs(textShape);
                if (isTitle) {
                    sb.append("### ").append(formatted).append('\n');
                } else {
                    sb.append(formatted).append("\n\n");
                }
            }
        }
    }

    /**
     * 格式化 PPTX 文本框内的段落和 run（粗体/斜体/行内代码）
     */
    private String formatPptxParagraphs(XSLFTextShape textShape) {
        StringBuilder sb = new StringBuilder();

        for (XSLFTextParagraph para : textShape.getTextParagraphs()) {
            boolean hasRuns = !para.getTextRuns().isEmpty();

            if (hasRuns) {
                for (XSLFTextRun run : para.getTextRuns()) {
                    String runText = run.getRawText();
                    if (runText == null || runText.isEmpty()) continue;

                    boolean isBold = run.isBold();
                    boolean isItalic = run.isItalic();
                    boolean isMono = isMonospaceFontPptx(run);

                    String formatted = runText;
                    if (isMono) {
                        formatted = "`" + runText + "`";
                    } else if (isBold && isItalic) {
                        formatted = "***" + runText + "***";
                    } else if (isBold) {
                        formatted = "**" + runText + "**";
                    } else if (isItalic) {
                        formatted = "*" + runText + "*";
                    }
                    sb.append(formatted);
                }
                sb.append('\n');
            } else {
                // 无 run 退化到纯文本
                String plain = para.getText();
                if (plain != null && !plain.isBlank()) {
                    sb.append(plain.trim()).append('\n');
                }
            }
        }

        return sb.toString().trim();
    }

    /**
     * PPTX 幻灯片内嵌表格 → Markdown 表格
     */
    private String formatPptxTable(XSLFTable table) {
        StringBuilder sb = new StringBuilder("\n");
        int numRows = table.getRows().size();
        if (numRows == 0) return "";

        // 计算列数
        int maxCols = 0;
        for (XSLFTableRow row : table.getRows()) {
            if (row.getCells().size() > maxCols) {
                maxCols = row.getCells().size();
            }
        }
        if (maxCols == 0) return "";

        for (int r = 0; r < numRows; r++) {
            XSLFTableRow row = table.getRows().get(r);
            StringBuilder rowSb = new StringBuilder("|");
            for (int c = 0; c < maxCols; c++) {
                String cellText = "";
                if (c < row.getCells().size()) {
                    cellText = row.getCells().get(c).getText().trim()
                            .replace("\n", " ");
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

    /**
     * PPTX run 等宽字体检测
     */
    private boolean isMonospaceFontPptx(XSLFTextRun run) {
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
}
