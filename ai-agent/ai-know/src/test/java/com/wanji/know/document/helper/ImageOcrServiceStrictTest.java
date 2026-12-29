package com.wanji.know.document.helper;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.model.ModelManager;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ImageOcrServiceStrictTest {

    @Test
    void chatAttachmentOcrWithoutModelThrowsExplicitError() {
        ModelManager modelManager = mock(ModelManager.class);
        when(modelManager.hasImage2TextModel()).thenReturn(false);
        ImageOcrService service = new ImageOcrService();
        ReflectionTestUtils.setField(service, "modelManager", modelManager);

        ServiceException ex = assertThrows(ServiceException.class,
            () -> service.recognizeForChatAttachment(new File("missing.png")));
        assertTrue(ex.getMessage().contains("未启用 OCR"));
    }

    @Test
    void sharedRecognizeWithoutModelKeepsLenientBehavior() {
        ModelManager modelManager = mock(ModelManager.class);
        when(modelManager.hasImage2TextModel()).thenReturn(false);
        ImageOcrService service = new ImageOcrService();
        ReflectionTestUtils.setField(service, "modelManager", modelManager);

        // PDF 扫描页/知识库图片走非严格入口：无模型时返回空，不抛异常
        assertEquals("", service.recognize(new File("missing.png")));
    }
}
