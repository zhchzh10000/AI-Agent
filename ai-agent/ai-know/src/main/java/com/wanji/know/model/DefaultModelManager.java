package com.wanji.know.model;

import com.wanji.common.exception.base.BaseException;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.domain.AiModel;
import com.wanji.know.mapper.AiModelMapper;
import cn.hutool.core.collection.CollUtil;
import com.wanji.know.model.rerank.RerankModel;
import com.wanji.know.model.speech.SpeechToTextModel;
import com.wanji.know.service.IWebSearchService;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * 模型管理器：JVM 内缓存 Spring AI Client；Chat 按 ai_model.id 多路缓存，其它类型取第一条启用记录。
 * 多实例下不做 Redis 同步：每次 {@code get*} 时用 {@code ai_model.update_time} 校验，过期则单条重建。
 *
 * @author wanji
 * @date 2026-02-11
 */
@Service
@Slf4j
@Order(100)
public class DefaultModelManager implements ModelManager, ApplicationContextAware, ApplicationRunner {

    /** 未配置 maxContextTokens 时的默认模型上下文 token 容量。 */
    private static final int DEFAULT_CHAT_MAX_CONTEXT_TOKENS = 524_288;

    private ApplicationContext applicationContext;
    private final AiModelMapper aiModelMapper;

    private volatile TimedModelCache embeddingCache;
    /** 已启用的多路 Chat，key = ai_model.id */
    private final ConcurrentSkipListMap<Long, TimedModelCache> chatModelsById = new ConcurrentSkipListMap<>();

    /** 图片识别专用 Chat（独立超时/重试），key = ai_model.id */
    private final ConcurrentSkipListMap<Long, TimedModelCache> visionChatModelsById = new ConcurrentSkipListMap<>();
    /** 技能问答专用 Chat，key = ai_model.id，model_type = skill（业务主路径为 HTTP 直连，此处仅兼容旧 API） */
    private final ConcurrentSkipListMap<Long, TimedModelCache> skillChatModelsById = new ConcurrentSkipListMap<>();
    private volatile TimedModelCache image2TextCache;
    private volatile TimedModelCache rerankCache;
    /** 来自当前已启用 Rerank 的 ai_model.config（maxRerankCandidates），混合检索 Rerank 截断用 */
    private volatile int rerankMaxCandidates = 32;
    /** 来自 config：rerank_min_score / rerankMinScore；{@link Double#NaN} 表示混合检索不按 Rerank 分数过滤 */
    private volatile double rerankMinScore = Double.NaN;
    private volatile TimedModelCache webSearchCache;
    private volatile TimedModelCache speech2TextCache;

    private final Object embedLock = new Object();
    private final Object chatLock = new Object();
    private final Object image2TextLock = new Object();
    private final Object rerankLock = new Object();
    private final Object webSearchLock = new Object();
    private final Object speech2TextLock = new Object();
    private final Object skillChatLock = new Object();

    public DefaultModelManager(AiModelMapper aiModelMapper) {
        this.aiModelMapper = aiModelMapper;
    }

    /** 带版本戳的 JVM 缓存项，{@code updateTimeMillis} 与 {@link AiModel#getUpdateTime()} 对齐。 */
    private static final class TimedModelCache {
        final Object instance;
        final long sourceModelId;
        final long updateTimeMillis;
        final Integer maxContextChars;
        final Integer maxContextTokens;

        TimedModelCache(Object instance, AiModel model, Integer maxContextChars, Integer maxContextTokens) {
            this.instance = instance;
            this.sourceModelId = model.getId();
            this.updateTimeMillis = modelUpdateEpoch(model);
            this.maxContextChars = maxContextChars;
            this.maxContextTokens = maxContextTokens;
        }
    }

    private static long modelUpdateEpoch(AiModel model) {
        if (model == null) {
            return 0L;
        }
        Date updated = model.getUpdateTime();
        if (updated != null) {
            return updated.getTime();
        }
        Date created = model.getCreateTime();
        return created != null ? created.getTime() : 0L;
    }

    private static boolean isCacheFresh(TimedModelCache cache, AiModel current) {
        if (cache == null || current == null || current.getId() == null) {
            return false;
        }
        return cache.sourceModelId == current.getId().longValue()
                && cache.updateTimeMillis == modelUpdateEpoch(current);
    }

    private AiModel firstEnabledModel(ModelType modelType) {
        List<AiModel> enabled = aiModelMapper.selectEnabledListByModelType(modelType.getValue());
        return CollUtil.isEmpty(enabled) ? null : enabled.get(0);
    }

    private static boolean isModelEnabled(AiModel model, ModelType expectedType) {
        return model != null
                && "1".equals(StrUtil.nullToEmpty(model.getStatus()))
                && expectedType.getValue().equalsIgnoreCase(StrUtil.nullToEmpty(model.getModelType()));
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
    }

    @Override
    public void run(ApplicationArguments args) {
        warmUpSpringAiEmbeddingDimensions();
        log.info("ModelManager 就绪：模型按需加载，访问时校验 ai_model.update_time 自动刷新");
    }

    /**
     * 预热 Spring AI 嵌入基类 {@code AbstractEmbeddingModel} 的静态初始化。
     * 其 {@code <clinit>} 通过 {@code ClassPathResource}（依赖线程上下文类加载器）加载
     * {@code embedding/embedding-model-dimensions.properties}；若首次初始化发生在
     * {@code ForkJoinPool.commonPool} 等异步线程，打 fat jar 后其上下文类加载器看不到
     * {@code BOOT-INF/lib} 嵌套 jar 内的资源，直接抛
     * {@code IllegalStateException: the embedding dimensions properties file must exist}。
     * 在启动主线程（上下文类加载器为 LaunchedClassLoader）提前触发一次，后续异步线程复用即可。
     * IDE 平铺 classpath 下本操作无副作用。
     */
    private void warmUpSpringAiEmbeddingDimensions() {
        try {
            Class.forName("org.springframework.ai.embedding.AbstractEmbeddingModel", true,
                    DefaultModelManager.class.getClassLoader());
            log.info("Spring AI 嵌入基类预热完成（embedding-model-dimensions 已加载）");
        } catch (Throwable e) {
            log.warn("Spring AI 嵌入基类预热失败，embedding 首次调用可能报错: {}", e.toString());
        }
    }

    @Override
    public EmbeddingModel getEmbeddingModel() {
        synchronized (embedLock) {
            AiModel current = firstEnabledModel(ModelType.EMBEDDING);
            if (current == null) {
                embeddingCache = null;
                throw new BaseException("当前无已开启的 Embedding 模型，请在模型管理中配置并开启");
            }
            if (isCacheFresh(embeddingCache, current)) {
                return (EmbeddingModel) embeddingCache.instance;
            }
            try {
                Object instance = createModel(toCreateModel(current));
                embeddingCache = new TimedModelCache(instance, current, null, null);
                log.info("Embedding 模型已加载: {} {}", current.getProviderName(), current.getModelName());
                return (EmbeddingModel) instance;
            } catch (Exception e) {
                embeddingCache = null;
                throw new BaseException("加载 Embedding 模型失败: " + e.getMessage());
            }
        }
    }

    @Override
    public ChatModel getImage2TextModel() {
        synchronized (image2TextLock) {
            AiModel current = firstEnabledModel(ModelType.IMAGE2TEXT);
            if (current == null) {
                image2TextCache = null;
                throw new BaseException("当前无已开启的 Image2Text 模型，请在模型管理中配置并开启");
            }
            if (isCacheFresh(image2TextCache, current)) {
                return (ChatModel) image2TextCache.instance;
            }
            try {
                Object instance = createModel(toCreateModel(current));
                image2TextCache = new TimedModelCache(instance, current, null, null);
                log.info("Image2Text 模型已加载: {} {}", current.getProviderName(), current.getModelName());
                return (ChatModel) instance;
            } catch (Exception e) {
                image2TextCache = null;
                throw new BaseException("加载 Image2Text 模型失败: " + e.getMessage());
            }
        }
    }

    @Override
    public boolean hasImage2TextModel() {
        return CollUtil.isNotEmpty(
                aiModelMapper.selectEnabledListByModelType(ModelType.IMAGE2TEXT.getValue()));
    }

    @Override
    public RerankModel getRerankModel() {
        synchronized (rerankLock) {
            AiModel current = firstEnabledModel(ModelType.RERANK);
            if (current == null) {
                rerankCache = null;
                rerankMaxCandidates = 32;
                rerankMinScore = Double.NaN;
                throw new BaseException("当前无已开启的 Rerank 模型，请在模型管理中配置并开启");
            }
            if (isCacheFresh(rerankCache, current)) {
                return (RerankModel) rerankCache.instance;
            }
            try {
                Object instance = createModel(toCreateModel(current));
                rerankCache = new TimedModelCache(instance, current, null, null);
                rerankMaxCandidates = parseRerankMaxCandidates(current.getConfig());
                rerankMinScore = parseRerankMinScore(current.getConfig());
                log.info("Rerank 模型已加载: {} {}", current.getProviderName(), current.getModelName());
                return (RerankModel) instance;
            } catch (Exception e) {
                rerankCache = null;
                rerankMaxCandidates = 32;
                rerankMinScore = Double.NaN;
                throw new BaseException("加载 Rerank 模型失败: " + e.getMessage());
            }
        }
    }

    @Override
    public RerankModel getRerankModelIfAvailable() {
        synchronized (rerankLock) {
            AiModel current = firstEnabledModel(ModelType.RERANK);
            if (current == null) {
                rerankCache = null;
                rerankMaxCandidates = 32;
                rerankMinScore = Double.NaN;
                return null;
            }
            if (isCacheFresh(rerankCache, current)) {
                return (RerankModel) rerankCache.instance;
            }
            try {
                Object instance = createModel(toCreateModel(current));
                rerankCache = new TimedModelCache(instance, current, null, null);
                rerankMaxCandidates = parseRerankMaxCandidates(current.getConfig());
                rerankMinScore = parseRerankMinScore(current.getConfig());
                log.info("Rerank 模型已加载: {} {}", current.getProviderName(), current.getModelName());
                return (RerankModel) instance;
            } catch (Exception e) {
                log.warn("加载 Rerank 模型失败: {}", e.getMessage());
                rerankCache = null;
                rerankMaxCandidates = 32;
                rerankMinScore = Double.NaN;
                return null;
            }
        }
    }

    @Override
    public Object getChatModel() {
        return getChatModel(null);
    }

    @Override
    public Object getChatModel(Long aiModelId) {
        if (aiModelId != null) {
            return getChatModelById(aiModelId);
        }
        AiModel defaultModel = firstEnabledModel(ModelType.CHAT);
        if (defaultModel == null) {
            throw new BaseException("当前无已开启的 Chat 模型，请在模型管理中配置并开启");
        }
        return getChatModelById(defaultModel.getId());
    }

    private Object getChatModelById(Long aiModelId) {
        TimedModelCache cached = chatModelsById.get(aiModelId);
        AiModel current = aiModelMapper.selectById(aiModelId);
        if (!isModelEnabled(current, ModelType.CHAT)) {
            chatModelsById.remove(aiModelId);
            throw new BaseException("指定的对话模型不存在或未启用");
        }
        if (isCacheFresh(cached, current)) {
            return cached.instance;
        }
        synchronized (chatLock) {
            cached = chatModelsById.get(aiModelId);
            current = aiModelMapper.selectById(aiModelId);
            if (!isModelEnabled(current, ModelType.CHAT)) {
                chatModelsById.remove(aiModelId);
                throw new BaseException("指定的对话模型不存在或未启用");
            }
            if (isCacheFresh(cached, current)) {
                return cached.instance;
            }
            try {
                TimedModelCache entry = buildChatCacheEntry(current);
                chatModelsById.put(aiModelId, entry);
                log.info("Chat 模型已加载 id={}: {} {}", aiModelId, current.getProviderName(), current.getModelName());
                return entry.instance;
            } catch (Exception e) {
                chatModelsById.remove(aiModelId);
                throw new BaseException("加载对话模型失败: " + e.getMessage());
            }
        }
    }

    private TimedModelCache buildChatCacheEntry(AiModel model) throws Exception {
        Object instance = createModel(toCreateModel(model));
        return new TimedModelCache(instance, model, parseMaxContextChars(model.getConfig()), parseMaxContextTokens(model.getConfig()));
    }

    @Override
    public ChatModel getVisionChatModel(Long aiModelId) {
        if (aiModelId == null) {
            return (ChatModel) getChatModel(null);
        }
        TimedModelCache cached = visionChatModelsById.get(aiModelId);
        AiModel current = aiModelMapper.selectById(aiModelId);
        if (!isModelEnabled(current, ModelType.CHAT)) {
            visionChatModelsById.remove(aiModelId);
            return (ChatModel) getChatModel(aiModelId);
        }
        if (isCacheFresh(cached, current)) {
            return (ChatModel) cached.instance;
        }
        synchronized (chatLock) {
            cached = visionChatModelsById.get(aiModelId);
            current = aiModelMapper.selectById(aiModelId);
            if (isCacheFresh(cached, current)) {
                return (ChatModel) cached.instance;
            }
            try {
                TimedModelCache entry = buildVisionCacheEntry(current);
                visionChatModelsById.put(aiModelId, entry);
                return (ChatModel) entry.instance;
            } catch (Exception e) {
                visionChatModelsById.remove(aiModelId);
                log.warn("加载图片识别专用模型失败，回退共享模型 id={}: {}", aiModelId, e.getMessage());
                return (ChatModel) getChatModel(aiModelId);
            }
        }
    }

    private TimedModelCache buildVisionCacheEntry(AiModel model) throws Exception {
        CreateModel createModel = toCreateModel(model);
        JSONObject config = StrUtil.isBlank(createModel.getConfig())
                ? new JSONObject() : JSONUtil.parseObj(createModel.getConfig());
        // 模型工厂识别该标记后使用独立 HTTP 超时与有限重试；不写入 ai_model。
        config.set("__visionCaller", true);
        createModel.setConfig(config.toString());
        Object instance = createModel(createModel);
        return new TimedModelCache(instance, model,
                parseMaxContextChars(model.getConfig()), parseMaxContextTokens(model.getConfig()));
    }

    @Override
    public boolean isChatModelCached(Long aiModelId) {
        if (aiModelId != null) {
            TimedModelCache cached = chatModelsById.get(aiModelId);
            if (cached == null) {
                return false;
            }
            AiModel current = aiModelMapper.selectById(aiModelId);
            return isModelEnabled(current, ModelType.CHAT) && isCacheFresh(cached, current);
        }
        AiModel defaultModel = firstEnabledModel(ModelType.CHAT);
        if (defaultModel == null) {
            return false;
        }
        TimedModelCache cached = chatModelsById.get(defaultModel.getId());
        return isCacheFresh(cached, defaultModel);
    }

    @Override
    public int getChatModelMaxContextChars(Long aiModelId) {
        final int fallback = 12000;
        if (aiModelId != null) {
            TimedModelCache cached = chatModelsById.get(aiModelId);
            AiModel current = aiModelMapper.selectById(aiModelId);
            if (isCacheFresh(cached, current) && cached.maxContextChars != null) {
                return cached.maxContextChars;
            }
            getChatModel(aiModelId);
            TimedModelCache loaded = chatModelsById.get(aiModelId);
            return loaded != null && loaded.maxContextChars != null ? loaded.maxContextChars : fallback;
        }
        getChatModel(null);
        AiModel defaultModel = firstEnabledModel(ModelType.CHAT);
        if (defaultModel == null) {
            return fallback;
        }
        TimedModelCache loaded = chatModelsById.get(defaultModel.getId());
        return loaded != null && loaded.maxContextChars != null ? loaded.maxContextChars : fallback;
    }

    @Override
    public int getChatModelMaxContextTokens(Long aiModelId) {
        final int fallback = DEFAULT_CHAT_MAX_CONTEXT_TOKENS;
        if (aiModelId != null) {
            TimedModelCache cached = chatModelsById.get(aiModelId);
            AiModel current = aiModelMapper.selectById(aiModelId);
            if (isCacheFresh(cached, current) && cached.maxContextTokens != null) {
                return cached.maxContextTokens;
            }
            getChatModel(aiModelId);
            TimedModelCache loaded = chatModelsById.get(aiModelId);
            return loaded != null && loaded.maxContextTokens != null
                    ? loaded.maxContextTokens : fallback;
        }
        getChatModel(null);
        AiModel defaultModel = firstEnabledModel(ModelType.CHAT);
        if (defaultModel == null) {
            return fallback;
        }
        TimedModelCache loaded = chatModelsById.get(defaultModel.getId());
        return loaded != null && loaded.maxContextTokens != null
                ? loaded.maxContextTokens : fallback;
    }

    @Override
    public Object getSkillChatModel() {
        return getSkillChatModel(null);
    }

    @Override
    public Object getSkillChatModel(Long aiModelId) {
        if (aiModelId != null) {
            return getSkillChatModelById(aiModelId);
        }
        AiModel defaultModel = firstEnabledModel(ModelType.SKILL);
        if (defaultModel == null) {
            throw new BaseException("当前无已开启的技能模型（model_type=skill），请在模型管理中配置并开启");
        }
        return getSkillChatModelById(defaultModel.getId());
    }

    private Object getSkillChatModelById(Long aiModelId) {
        TimedModelCache cached = skillChatModelsById.get(aiModelId);
        AiModel current = aiModelMapper.selectById(aiModelId);
        if (!isModelEnabled(current, ModelType.SKILL)) {
            skillChatModelsById.remove(aiModelId);
            throw new BaseException("指定的技能模型不存在或未启用");
        }
        if (isCacheFresh(cached, current)) {
            return cached.instance;
        }
        synchronized (skillChatLock) {
            cached = skillChatModelsById.get(aiModelId);
            current = aiModelMapper.selectById(aiModelId);
            if (!isModelEnabled(current, ModelType.SKILL)) {
                skillChatModelsById.remove(aiModelId);
                throw new BaseException("指定的技能模型不存在或未启用");
            }
            if (isCacheFresh(cached, current)) {
                return cached.instance;
            }
            try {
                TimedModelCache entry = buildSkillCacheEntry(current);
                skillChatModelsById.put(aiModelId, entry);
                log.info("Skill 模型已加载 id={}: {} {}", aiModelId, current.getProviderName(), current.getModelName());
                return entry.instance;
            } catch (Exception e) {
                skillChatModelsById.remove(aiModelId);
                throw new BaseException("加载技能模型失败: " + e.getMessage());
            }
        }
    }

    private TimedModelCache buildSkillCacheEntry(AiModel model) throws Exception {
        Object instance = createModel(toCreateModel(model));
        return new TimedModelCache(instance, model, parseMaxContextChars(model.getConfig()), parseMaxContextTokens(model.getConfig()));
    }

    @Override
    public boolean isSkillChatModelCached(Long aiModelId) {
        if (aiModelId != null) {
            TimedModelCache cached = skillChatModelsById.get(aiModelId);
            if (cached == null) {
                return false;
            }
            AiModel current = aiModelMapper.selectById(aiModelId);
            return isModelEnabled(current, ModelType.SKILL) && isCacheFresh(cached, current);
        }
        AiModel defaultModel = firstEnabledModel(ModelType.SKILL);
        if (defaultModel == null) {
            return false;
        }
        TimedModelCache cached = skillChatModelsById.get(defaultModel.getId());
        return isCacheFresh(cached, defaultModel);
    }

    @Override
    public int getSkillChatModelMaxContextChars(Long aiModelId) {
        final int fallback = 12000;
        if (aiModelId != null) {
            TimedModelCache cached = skillChatModelsById.get(aiModelId);
            AiModel current = aiModelMapper.selectById(aiModelId);
            if (isCacheFresh(cached, current) && cached.maxContextChars != null) {
                return cached.maxContextChars;
            }
            getSkillChatModel(aiModelId);
            TimedModelCache loaded = skillChatModelsById.get(aiModelId);
            return loaded != null && loaded.maxContextChars != null ? loaded.maxContextChars : fallback;
        }
        getSkillChatModel(null);
        AiModel defaultModel = firstEnabledModel(ModelType.SKILL);
        if (defaultModel == null) {
            return fallback;
        }
        TimedModelCache loaded = skillChatModelsById.get(defaultModel.getId());
        return loaded != null && loaded.maxContextChars != null ? loaded.maxContextChars : fallback;
    }

    @Override
    public IWebSearchService getWebSearchService() {
        synchronized (webSearchLock) {
            AiModel current = firstEnabledModel(ModelType.WEB_SEARCH);
            if (current == null) {
                webSearchCache = null;
                return null;
            }
            if (isCacheFresh(webSearchCache, current)) {
                return (IWebSearchService) webSearchCache.instance;
            }
            try {
                Object instance = createModel(toCreateModel(current));
                webSearchCache = new TimedModelCache(instance, current, null, null);
                log.info("WebSearch 模型已加载: {} {}", current.getProviderName(), current.getModelName());
                return (IWebSearchService) instance;
            } catch (Exception e) {
                log.warn("加载 WebSearch 模型失败: {}", e.getMessage());
                webSearchCache = null;
                return null;
            }
        }
    }

    @Override
    public SpeechToTextModel getSpeechToTextModelIfAvailable() {
        synchronized (speech2TextLock) {
            AiModel current = firstEnabledModel(ModelType.SPEECH2TEXT);
            if (current == null) {
                speech2TextCache = null;
                return null;
            }
            if (isCacheFresh(speech2TextCache, current)) {
                return (SpeechToTextModel) speech2TextCache.instance;
            }
            try {
                Object instance = createModel(toCreateModel(current));
                speech2TextCache = new TimedModelCache(instance, current, null, null);
                log.info("Speech2Text 模型已加载: {} {}", current.getProviderName(), current.getModelName());
                return (SpeechToTextModel) instance;
            } catch (Exception e) {
                log.warn("加载 Speech2Text 模型失败: {}", e.getMessage());
                speech2TextCache = null;
                return null;
            }
        }
    }

    @Override
    public int getRerankMaxCandidates() {
        return rerankMaxCandidates;
    }

    @Override
    public double getRerankMinScore() {
        return rerankMinScore;
    }

    private static int parseMaxContextChars(String configJson) {
        final int def = 12000;
        if (StrUtil.isBlank(configJson)) {
            return def;
        }
        try {
            JSONObject j = JSONUtil.parseObj(configJson);
            if (j.containsKey("maxContextChars")) {
                Integer v = j.getInt("maxContextChars");
                return v != null && v > 0 ? v : def;
            }
            if (j.containsKey("max_context_chars")) {
                Integer v = j.getInt("max_context_chars");
                return v != null && v > 0 ? v : def;
            }
        } catch (Exception e) {
            log.debug("解析 Chat config.maxContextChars 失败: {}", e.getMessage());
        }
        return def;
    }

    /**
     * 解析 Chat config JSON：maxContextTokens / max_context_tokens；未配置返回 null，由调用方回退 256K。
     */
    private static Integer parseMaxContextTokens(String configJson) {
        if (StrUtil.isBlank(configJson)) {
            return null;
        }
        try {
            JSONObject j = JSONUtil.parseObj(configJson);
            if (j.containsKey("maxContextTokens")) {
                Integer v = j.getInt("maxContextTokens");
                return v != null && v > 0 ? v : null;
            }
            if (j.containsKey("max_context_tokens")) {
                Integer v = j.getInt("max_context_tokens");
                return v != null && v > 0 ? v : null;
            }
        } catch (Exception e) {
            log.debug("解析 Chat config.maxContextTokens 失败: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 解析 Rerank 模型 config JSON：maxRerankCandidates / max_rerank_candidates；未配置时默认 32；≤0 表示不截断。
     */
    private static int parseRerankMaxCandidates(String configJson) {
        final int def = 32;
        if (StrUtil.isBlank(configJson)) {
            return def;
        }
        try {
            JSONObject j = JSONUtil.parseObj(configJson);
            if (j.containsKey("maxRerankCandidates")) {
                Integer v = j.getInt("maxRerankCandidates");
                return v != null ? v : def;
            }
            if (j.containsKey("max_rerank_candidates")) {
                Integer v = j.getInt("max_rerank_candidates");
                return v != null ? v : def;
            }
        } catch (Exception e) {
            log.debug("解析 Rerank config.maxRerankCandidates 失败: {}", e.getMessage());
        }
        return def;
    }

    /**
     * 解析 Rerank config：rerank_min_score / rerankMinScore。
     * 未配置或 ≤0：返回 {@link Double#NaN}（混合检索不过滤）；(0,1] 为最小相关分。
     */
    private static double parseRerankMinScore(String configJson) {
        if (StrUtil.isBlank(configJson)) {
            return Double.NaN;
        }
        try {
            JSONObject j = JSONUtil.parseObj(configJson);
            Double v = null;
            if (j.containsKey("rerank_min_score")) {
                v = j.getDouble("rerank_min_score");
            } else if (j.containsKey("rerankMinScore")) {
                v = j.getDouble("rerankMinScore");
            }
            if (v == null || v.isNaN() || v <= 0.0) {
                return Double.NaN;
            }
            return Math.min(1.0, v);
        } catch (Exception e) {
            log.debug("解析 Rerank config.rerank_min_score 失败: {}", e.getMessage());
            return Double.NaN;
        }
    }

    @Override
    public void reloadModel(String modelTypeStr) {
        // 将字符串转换为 ModelType 枚举
        ModelType modelType = ModelType.fromValue(modelTypeStr);
        if (modelType == null) {
            log.warn("未知的模型类型: {}", modelTypeStr);
            return;
        }

        // 定义模型类型与锁对象的映射关系
        Map<ModelType, Object> modelLockMap = Map.of(
                ModelType.EMBEDDING, embedLock,
                ModelType.CHAT, chatLock,
                ModelType.SKILL, skillChatLock,
                ModelType.IMAGE2TEXT, image2TextLock,
                ModelType.RERANK, rerankLock,
                ModelType.WEB_SEARCH, webSearchLock,
                ModelType.SPEECH2TEXT, speech2TextLock
        );

        // 获取对应的锁对象
        Object lock = modelLockMap.getOrDefault(modelType, new Object());

        synchronized (lock) {
            try {
                // 抽象通用加载逻辑
                loadModelInstance(modelType);
            } catch (Exception e) {
                log.error("加载 {} 模型失败", modelType.getValue(), e);
                // 根据模型类型设置对应字段为 null
                resetModelField(modelType);
            }
        }
    }

    // 提取通用模型加载逻辑（管理端 save/update 触发：本 Pod 立即重建；其它 Pod 由 get* 时 update_time 校验刷新）
    private void loadModelInstance(ModelType modelType) throws Exception {
        if (modelType == ModelType.CHAT) {
            loadChatModels();
            return;
        }
        if (modelType == ModelType.SKILL) {
            loadSkillChatModels();
            return;
        }

        List<AiModel> enabled = aiModelMapper.selectEnabledListByModelType(modelType.getValue());
        AiModel m = CollUtil.isEmpty(enabled) ? null : enabled.get(0);
        if (m == null) {
            log.warn("未找到已开启的 {} 模型", modelType.getValue());
            resetModelField(modelType);
            return;
        }

        Object instance = createModel(toCreateModel(m));
        TimedModelCache entry = new TimedModelCache(instance, m, null, null);

        switch (modelType) {
            case EMBEDDING:
                embeddingCache = entry;
                break;
            case IMAGE2TEXT:
                image2TextCache = entry;
                break;
            case RERANK:
                rerankCache = entry;
                rerankMaxCandidates = parseRerankMaxCandidates(m.getConfig());
                rerankMinScore = parseRerankMinScore(m.getConfig());
                break;
            case WEB_SEARCH:
                webSearchCache = entry;
                break;
            case SPEECH2TEXT:
                speech2TextCache = entry;
                break;
            default:
                throw new IllegalArgumentException("未知的模型类型: " + modelType);
        }

        log.info("{} 模型已加载: {} {}", modelType.getValue(), m.getProviderName(), m.getModelName());
    }

    private void loadChatModels() throws Exception {
        chatModelsById.clear();
        List<AiModel> list = aiModelMapper.selectEnabledListByModelType(ModelType.CHAT.getValue());
        if (CollUtil.isEmpty(list)) {
            log.warn("未找到已开启的 chat 模型");
            return;
        }
        for (AiModel m : list) {
            chatModelsById.put(m.getId(), buildChatCacheEntry(m));
        }
        log.info("Chat 模型已加载 {} 路 (id: {})", list.size(),
                list.stream().map(AiModel::getId).toList());
    }

    private void loadSkillChatModels() throws Exception {
        skillChatModelsById.clear();
        List<AiModel> list = aiModelMapper.selectEnabledListByModelType(ModelType.SKILL.getValue());
        if (CollUtil.isEmpty(list)) {
            log.warn("未找到已开启的 skill 技能模型");
            return;
        }
        for (AiModel m : list) {
            skillChatModelsById.put(m.getId(), buildSkillCacheEntry(m));
        }
        log.info("Skill 技能模型已加载 {} 路 (id: {})", list.size(),
                list.stream().map(AiModel::getId).toList());
    }

    // 重置模型字段为 null
    private void resetModelField(ModelType modelType) {
        switch (modelType) {
            case EMBEDDING:
                embeddingCache = null;
                break;
            case CHAT:
                chatModelsById.clear();
                break;
            case SKILL:
                skillChatModelsById.clear();
                break;
            case IMAGE2TEXT:
                image2TextCache = null;
                break;
            case RERANK:
                rerankCache = null;
                rerankMaxCandidates = 32;
                rerankMinScore = Double.NaN;
                break;
            case WEB_SEARCH:
                webSearchCache = null;
                break;
            case SPEECH2TEXT:
                speech2TextCache = null;
                break;
            default:
                log.warn("无法识别的模型类型: {}", modelType.getValue());
        }
    }


    private CreateModel toCreateModel(AiModel m) {
        return new CreateModel(
                Optional.ofNullable(m.getApiKey()).orElse(""),
                Optional.ofNullable(m.getModelUrl()).orElse(""),
                m.getProviderName(),
                m.getModelName(),
                m.getModelType(),
                m.getConfig()
        );
    }

    @Override
    public Object createModel(CreateModel createModel) throws Exception {
        if (StringUtils.isBlank(createModel.getModelName())) {
            return null;
        }
        String beanName = createModel.getProviderName().toLowerCase() + "-" + createModel.getModelType();
        try {
            ModelFactory factory = (ModelFactory) applicationContext.getBean(beanName);
            return factory.getInstance(createModel);
        } catch (NoSuchBeanDefinitionException e) {
            // Rerank 均为 OpenAI/SiliconFlow 兼容 HTTP 契约，未单独注册 {provider}-rerank 时回退
            if (ModelType.RERANK.getValue().equals(createModel.getModelType())) {
                log.debug("未找到 Rerank 工厂 Bean [{}]，使用 OpenAI 兼容实现 [openai-rerank]", beanName);
                ModelFactory factory = (ModelFactory) applicationContext.getBean("openai-rerank");
                return factory.getInstance(createModel);
            }
            if (ModelType.SPEECH2TEXT.getValue().equals(createModel.getModelType())) {
                log.debug("未找到 Speech2Text 工厂 Bean [{}]，回退 [openai-speech2text]", beanName);
                ModelFactory factory = (ModelFactory) applicationContext.getBean("openai-speech2text");
                return factory.getInstance(createModel);
            }
            if (ModelType.SKILL.getValue().equalsIgnoreCase(createModel.getModelType())) {
                String chatBean = createModel.getProviderName().toLowerCase(Locale.ROOT) + "-chat";
                log.debug("未找到 Skill 工厂 Bean [{}]，使用对话工厂 [{}]", beanName, chatBean);
                ModelFactory factory = (ModelFactory) applicationContext.getBean(chatBean);
                return factory.getInstance(createModel);
            }
            throw e;
        }
    }

    @Getter
    @AllArgsConstructor
    public enum ModelType {
        CHAT("chat"),
        EMBEDDING("embedding"),
        TTS("tts"),
        SPEECH2TEXT("speech2text"),
        IMAGE2TEXT("image2text"),
        RERANK("rerank"),
        WEB_SEARCH("web_search"),
        /** 技能中心「立即使用」对话，与 {@link #CHAT} 配置隔离，便于单独指定模型与配额 */
        SKILL("skill");

        public final String value;

        public static ModelType fromValue(String value) {
            for (ModelType type : values()) {
                if (type.value.equals(value)) {
                    return type;
                }
            }
            return null;
        }
    }
}
