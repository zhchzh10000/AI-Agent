package com.wanji.know.document.markdown;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.config.OcrConcurrencyLimiter;
import com.wanji.know.document.helper.PdfHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Set;

/**
 * 附件 Markdown 解析入口：按文件扩展名分发到各格式解析器，统一产出结构化 Markdown。
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl.parse 移植分发逻辑，但：
 * <ul>
 *   <li>入参为 {@link File}（附件已通过 /common/upload 落盘）；</li>
 *   <li>DOCX/PPTX/XLSX 走 POI 直解；DOC 走 {@link MarkdownDocParser}（HWPF 直解，保留表格单元格边界）；PDF 走 {@link MarkdownPdfParser}（CollectingPdfStripper + 扫描页 Vision OCR）；</li>
 *   <li>图片不在此入口（仍走 {@code AttachmentImageHandle} 的 Vision OCR）；</li>
 *   <li>不引入 Tika / 对象存储上传。</li>
 * </ul>
 * </p>
 *
 * <p>设计为可复用的纯解析组件，仅附件链路调用，知识库链路不受影响。未来知识库可新建 handler 复用同一套 parser。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Component
@Slf4j
public class AttachmentMarkdownParser {

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            "pdf", "doc", "docx", "xlsx", "pptx", "txt", "md"
    );

    private final MarkdownDocxParser docxParser = new MarkdownDocxParser();
    private final MarkdownDocParser docParser = new MarkdownDocParser();
    private final MarkdownPptxParser pptxParser = new MarkdownPptxParser();
    private final MarkdownXlsxParser xlsxParser = new MarkdownXlsxParser();
    private final MarkdownPdfParser pdfParser;

    public AttachmentMarkdownParser(PdfHelper pdfHelper,
            @org.springframework.beans.factory.annotation.Qualifier("ocrPageExecutor")
            java.util.concurrent.ExecutorService ocrPageExecutor,
            OcrConcurrencyLimiter ocrConcurrencyLimiter) {
        this.pdfParser = new MarkdownPdfParser(pdfHelper, ocrPageExecutor, ocrConcurrencyLimiter);
    }

    public boolean isSupported(String extension) {
        return extension != null && SUPPORTED_EXTENSIONS.contains(extension.toLowerCase());
    }

    /**
     * 解析文件为 Markdown。
     *
     * @param file      已落盘的附件文件
     * @param extension 文件扩展名（不含点，大小写不敏感）
     * @return 结构化 Markdown 文本
     */
    public String parse(File file, String extension) throws Exception {
        if (!isSupported(extension)) {
            throw new IllegalArgumentException("不支持的文件格式: " + extension);
        }
        long startTime = System.currentTimeMillis();
        String result;
        switch (extension.toLowerCase()) {
            case "docx" -> result = docxParser.parse(file);
            case "doc" -> result = docParser.parse(file);
            case "pdf" -> result = pdfParser.parse(file);
            case "pptx" -> result = pptxParser.parse(file);
            case "xlsx" -> result = xlsxParser.parse(file);
            case "txt", "md" -> result = parsePlainText(file);
            default -> throw new IllegalArgumentException("不支持的文件格式: " + extension);
        }
        long elapsed = System.currentTimeMillis() - startTime;
        log.info("附件 Markdown 解析完成: name={}, format={}, chars={}, elapsed={}ms",
                file.getName(), extension, result.length(), elapsed);
        return result;
    }

    private String parsePlainText(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /**
     * 从文件名提取扩展名（不含点，小写）。
     */
    public static String getExtension(String filename) {
        if (StrUtil.isBlank(filename) || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
    }
}
