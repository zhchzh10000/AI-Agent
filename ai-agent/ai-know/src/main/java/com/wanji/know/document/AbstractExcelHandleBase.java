package com.wanji.know.document;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.document.excel.ExcelStructuredExtractor;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.exception.NullDocumentException;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Excel（xls/xlsx）结构化解析入库：POI 读表 → 文本切块 → {@link IKbDocumentService#saveDocumentsBulk}，
 * 不再走 LibreOffice 转 PDF。
 */
@Slf4j
public abstract class AbstractExcelHandleBase extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final IKbDocumentService kbDocumentService;

    @Value("${ai.kb.excel.max-rows-per-sheet:50000}")
    private int excelMaxRowsPerSheet;

    @Value("${ai.kb.excel.max-columns:256}")
    private int excelMaxColumns;

    @Value("${ai.kb.excel.max-chars-per-row:8000}")
    private int excelMaxCharsPerRow;

    @Value("${ai.kb.excel.max-chunks-per-document:512}")
    private int excelMaxChunksPerDocument;

    @Value("${ai.kb.excel.chunk-max-chars:3800}")
    private int excelChunkMaxChars;

    @Value("${ai.kb.excel.sheet-max-chars:600000}")
    private long excelSheetMaxChars;

    protected AbstractExcelHandleBase(IKbDocumentService kbDocumentService) {
        this.kbDocumentService = kbDocumentService;
    }

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        log.info("开始处理 Excel 文档（结构化解析） title={}, docId={}, type={}",
                params.getTitle(), params.getId(), params.getDocType());
        if (StrUtil.isBlank(params.getFilePath())) {
            throw new RuntimeException("文件不能为空");
        }
        String filePath = params.getFilePath().replaceAll("/+", "/").trim();
        Path realPath = FileUploadUtils.getRealPath(filePath);
        if (!Files.isRegularFile(realPath)) {
            log.error("{}-{} Excel 文件不存在:{}", params.getTitle(), params.getId(), realPath);
            throw new RuntimeException("文件不存在");
        }
        File file = realPath.toFile();
        params.setFileSize(file.length());

        ExcelStructuredExtractor.Limits limits = new ExcelStructuredExtractor.Limits(
                Math.max(1, excelMaxRowsPerSheet),
                Math.max(1, excelMaxColumns),
                Math.max(256, excelMaxCharsPerRow),
                Math.max(1, excelMaxChunksPerDocument),
                Math.max(512, excelChunkMaxChars),
                Math.max(10_000L, excelSheetMaxChars));

        List<String> chunkBodies;
        try {
            chunkBodies = ExcelStructuredExtractor.extractChunks(file, limits);
        } catch (Exception e) {
            log.error("Excel 解析失败 docId={}, path={}", params.getId(), realPath, e);
            throw new RuntimeException("Excel 文档解析失败", e);
        }

        List<AiChunks> chunks = new ArrayList<>();
        List<KbDocument> pendingKbBatch = new ArrayList<>();
        List<AiChunks> pendingChunksForKb = new ArrayList<>();

        int seq = 1;
        for (String raw : chunkBodies) {
            String plain = normalizeChunkBody(raw);
            if (StrUtil.isBlank(plain)) {
                continue;
            }

            AiChunks chunk = new AiChunks();
            chunk.setDocumentId(params.getId());
            chunk.setPageNumber(seq++);
            chunk.setContentPlain(plain);
            chunk.setContentFormatted(plain);
            chunks.add(chunk);

            if (params.getKnowledgeId() != null) {
                KbDocument kDocument = new KbDocument();
                String esContent = plain;
                if (StrUtil.isNotBlank(params.getTitle())) {
                    esContent = "标题：" + params.getTitle().trim() + "\n" + esContent;
                }
                kDocument.setContent(esContent);
                kDocument.setPageNumber(chunk.getPageNumber());
                kDocument.setStatus(DocumentStatus.ENABLED.getStatus());
                pendingKbBatch.add(kDocument);
                pendingChunksForKb.add(chunk);
            }
        }

        if (chunks.isEmpty()) {
            throw new NullDocumentException("Excel 文档无有效文本内容");
        }

        params.setTotalPages(chunks.size());

        if (params.getKnowledgeId() != null && !pendingKbBatch.isEmpty()) {
            kbDocumentService.saveDocumentsBulk(params.getKnowledgeId(), pendingKbBatch);
            for (int j = 0; j < pendingKbBatch.size(); j++) {
                pendingChunksForKb.get(j).setEsDocId(pendingKbBatch.get(j).getId());
            }
            kbDocumentService.refreshIndex(params.getKnowledgeId());
        }

        log.info("Excel 文档处理完成 docId={}, chunks={}, kb={}, path={}",
                params.getId(), chunks.size(), params.getKnowledgeId() != null, realPath);

        return chunks;
    }

    private static String normalizeChunkBody(String raw) {
        if (StrUtil.isBlank(raw)) {
            return "";
        }
        return raw.replaceAll("\n{3,}", "\n\n").trim();
    }
}
