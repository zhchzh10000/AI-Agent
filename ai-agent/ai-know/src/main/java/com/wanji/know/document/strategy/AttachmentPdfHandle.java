package com.wanji.know.document.strategy;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractDocumentHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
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
 * 附件 PDF 解析处理器（只解析文本内容，不转 HTML，不保存到 ES）。
 *
 * <p>方案 B：用 {@link AttachmentMarkdownParser} 走 {@code MarkdownPdfParser}——
 * {@code CollectingPdfStripper} 对文本层做坐标反推（标题/表格/代码块/列表），扫描页走现有 Vision OCR 兜底。
 * 不再经过 {@code AbstractPdfHandleBase.clean()} 的 {@code replaceAll("\\s+","")} 抹平，保留结构。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Service
@DocumentHandle(value = DocumentType.PDF)
@Slf4j
public class AttachmentPdfHandle extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final AttachmentMarkdownParser markdownParser;

    public AttachmentPdfHandle(AttachmentMarkdownParser markdownParser) {
        this.markdownParser = markdownParser;
    }

    @Override
    public List<AiChunks> execute(AiDocuments params) {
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

        String md;
        try {
            md = markdownParser.parse(file, "pdf");
        } catch (Exception e) {
            log.error("PDF 解析失败: docId={}", params.getId(), e);
            throw new RuntimeException("PDF 解析失败：" + e.getMessage(), e);
        }
        return toChunks(md, params);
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
