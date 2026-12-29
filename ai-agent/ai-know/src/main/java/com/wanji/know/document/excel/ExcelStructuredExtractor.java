package com.wanji.know.document.excel;

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 将 Excel 转为结构化纯文本并按上限切块（用于知识库向量检索），不依赖 LibreOffice / PDF。
 */
@Slf4j
public final class ExcelStructuredExtractor {

    private ExcelStructuredExtractor() {
    }

    /**
     * @param maxRowsPerSheet   每个 Sheet 最多扫描的物理行数（从首个物理行起连续向下）
     * @param maxColumns        每行最多读取列数
     * @param maxCharsPerRow    单行拼接后的最大字符（过长尾部截断）
     * @param maxChunksTotal    整本文档最多 chunk 条数
     * @param chunkMaxChars     单个 chunk 目标最大字符（含 Sheet 标题行）
     * @param sheetMaxChars     单个 Sheet 累计写入正文上限（超限则新开 chunk）
     */
    public record Limits(int maxRowsPerSheet, int maxColumns, int maxCharsPerRow,
                         int maxChunksTotal, int chunkMaxChars, long sheetMaxChars) {
    }

    public static List<String> extractChunks(File excelFile, Limits lim) throws IOException {
        List<String> chunks = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(excelFile)) {
            DataFormatter formatter = new DataFormatter();
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            outer:
            for (int si = 0; si < workbook.getNumberOfSheets(); si++) {
                if (chunks.size() >= lim.maxChunksTotal()) {
                    log.warn("Excel 切块已达上限 maxChunks={}, 后续 Sheet 跳过", lim.maxChunksTotal());
                    break;
                }
                if (workbook.isSheetHidden(si) || workbook.isSheetVeryHidden(si)) {
                    continue;
                }
                Sheet sheet = workbook.getSheetAt(si);
                String sheetBanner = "[Sheet: " + sanitizeSheetName(sheet.getSheetName()) + "]";
                sheetBanner = truncateIfNeeded(sheetBanner, lim.chunkMaxChars() - 8);

                ChunkWriter writer = new ChunkWriter(chunks, lim, sheetBanner);

                int firstRowNum = sheet.getFirstRowNum();
                int lastRowNum = sheet.getLastRowNum();
                if (firstRowNum < 0 || lastRowNum < firstRowNum) {
                    writer.finishSheet();
                    continue;
                }
                int cappedLast = Math.min(lastRowNum, firstRowNum + lim.maxRowsPerSheet() - 1);

                long sheetCharsBudget = 0L;

                for (int r = firstRowNum; r <= cappedLast; r++) {
                    if (chunks.size() >= lim.maxChunksTotal()) {
                        log.warn("Excel 切块已达上限 maxChunks={}, 停止读取", lim.maxChunksTotal());
                        break outer;
                    }
                    Row row = sheet.getRow(r);
                    String line = formatRow(row, formatter, evaluator, lim.maxColumns(), lim.maxCharsPerRow());
                    if (StrUtil.isBlank(line)) {
                        continue;
                    }

                    if (sheetCharsBudget >= lim.sheetMaxChars()) {
                        writer.forceNewChunkForSheetBoundary();
                        sheetCharsBudget = 0L;
                    }

                    writer.appendLine(line);
                    sheetCharsBudget += line.length() + 1L;
                }

                writer.finishSheet();
            }
        }

        chunks.replaceAll(String::trim);
        chunks.removeIf(StrUtil::isBlank);
        return chunks;
    }

    private static String sanitizeSheetName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ');
        return StrUtil.trim(s);
    }

    private static String truncateIfNeeded(String s, int maxLen) {
        if (s == null || maxLen <= 0 || s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen) + "…";
    }

    private static String formatRow(Row row, DataFormatter formatter, FormulaEvaluator evaluator,
                                    int maxColumns, int maxCharsPerRow) {
        if (row == null) {
            return "";
        }
        short first = row.getFirstCellNum();
        short last = row.getLastCellNum();
        if (first < 0 || last <= first) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int colUsed = 0;
        for (int c = first; c < last && colUsed < maxColumns; c++) {
            Cell cell = row.getCell(c);
            String cellText = formatCellText(cell, formatter, evaluator);
            cellText = StrUtil.trim(cellText);
            cellText = cellText.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
            if (colUsed > 0) {
                sb.append('\t');
            }
            sb.append(cellText);
            colUsed++;
        }
        String line = sb.toString().trim();
        if (line.length() > maxCharsPerRow) {
            line = line.substring(0, maxCharsPerRow) + "…";
        }
        return line;
    }

    /**
     * 优先读单元格已缓存的展示值；仅在安全时对公式做求值。
     * POI 对部分 Excel 函数（如复杂引用、未实现函数）求值会抛 NotImplementedException，
     * 知识库场景应降级为文件内保存的结果而非整表解析失败。
     */
    private static String formatCellText(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        try {
            return formatter.formatCellValue(cell, evaluator);
        } catch (Exception evalEx) {
            log.debug("Excel 公式求值失败，降级读缓存值 cell={}", cell.getAddress(), evalEx);
            try {
                return formatter.formatCellValue(cell);
            } catch (Exception plainEx) {
                log.warn("Excel 单元格格式化失败 cell={}", cell.getAddress(), plainEx);
                return "";
            }
        }
    }

    /**
     * 维护当前 chunk 缓冲区并按上限 flush。
     */
    private static final class ChunkWriter {
        private final List<String> chunks;
        private final Limits lim;
        private final String sheetBanner;

        private StringBuilder buf = new StringBuilder();

        ChunkWriter(List<String> chunks, Limits lim, String sheetBanner) {
            this.chunks = chunks;
            this.lim = lim;
            this.sheetBanner = sheetBanner;
            startNewBufferWithBanner();
        }

        private void startNewBufferWithBanner() {
            buf = new StringBuilder(sheetBanner).append('\n');
        }

        void forceNewChunkForSheetBoundary() {
            flush(false);
        }

        void appendLine(String line) {
            appendFragment(line + "\n");
        }

        private void appendFragment(String fragment) {
            int offset = 0;
            while (offset < fragment.length() && chunks.size() < lim.maxChunksTotal()) {
                int room = lim.chunkMaxChars() - buf.length();
                if (room <= 0) {
                    flush(false);
                    continue;
                }
                int take = Math.min(room, fragment.length() - offset);
                buf.append(fragment, offset, offset + take);
                offset += take;
                if (buf.length() >= lim.chunkMaxChars()) {
                    flush(false);
                }
            }
        }

        void finishSheet() {
            flush(false);
        }

        private void flush(boolean forceEmpty) {
            String text = buf.toString().trim();
            if (!forceEmpty && meaningfulChunk(text)) {
                if (chunks.size() < lim.maxChunksTotal()) {
                    chunks.add(text);
                }
            }
            buf.setLength(0);
            if (chunks.size() < lim.maxChunksTotal()) {
                startNewBufferWithBanner();
            }
        }

        /**
         * 去掉 banner 后仍有正文才算有效 chunk。
         */
        private boolean meaningfulChunk(String text) {
            if (StrUtil.isBlank(text)) {
                return false;
            }
            String stripped = text;
            if (stripped.startsWith(sheetBanner)) {
                stripped = stripped.substring(sheetBanner.length()).trim();
            }
            return StrUtil.isNotBlank(stripped);
        }
    }
}
