package com.wanji.know.document.strategy;

import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractExcelHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@DocumentHandle(value = DocumentType.XLSX)
@Slf4j
public class XlsxHandle extends AbstractExcelHandleBase {

    public XlsxHandle(IKbDocumentService kbDocumentService) {
        super(kbDocumentService);
    }
}
