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
 * 附件 DOCX 解析处理器（只解析文本内容，不转 HTML，不保存到 ES）。
 *
 * <p>方案 B：POI 直解为结构化 Markdown（保留标题大纲、列表、表格、代码块语义）。不再使用
 * Gotenberg/LibreOffice 兜底，避免引入外部转换服务依赖。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Service
@DocumentHandle(value = DocumentType.DOCX)
@Slf4j
public class AttachmentDocxHandle extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final AttachmentMarkdownParser markdownParser;

    public AttachmentDocxHandle(AttachmentMarkdownParser markdownParser) {
        this.markdownParser = markdownParser;
    }

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        File file = resolveFile(params);
        // POI 直解为 Markdown；失败/为空按解析失败处理，不再回退 Gotenberg→PDF。
        try {
            String md = markdownParser.parse(file, "docx");
            if (StrUtil.isBlank(md)) {
                log.warn("DOCX POI 直解结果为空: docId={}", params.getId());
            }
            return toChunks(md, params);
        } catch (Exception e) {
            log.error("DOCX POI 直解失败: docId={}", params.getId(), e);
            throw new RuntimeException("DOCX 解析失败：" + e.getMessage(), e);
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
