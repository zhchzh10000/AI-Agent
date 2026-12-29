package com.wanji.know.document.strategy;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractDocumentHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.document.helper.OfficeHelper;
import com.wanji.know.document.markdown.AttachmentMarkdownParser;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 附件 PPT（旧版 Office）解析处理器（只解析文本内容，不转 HTML，不保存到 ES）。
 *
 * <p>旧版 .ppt 无法用 POI 直解（项目未引入 HSLF），统一走 Gotenberg 转 PDF → {@link AttachmentMarkdownParser}
 * 走 {@code MarkdownPdfParser}（CollectingPdfStripper + 扫描页 Vision OCR）产出结构化 Markdown。
 * PPT 转 PDF 后部分文字可能变为图片，由扫描页 Vision OCR 兜底识别。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Service
@DocumentHandle(value = DocumentType.PPT)
@Slf4j
public class AttachmentPptHandle extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final AttachmentMarkdownParser markdownParser;
    private final OfficeHelper officeHelper;

    public AttachmentPptHandle(AttachmentMarkdownParser markdownParser, OfficeHelper officeHelper) {
        this.markdownParser = markdownParser;
        this.officeHelper = officeHelper;
    }

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        File file = resolveFile(params);
        try {
            String pdfUrl = officeHelper.convertToPdf(file.toPath());
            Path realPdfPath = FileUploadUtils.getRealPath(pdfUrl);
            if (!Files.isRegularFile(realPdfPath)) {
                throw new RuntimeException("Gotenberg 未生成 PDF: " + pdfUrl);
            }
            String md = markdownParser.parse(realPdfPath.toFile(), "pdf");
            return toChunks(md, params);
        } catch (Exception e) {
            log.error("PPT 解析失败: docId={}", params.getId(), e);
            throw new RuntimeException("PPT 解析失败：" + e.getMessage(), e);
        }
    }

    private File resolveFile(AiDocuments params) {
        if (StrUtil.isBlank(params.getFilePath())) {
            throw new RuntimeException("文件不能为空");
        }
        String filePath = params.getFilePath().replaceAll("/+", "/").trim();
        Path realPath = FileUploadUtils.getRealPath(filePath);
        if (!Files.isRegularFile(realPath)) {
            throw new RuntimeException("文件不存在: " + realPath);
        }
        File file = realPath.toFile();
        params.setFileSize(file.length());
        return file;
    }

    private List<AiChunks> toChunks(String markdown, AiDocuments params) {
        List<AiChunks> chunks = new ArrayList<>();
        if (StrUtil.isBlank(markdown)) {
            return chunks;
        }
        AiChunks chunk = new AiChunks();
        chunk.setDocumentId(params.getId());
        chunk.setPageNumber(1);
        chunk.setContentPlain(markdown);
        chunk.setContentFormatted(markdown);
        chunks.add(chunk);
        return chunks;
    }
}
