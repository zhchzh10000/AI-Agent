package com.wanji.know.document.strategy;

import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractOfficeHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.document.helper.OfficeHelper;
import com.wanji.know.document.helper.PdfHelper;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.concurrent.ExecutorService;

@Service
@DocumentHandle(value = DocumentType.PPT)
@Slf4j
public class PptHandle extends AbstractOfficeHandleBase {


    public PptHandle(IKbDocumentService kbDocumentService, PdfHelper pdfHelper,
            @Qualifier("ioIntensiveThreadPool") ExecutorService ioThreadPool,
            @Qualifier("previewTaskExecutor") ExecutorService previewExecutor, AiDocumentsMapper aiDocumentsMapper,
            @Qualifier("ocrPageExecutor") ExecutorService ocrPageExecutor, OfficeHelper officeHelper) {
        super(kbDocumentService, pdfHelper, ioThreadPool, previewExecutor, aiDocumentsMapper, ocrPageExecutor, officeHelper);
    }
}
