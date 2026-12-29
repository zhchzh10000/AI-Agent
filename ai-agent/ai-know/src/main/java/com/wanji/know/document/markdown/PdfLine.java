package com.wanji.know.document.markdown;

/**
 * PDF 解析过程中单行文本的元数据与结构信息。
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl 移植，用于 {@link CollectingPdfStripper}
 * 在 PDFBox 逐行回调中累积行信息，最终由 buildMarkdown 统一格式化为 Markdown。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
public class PdfLine {

    /** 文本内容 */
    public final String text;
    /** 字号 */
    public final float fontSize;
    /** 是否加粗 */
    public final boolean isBold;
    /** 是否等宽字体 */
    public final boolean isMono;
    /** Y 坐标（页面顶部向下），Float.NaN 表示非文本行（如 PAGE_BREAK 标记） */
    public final float y;

    /**
     * 非 null 时表示此行检测到了表格列，存储各列文本。
     * 同时存储列起始 X 坐标用于跨行匹配对齐。
     */
    public String[] columns;
    public float[] columnX;
    /** 原始按 X 排序后的位置 X 坐标与文本（用于模板列重分配） */
    public float[] posXs;
    public String[] posTexts;

    public PdfLine(String text, float fontSize, boolean isBold, boolean isMono) {
        this(text, fontSize, isBold, isMono, Float.NaN);
    }

    public PdfLine(String text, float fontSize, boolean isBold, boolean isMono, float y) {
        this.text = text;
        this.fontSize = fontSize;
        this.isBold = isBold;
        this.isMono = isMono;
        this.y = y;
    }
}
