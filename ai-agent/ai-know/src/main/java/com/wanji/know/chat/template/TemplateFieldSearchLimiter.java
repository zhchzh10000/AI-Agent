package com.wanji.know.chat.template;

import com.wanji.know.config.ChatTurnConfig;
import org.springframework.stereotype.Component;

import java.util.concurrent.Semaphore;

/**
 * 模板字段级 KB 检索并发限流器：模板可能有几十个字段，逐字段检索需限并发避免压垮 ES/rerank。
 * <p>
 * 复用 {@code OcrConcurrencyLimiter} 同款 Semaphore 模式，并发上限由 {@link ChatTurnConfig#getTemplateFieldConcurrency()} 控制。
 */
@Component
public class TemplateFieldSearchLimiter {

    private final Semaphore semaphore;

    public TemplateFieldSearchLimiter(ChatTurnConfig config) {
        int n = config.getTemplateFieldConcurrency();
        if (n <= 0) {
            n = 5;
        }
        this.semaphore = new Semaphore(n);
    }

    public Semaphore getSemaphore() {
        return semaphore;
    }
}
