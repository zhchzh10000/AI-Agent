package com.wanji.know.document.strategy;

import com.wanji.know.constant.DocumentType;
import com.wanji.know.config.OcrConcurrencyLimiter;
import com.wanji.know.document.AbstractOfficeHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.document.helper.OfficeHelper;
import com.wanji.know.document.helper.PdfHelper;
import com.wanji.know.document.markdown.MarkdownDocxParser;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.io.File;
import java.util.concurrent.ExecutorService;

@Service
@DocumentHandle(value = DocumentType.DOCX)
@Slf4j
public class DocxHandle extends AbstractOfficeHandleBase {

    @Autowired(required = false)
    private OcrConcurrencyLimiter ocrConcurrencyLimiter;

    public DocxHandle(IKbDocumentService kbDocumentService, PdfHelper pdfHelper,
            @Qualifier("ioIntensiveThreadPool") ExecutorService ioThreadPool,
            @Qualifier("previewTaskExecutor") ExecutorService previewExecutor, AiDocumentsMapper aiDocumentsMapper,
            @Qualifier("ocrPageExecutor") ExecutorService ocrPageExecutor, OfficeHelper officeHelper) {
        super(kbDocumentService, pdfHelper, ioThreadPool, previewExecutor, aiDocumentsMapper, ocrPageExecutor, officeHelper);
    }

    @PostConstruct
    public void initOcrLimiter() {
        setOcrConcurrencyLimiter(ocrConcurrencyLimiter);
    }

    @Override
    protected boolean poiDirect() {
        return true;
    }

    @Override
    protected String parsePoiMarkdown(File file) throws Exception {
        return new MarkdownDocxParser().parse(file);
    }
}
