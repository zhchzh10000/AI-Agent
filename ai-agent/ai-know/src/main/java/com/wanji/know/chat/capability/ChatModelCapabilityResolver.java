package com.wanji.know.chat.capability;

/**
 * 对话模型能力解析：统一“本次实际使用哪个模型、是否多模态、是否可用 OCR”。
 */
public interface ChatModelCapabilityResolver {

    /**
     * 按模型主键解析；{@code aiModelId == null} 表示平台默认 chat 模型。
     * 显式模型不存在、未启用或不是 chat 时抛出明确异常。
     */
    ChatModelCapability resolve(Long aiModelId);

    /**
     * 按会话解析本次实际使用的对话模型。
     *
     * <p>GENERAL 只读取会话创建时的快照模型，客户端传入的 {@code explicitModelId} 不作为依据；
     * 快照为空或失效时回退平台默认模型。普通会话显式模型优先，未指定时使用平台默认模型。</p>
     */
    ChatModelCapability resolveForSession(Long sessionId, Long explicitModelId);
}
