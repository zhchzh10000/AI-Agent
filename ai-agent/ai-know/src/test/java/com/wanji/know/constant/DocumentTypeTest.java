package com.wanji.know.constant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentTypeTest {

    @Test
    void imageTypeAcceptsExtensionAndMime() {
        assertTrue(DocumentType.isImageType("png"));
        assertTrue(DocumentType.isImageType(" JPG "));
        assertTrue(DocumentType.isImageType("image/png"));
        assertTrue(DocumentType.isImageType("image/JPEG"));
        assertFalse(DocumentType.isImageType("pdf"));
        assertFalse(DocumentType.isImageType(null));
        assertFalse(DocumentType.isImageType(" "));
    }

    @Test
    void fromTypeNormalizesImageMime() {
        assertEquals(DocumentType.IMAGE, DocumentType.fromType("image/png"));
        assertEquals(DocumentType.IMAGE, DocumentType.fromType("png"));
    }
}
