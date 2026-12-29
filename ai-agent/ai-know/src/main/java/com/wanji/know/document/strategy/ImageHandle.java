package com.wanji.know.document.strategy;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractDocumentHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.document.helper.ImageOcrService;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.service.IKbDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 知识库图片文档处理器：OCR 识别文字后写入 chunk 并向量化入库 ES。
 * 支持 jpg、jpeg、png、bmp、gif。
 */
@Service
@DocumentHandle(value = DocumentType.IMAGE)
@Slf4j
@RequiredArgsConstructor
public class ImageHandle extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final ImageOcrService imageOcrService;
    private final IKbDocumentService kbDocumentService;

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        String filePath = params.getFilePath();
        if (StrUtil.isBlank(filePath)) {
            throw new RuntimeException("图片路径不能为空");
        }
        Path realPath = FileUploadUtils.getRealPath(filePath);
        if (!Files.isRegularFile(realPath)) {
            throw new RuntimeException("图片文件不存在: " + realPath);
        }
        File file = realPath.toFile();
        log.info("开始处理图片文档: title={}, path={}", params.getTitle(), filePath);

        String ocrText = imageOcrService.recognize(file);
        if (StrUtil.isBlank(ocrText)) {
            throw new RuntimeException("图片未识别到文字内容，请确认图片清晰且包含文字");
        }

        params.setFileSize((long) ocrText.length());
        params.setTotalPages(1);

        AiChunks chunk = new AiChunks();
        chunk.setDocumentId(params.getId());
        chunk.setPageNumber(1);
        chunk.setContentPlain(ocrText);

        if (params.getKnowledgeId() != null) {
            KbDocument kDocument = new KbDocument();
            String esContent = ocrText;
            if (StrUtil.isNotBlank(params.getTitle())) {
                esContent = "标题：" + params.getTitle().trim() + "\n" + esContent;
            }
            kDocument.setContent(esContent);
            kDocument.setPageNumber(1);
            kDocument.setStatus(DocumentStatus.ENABLED.getStatus());
            KbDocument saved = kbDocumentService.saveDocument(params.getKnowledgeId(), kDocument);
            chunk.setEsDocId(saved.getId());
            kbDocumentService.refreshIndex(params.getKnowledgeId());
        }

        List<AiChunks> chunks = new ArrayList<>();
        chunks.add(chunk);
        return chunks;
    }
}
