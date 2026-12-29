package com.wanji.know.model;


import com.wanji.know.model.rerank.RerankModel;
import com.wanji.know.model.speech.SpeechToTextModel;
import com.wanji.know.service.IWebSearchService;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;

public interface ModelManager {

    EmbeddingModel getEmbeddingModel();

    ChatModel getImage2TextModel();

    /**
     * 是否存在已启用的 Image2Text 模型；不抛异常，供上传校验与可选能力判断。
     */
    boolean hasImage2TextModel();

    RerankModel getRerankModel();

    /**
     * 已开启 Rerank 模型时返回实例；未配置或未开启时返回 null，不抛异常（供混合检索等可选能力使用）。
     */
    RerankModel getRerankModelIfAvailable();

    Object getChatModel();

    /**
     * 按模型主键获取对话模型实例：优先使用已加载的多路缓存；
     * {@code aiModelId == null} 时等同于 {@link #getChatModel()}（取当前已启用且已加载的默认一路，一般为最小 id）。
     */
    Object getChatModel(Long aiModelId);

    /**
     * 图片识别专用 ChatModel：OpenAI/vLLM 兼容模型使用独立超时与有限重试；
     * 其它 provider 回退共享 ChatModel。
     */
    default ChatModel getVisionChatModel(Long aiModelId) {
        return (ChatModel) getChatModel(aiModelId);
    }

    /**
     * 对话模型是否已在当前进程加载且与库中 update_time 一致。
     * {@code aiModelId == null} 表示默认对话模型（第一条已启用的 chat）。
     */
    boolean isChatModelCached(Long aiModelId);

    /**
     * 技能立即使用页：专用对话模型（模型管理 {@code model_type=skill}），与默认 {@link #getChatModel()} 隔离。
     */
    Object getSkillChatModel();

    Object getSkillChatModel(Long aiModelId);

    boolean isSkillChatModelCached(Long aiModelId);

    /** 技能模型 config 中 maxContextChars（与 Chat 同源字段），用于多轮历史截断。 */
    int getSkillChatModelMaxContextChars(Long aiModelId);

    /**
     * 获取已加载的联网检索模型（与 chat/embedding 相同，由模型管理配置、启动时加载、仅一个生效）
     * 无配置或未开启时返回 null
     */
    IWebSearchService getWebSearchService();

    /**
     * 语音转文字（模型管理 {@code speech2text}）；未配置或未开启时返回 null。
     */
    SpeechToTextModel getSpeechToTextModelIfAvailable();

    Object createModel(CreateModel createModel) throws Exception;

    /**
     * 按模型类型重新加载工厂缓存（从数据库）。管理端保存时调用；其它实例依赖 get* 时 update_time 校验自动刷新。
     *
     * @param modelType embedding 或 chat
     */
    void reloadModel(String modelType);

    /**
     * 当前 Chat 模型允许的上下文最大字符数（用于历史消息截断，避免超出模型 context 上限）。
     * 实现类可从 ai_model 的 config JSON 中读取 maxContextChars；未配置时使用默认值。
     *
     * @return 最大上下文字符数，默认 12000（约 4000 token）
     */
    default int getChatModelMaxContextChars() {
        return getChatModelMaxContextChars(null);
    }

    /**
     * 按对话模型主键解析 config 中的 maxContextChars；{@code aiModelId == null} 时对默认已加载 Chat 模型解析。
     * 技能模型使用 {@link #getSkillChatModelMaxContextChars(Long)}。
     */
    int getChatModelMaxContextChars(Long aiModelId);

    /**
     * 当前 Chat 模型的 token 上下文容量。
     * 优先读取 ai_model.config.maxContextTokens；未配置时默认 262144（256K）。
     */
    default int getChatModelMaxContextTokens() {
        return getChatModelMaxContextTokens(null);
    }

    /**
     * 按对话模型主键解析 config 中的 maxContextTokens；未配置时默认 262144（256K）。
     */
    int getChatModelMaxContextTokens(Long aiModelId);

    /**
     * 混合检索调用 Rerank 前最多送入的段落数（顺序截断），来自「模型管理」中 Rerank 模型的 config JSON：{@code maxRerankCandidates}。
     * ≤0 表示不截断。未配置或未加载 Rerank 时使用实现类默认值（通常为 32）。
     */
    int getRerankMaxCandidates();

    /**
     * 混合检索在 Rerank API 返回后，对 {@code relevanceScore} 的最小阈值（含等于）。
     * 返回 {@link Double#NaN} 表示不按分数过滤；实现类也可约定 config 中未配置或 {@code rerank_min_score≤0} 时为不过滤。
     */
    default double getRerankMinScore() {
        return Double.NaN;
    }
}
