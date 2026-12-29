package com.wanji.know.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "file")
public class FileProcessingConfig {

    private Dify dify = new Dify();
    private Pdf pdf = new Pdf();
    private Office office = new Office();

    private String downloadUrl;

    @Data
    public static class Dify {
        private String url;
        private String token;
    }

    @Data
    public static class Pdf {
        private String url;
    }


    @Data
    public static class Office {
        private String url;
    }
}
