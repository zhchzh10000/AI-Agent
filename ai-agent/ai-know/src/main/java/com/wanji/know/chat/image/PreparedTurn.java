package com.wanji.know.chat.image;

import org.springframework.ai.content.Media;

import java.util.List;

/**
 * 当前轮附件分流结果。
 *
 * @param originalAttachmentIds   原始附件 ID（含图片），用于消息绑定、历史展示、缓存 key
 * @param documentAttachmentIds   进入文本管线的附件 ID：文档 + 非多模态模式下的图片
 * @param images                  当前轮需要注入当前 UserMessage 的图片 Media
 */
public record PreparedTurn(
        List<Long> originalAttachmentIds,
        List<Long> documentAttachmentIds,
        List<Media> images) {

    public static PreparedTurn empty() {
        return new PreparedTurn(List.of(), List.of(), List.of());
    }

    public boolean hasImages() {
        return images != null && !images.isEmpty();
    }
}
