package com.wanji.know.document.helper;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.config.FileProcessingConfig;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfficeHelperConfigTest {

    @Test
    void detectsOfficeConversionConfiguration() {
        FileProcessingConfig config = new FileProcessingConfig();
        OfficeHelper helper = new OfficeHelper(RestClient.builder(), config);

        assertFalse(helper.isConfigured());
        assertThrows(ServiceException.class, () -> helper.convertToPdf(Path.of("legacy.doc")));

        config.getOffice().setUrl("http://gotenberg:3000/forms/libreoffice/convert");
        assertTrue(helper.isConfigured());
    }

    @Test
    void blankOfficeUrlIsNotConfigured() {
        FileProcessingConfig config = new FileProcessingConfig();
        config.getOffice().setUrl("   ");
        OfficeHelper helper = new OfficeHelper(RestClient.builder(), config);

        assertFalse(helper.isConfigured());
    }
}
