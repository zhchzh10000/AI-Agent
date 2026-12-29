package com.wanji.know.chat.capability;

/**
 * 单次请求实际使用的对话模型能力快照。
 *
 * @param modelId           实际使用的 ai_model.id，永不为 null
 * @param multimodal        是否为多模态对话模型
 * @param image2TextEnabled 是否已启用 Image2Text 模型
 */
public record ChatModelCapability(
        Long modelId,
        boolean multimodal,
        boolean image2TextEnabled) {
}
