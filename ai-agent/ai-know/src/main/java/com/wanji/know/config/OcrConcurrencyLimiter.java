package com.wanji.know.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.Semaphore;

/**
 * OCR 并发限制：PDF 多页与附件图片共用，避免压垮远程/本机 OCR 服务。
 * 由 ai.ocr.max-concurrent 控制同时进行 OCR 的个数。
 */
@Component
public class OcrConcurrencyLimiter {

    private final Semaphore semaphore;

    public OcrConcurrencyLimiter(@Value("${ai.ocr.max-concurrent:4}") int maxConcurrent) {
        int n = maxConcurrent > 0 ? maxConcurrent : 4;
        this.semaphore = new Semaphore(n);
    }

    public Semaphore getSemaphore() {
        return semaphore;
    }
}
