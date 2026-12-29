package com.wanji.know.model;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 抽象模型工厂类，实现了 {@link ModelFactory} 接口。
 * 提供了通用的模型实例创建流程，将具体的模型构建逻辑延迟到子类实现（模板方法模式）。
 */
public abstract class AbstractModelFactory implements ModelFactory {

    /** 模型底层 HTTP 调用（OCR 视觉 / 嵌入等）读超时（秒）。防止底层无超时的调用把 worker 线程永久挂死（文档处理 wedged 事故根因之一）。 */
    @Value("${ai.model.http-read-timeout-seconds:300}")
    protected long httpReadTimeoutSeconds;

    // ========== 模型常用超参数常量定义 ==========

    /**
     * 温度（Temperature）：控制生成文本的随机性。
     * 值越低，输出越确定、保守；值越高（接近1），输出越随机、有创意。
     * 通常取值范围为 0.0 ～ 1.0。
     */
    protected final static String TEMPERATURE = "temperature";

    /**
     * Top-P（核采样）：控制生成时考虑的词汇概率累积阈值。
     * 例如 topP=0.9 表示只从累积概率达到90%的最小词集中采样。
     * 可与 temperature 配合使用，提升生成多样性或稳定性。
     */
    protected final static String TOPP = "topP";

    /**
     * 最大生成 token 数量（Max Tokens）：
     * 限制模型单次响应的最大长度（包括输入和输出）。
     * 防止生成过长内容，节省资源并控制响应结构。
     */
    protected final static String MAXTOKENS = "maxTokens";

    /**
     * 频率惩罚（Frequency Penalty）：
     * 对已出现过的 token 降低其被重复选择的概率。
     * 值越大，越避免重复用词，适合需要多样性的场景。
     */
    protected final static String FREQUENCYPENALTY = "frequencyPenalty";

    /**
     * 存在惩罚（Presence Penalty）：
     * 对只要出现过一次的 token 整体降低其再次出现的可能性。
     * 与 frequencyPenalty 类似，但更“粗粒度”，用于减少主题重复。
     */
    protected final static String PRESENCEPENALTY = "presencePenalty";

    // ========== 工厂所需的基础配置字段 ==========

    /**
     * API 访问密钥，用于身份认证
     */
    protected String apiKey;

    /**
     * 模型服务的 API 地址（如 https://api.openai.com/v1/chat/completions）
     */
    protected String apiUrl;

    /**
     * 要调用的具体模型名称（如 gpt-4, qwen-max 等）
     */
    protected String modelName;

    /**
     * 实现 {@link ModelFactory#getInstance(CreateModel)} 接口方法。
     * 统一解析配置并初始化通用字段，然后委托给子类完成具体实例创建。
     *
     * @param createModel 包含模型配置、API 密钥、URL、模型名等信息的对象
     * @return 创建好的模型客户端实例（如 OpenAI 客户端、Qwen 客户端等）
     */
    @Override
    public Object getInstance(CreateModel createModel) {
        JSONObject jsonObject = null;
        if (StrUtil.isNotBlank(createModel.getConfig())) {
            // 将传入的 JSON 字符串配置解析为 JSONObject，便于后续读取参数
            jsonObject = JSONUtil.parseObj(createModel.getConfig());
        }

        // 初始化通用属性
        this.apiKey = createModel.getApiKey();
        this.apiUrl = createModel.getApiUrl();
        this.modelName = createModel.getModelName();

        // 调用子类实现的具体创建逻辑
        return doCreate(createModel, jsonObject);
    }

    /**
     * 抽象方法：由子类实现具体的模型实例构建逻辑。
     * 例如：构造 OpenAI 的 ChatCompletionRequest 或 Qwen 的请求客户端。
     *
     * @param createModel 原始创建参数对象
     * @param jsonObject  已解析的 JSON 配置（包含 temperature、maxTokens 等）
     * @return 具体的模型调用实例或配置对象
     */
    abstract Object doCreate(CreateModel createModel, JSONObject jsonObject);

    // ========== 提供受保护的 getter 方法，供子类安全访问配置 ==========

    protected String getApiKey() {
        return apiKey;
    }

    protected String getApiUrl() {
        return apiUrl;
    }

    protected String getModelName() {
        return modelName;
    }

    /**
     * 构建带连接/读超时的 {@link RestClient.Builder}，供 OllamaChat（OCR 视觉）/ OllamaEmbedding 等
     * 底层 HTTP 客户端使用。无超时调用一旦服务端挂死会吞掉 worker 线程、锁占用不过期，导致文档处理
     * in-flight 槽位被永久占满（wedged 事故）；此处超时→抛异常→走失败处理→DECR，线程不再被吞。
     */
    protected RestClient.Builder timedRestClientBuilder() {
        int timeoutMs = (int) Math.max(1, httpReadTimeoutSeconds * 1000);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        return RestClient.builder().requestFactory(factory);
    }
}