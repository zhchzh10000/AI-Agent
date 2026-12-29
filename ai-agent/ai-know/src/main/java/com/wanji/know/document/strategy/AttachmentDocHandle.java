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
 * 附件 DOC（旧版 Office）解析处理器（只解析文本内容，不转 HTML，不保存到 ES）。
 *
 * <p>方案：用 {@link AttachmentMarkdownParser} 走 {@code MarkdownDocParser}——
 * HWPF 直解 .doc，按 Word 表格单元格边界输出标准 Markdown 表格，空单元格显式占位，
 * 保留「响应报价」空列等结构，避免「.doc→PDF→坐标反推」链路把空列合并/丢失导致模型误读。
 * 不再经过 {@code AbstractPdfHandleBase.clean()} 的 {@code replaceAll("\\s+","")} 抹平，保留结构。</p>
 *
 * @author wanji
 * @date 2026-08-18
 */
@Service
@DocumentHandle(value = DocumentType.DOC)
@Slf4j
public class AttachmentDocHandle extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final AttachmentMarkdownParser markdownParser;

    public AttachmentDocHandle(AttachmentMarkdownParser markdownParser) {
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
            md = markdownParser.parse(file, "doc");
        } catch (Exception e) {
            log.error("DOC 解析失败: docId={}", params.getId(), e);
            throw new RuntimeException("DOC 解析失败：" + e.getMessage(), e);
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
