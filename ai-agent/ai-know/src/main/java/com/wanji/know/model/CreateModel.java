package com.wanji.know.model;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class CreateModel {

    /**
     * 大模型/嵌入模型的 API 密钥（Authentication Key）
     * <p>
     * 用于向模型服务提供商（如 OpenAI、阿里云百炼、Moonshot 等）进行身份认证。
     * 通常具有高权限，请勿硬编码在代码中，建议通过环境变量或配置中心注入。
     * </p>
     * <b>示例值：</b>
     * <ul>
     *   <li>OpenAI: "YOUR_API_KEY"</li>
     *   <li>阿里云百炼: "YOUR_API_KEY"</li>
     *   <li>本地 Ollama（若需）: ""（部分本地服务无需密钥）</li>
     * </ul>
     */
    private String apiKey;

    /**
     * 模型服务的 API 请求地址（Endpoint URL）
     * <p>
     * 指定调用模型的具体网络地址。不同厂商、不同区域、私有化部署的地址各不相同。
     * 若使用官方公有云服务，通常有固定格式；私有化部署则需填写内网地址。
     * </p>
     * <b>示例值：</b>
     * <ul>
     *   <li>OpenAI 官方: "https://api.openai.com/v1"</li>
     *   <li>阿里云百炼（北京）: "https://dashscope.aliyuncs.com/api/v1"</li>
     *   <li>私有化部署 vLLM: "http://localhost:8000/v1"</li>
     *   <li>Ollama 本地: "http://localhost:11434/api"</li>
     * </ul>
     */
    private String apiUrl;

    /**
     * 模型服务提供商名称（Provider Name）
     * <p>
     * 用于在系统中标识模型来源，便于多模型路由、日志追踪或计费区分。
     * 值应与系统内部约定的 provider 标识一致（非必须与厂商名完全相同）。
     * </p>
     * <b>示例值：</b>
     * <ul>
     *   <li>"openai"</li>
     *   <li>"ollama"</li>
     * </ul>
     */
    private String providerName;

    /**
     * 具体使用的模型名称（Model Name）
     * <p>
     * 指明调用哪个具体的模型实例。同一提供商可能提供多个模型（如不同参数量、用途）。
     * 此名称需与服务商 API 文档中的 model 参数一致。
     * </p>
     * <b>示例值：</b>
     * <ul>
     *   <li>OpenAI: "gpt-4o", "gpt-4o-mini", "text-embedding-3-large"</li>
     *   <li>阿里云百炼: "qwen-max", "qwen-plus", "text-embedding-v2"</li>
     *   <li>Moonshot: "moonshot-v1-8k"</li>
     *   <li>Ollama: "qwen:7b", "nomic-embed-text"</li>
     * </ul>
     */
    private String modelName;

    /**
     * 模型类型（Model Type）
     * <p>
     * 区分模型的主要功能类别，用于系统内部逻辑分支（如选择 LLM 还是 Embedding 客户端）。
     * 常见类型包括：
     * - "chat"：对话生成模型（如 GPT、Qwen-Chat）
     * - "embedding"：文本嵌入模型（如 text-embedding-ada-002）
     * - "completion"：传统补全模型（较少用）
     * - "rerank"：重排序模型（高级场景）
     * </p>
     * <b>示例值：</b>
     * <ul>
     *   <li>"chat"</li>
     *   <li>"embedding"</li>
     * </ul>
     */
    private String modelType;

    /**
     * 模型的额外配置参数（JSON 格式字符串）
     * <p>
     * 用于传递非标准或动态的模型参数，避免频繁修改 Java 类结构。
     * 内容为 JSON 字符串，可在运行时解析为 Map 或特定配置对象。
     * 常见配置项包括：temperature、max_tokens、top_p、presence_penalty 等。
     * </p>
     * <b>示例值：</b>
     * <pre>
     * {
     *   "temperature": 0.7,
     *   "maxTokens": 1024,
     *   "topP": 0.9,
     *   "frequencyPenalty": 0.1,
     *   "timeoutSeconds": 30
     * }
     * </pre>
     * <p>
     * 在代码中可使用 Jackson 反序列化：
     * <code>
     * ObjectMapper mapper = new ObjectMapper();
     * Map<String, Object> configMap = mapper.readValue(config, Map.class);
     * </code>
     * </p>
     */
    private String config;

    public CreateModel(String appKey, String apiUrl, String providerName, String modelName, String modelType) {
        this(appKey, apiUrl, providerName, modelName, modelType, null);
    }

}
