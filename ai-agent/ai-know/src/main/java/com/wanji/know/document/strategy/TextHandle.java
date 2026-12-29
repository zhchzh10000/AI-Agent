package com.wanji.know.document.strategy;


import cn.hutool.core.util.StrUtil;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractDocumentHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.service.IKbDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
@DocumentHandle(value = DocumentType.TEXT)
@Slf4j
@RequiredArgsConstructor
public class TextHandle extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final IKbDocumentService kbDocumentService;

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        log.info("开始处理 TEXT");
        // 未传 contentFormatted 时用 contentPlain 兜底（接口可将 contentFormatted 视为可选）
        if (StrUtil.isBlank(params.getContentFormatted()) && StrUtil.isNotBlank(params.getContentPlain())) {
            params.setContentFormatted(params.getContentPlain());
        }
        if (StrUtil.isBlank(params.getContentFormatted())) {
            throw new RuntimeException("内容不能为空");
        }
        if (StrUtil.isBlank(params.getContentPlain())) {
            throw new RuntimeException("内容不能为空");
        }
        params.setFileSize((long) params.getContentPlain().getBytes(StandardCharsets.UTF_8).length);
        params.setTotalPages(1);
        List<AiChunks> chunks = new ArrayList<>();
        AiChunks chunk = new AiChunks();
        chunk.setDocumentId(params.getId());
        chunk.setPageNumber(1);
        chunk.setContentFormatted(params.getContentFormatted());
        chunk.setContentPlain(params.getContentPlain());
        KbDocument kDocument = new KbDocument();
        String esContent = chunk.getContentPlain();
        if (StrUtil.isNotBlank(params.getTitle())) {
            esContent = "标题：" + params.getTitle().trim() + "\n" + esContent;
        }
        kDocument.setContent(esContent);
        kDocument.setPageNumber(1);
        kDocument.setStatus(DocumentStatus.ENABLED.getStatus());
        KbDocument kbDocument = kbDocumentService.saveDocument(params.getKnowledgeId(), kDocument);
        chunk.setEsDocId(kbDocument.getId());
        chunks.add(chunk);
        return chunks;
    }
}
