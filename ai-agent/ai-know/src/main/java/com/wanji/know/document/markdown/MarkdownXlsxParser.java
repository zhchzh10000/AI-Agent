package com.wanji.know.document.markdown;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.InputStream;

/**
 * XLSX → Markdown 表格解析器（Apache POI XSSF）。
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl.parseXlsx 及 getCellStringValue 移植。
 * 遍历每个 Sheet 输出 {@code ## SheetName}，逐行转 Markdown 表格（首行后加分隔行），
 * 单元格取显示值（公式取计算结果）。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Slf4j
public class MarkdownXlsxParser {

    public String parse(File file) throws Exception {
        try (InputStream is = java.nio.file.Files.newInputStream(file.toPath());
             XSSFWorkbook workbook = new XSSFWorkbook(is)) {
            return parse(workbook);
        }
    }

    public String parse(InputStream is) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(is)) {
            return parse(workbook);
        }
    }

    private String parse(XSSFWorkbook workbook) {
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            var sheet = workbook.getSheetAt(i);
            String sheetName = sheet.getSheetName();
            sb.append("## ").append(sheetName).append("\n\n");

            // 计算该 Sheet 最大列数
            int maxCols = 0;
            for (var row : sheet) {
                if (row.getLastCellNum() > maxCols) {
                    maxCols = row.getLastCellNum();
                }
            }
            if (maxCols == 0) {
                sb.append('\n');
                continue;
            }

            boolean firstRow = true;
            for (var row : sheet) {
                StringBuilder rowSb = new StringBuilder("|");
                for (int c = 0; c < maxCols; c++) {
                    var cell = row.getCell(c);
                    String cellValue = getCellStringValue(cell);
                    rowSb.append(' ').append(cellValue).append(" |");
                }
                sb.append(rowSb).append('\n');

                // 表头后添加分隔行
                if (firstRow) {
                    StringBuilder sep = new StringBuilder("|");
                    for (int c = 0; c < maxCols; c++) {
                        sep.append(" --- |");
                    }
                    sb.append(sep).append('\n');
                    firstRow = false;
                }
            }
            sb.append('\n');
        }

        return MarkdownCleaner.clean(sb.toString());
    }

    private String getCellStringValue(Cell cell) {
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                double val = cell.getNumericCellValue();
                yield val == Math.floor(val) && !Double.isInfinite(val)
                        ? String.valueOf((long) val)
                        : String.valueOf(val);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield cell.getStringCellValue();
                } catch (Exception e) {
                    yield String.valueOf(cell.getNumericCellValue());
                }
            }
            default -> "";
        };
    }
}
