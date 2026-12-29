package com.wanji.know.document.strategy;

import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractPdfHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.document.helper.PdfHelper;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.config.OcrConcurrencyLimiter;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.util.concurrent.ExecutorService;

@Service
@DocumentHandle(value = DocumentType.PDF)
@Slf4j
public class PdfHandle extends AbstractPdfHandleBase {

    @Autowired(required = false)
    private OcrConcurrencyLimiter ocrConcurrencyLimiter;

    public PdfHandle(IKbDocumentService kbDocumentService, PdfHelper pdfHelper,
            @Qualifier("ioIntensiveThreadPool") ExecutorService ioThreadPool,
            @Qualifier("previewTaskExecutor") ExecutorService previewExecutor, AiDocumentsMapper aiDocumentsMapper,
            @Qualifier("ocrPageExecutor") ExecutorService ocrPageExecutor) {
        super(kbDocumentService, pdfHelper, ioThreadPool, previewExecutor, aiDocumentsMapper, ocrPageExecutor);
    }

    @PostConstruct
    public void initOcrLimiter() {
        setOcrConcurrencyLimiter(ocrConcurrencyLimiter);
    }

    @Override
    public String preHandle(AiDocuments params) {
        return params.getFilePath();
    }
}
