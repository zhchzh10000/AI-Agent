package com.wanji.know.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 多轮对话 RAG 回合规划与上下文预算配置。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "ai.chat-turn")
public class ChatTurnConfig {

    /** 是否启用 Conversation-Aware RAG Pipeline */
    private boolean enabled = true;

    /** KB+联网检索合计等待上限（秒）；超时后再宽限 {@link #retrievalTimeoutGraceSeconds} 秒收割已在飞的 KB 结果。
     *  默认 20。ES 检索慢（单节点/多索引 knn）时调大，否则慢而成功的检索会被判空。 */
    private long retrievalTimeoutSeconds = 20;

    /** 检索主超时触发后，再等待未完成 KB Future 的宽限秒数，避免「查出却被丢弃」；默认 5。 */
    private long retrievalTimeoutGraceSeconds = 5;

    /** 追问场景下带入的最大历史轮数（1 轮 = 1 问 + 1 答） */
    private int maxHistoryTurns = 4;

    /** 新话题场景下是否完全不带历史 */
    private int newTopicHistoryTurns = 0;

    /** 参考资料块下限（小上下文模型或比例算出的值较小时兜底） */
    private int kbBudgetChars = 6000;

    /** 参考资料占模型 maxContextChars 的比例（0~1），与下限取较大值后再受上限与剩余容量约束 */
    private double kbBudgetContextRatio = 0.45;

    /** 参考资料绝对上限（控制延迟与费用） */
    private int kbBudgetMaxChars = 100000;

    /** KB+附件混用时，为附件预留的参考资料预算比例下限（0~1） */
    private double attachmentBudgetMinRatio = 0.35;

    /** 附件预算占模型剩余上下文的比例上限（0~1）；附件独立于 KB 预算，不与 kbBudgetMaxChars 共用封顶 */
    private double attachmentBudgetContextRatio = 0.6;

    /** 附件正文绝对上限（防超大附件撑爆；超过则检索式降级或截断） */
    private int attachmentBudgetMaxChars = 180000;

    /** 单 section 超预算时保留头部的最小字符数（0=不保留，仅兜底跳过） */
    private int attachmentTruncateKeepChars = 4000;

    /** 附件正文超过该阈值且超预算时，改走检索式注入（复用已入 ES 的 chunk）而非全文 */
    private int attachmentRetrievalFallbackThreshold = 60000;

    /** 长附件按问题抽片段时的窗口大小（字符）；越大窗口数越少、切片打分越快，但定位精度略降 */
    private int attachmentSnippetWindowSize = 4000;

    /** 片段窗口之间的重叠字符数，避免关键词被窗口边界切断 */
    private int attachmentSnippetWindowOverlap = 400;

    /** 附件意图识别 + 模板字段抽取（LLM，带超时回退） */
    private AttachmentIntentDetect attachmentIntentDetect = new AttachmentIntentDetect();

    /** 模板字段级 KB 检索并发上限 */
    private int templateFieldConcurrency = 5;

    /** 模板字段数上限（超过则截断，避免检索爆炸） */
    private int templateFieldMax = 30;

    /** 为 system 增强、用户问题与模型输出预留的字符数 */
    private int contextReserveChars = 8192;

    /** 小上下文模型（≤20000 字符）下历史对话硬上限 */
    private int historyBudgetChars = 4000;

    /** 大上下文模型下历史占 maxContextChars 的比例 */
    private double historyBudgetContextRatio = 0.20;

    /** 大上下文模型下历史对话绝对上限 */
    private int historyBudgetMaxChars = 32000;

    /** Working Set 最多补拉文档数 */
    private int workingSetMaxDocs = 5;

    /** 合并后返回的最大 KB 文档条数 */
    private int maxKbDocuments = 10;

    /**
     * 同文档多命中合并时，单篇最多保留的页/块数（含邻页扩展后）。
     * 防止超长文档一次塞爆参考资料预算。
     */
    private int maxPagesPerDocumentMerge = 24;

    /**
     * 「总结/概述」类问法：对 Top 命中文档按页序扩窗拉取更多 chunk（受字符预算约束）。
     */
    private DocSummaryExpand docSummaryExpand = new DocSummaryExpand();

    /** 超过该分钟数无新消息后，下一条按新话题处理（不带上文/working set）；0 表示关闭 */
    private int idleNewTopicMinutes = 30;

    /** LLM 查询改写 + 检索门控（替代正则回合分类）相关配置 */
    private QueryRewrite queryRewrite = new QueryRewrite();

    /** 历史压缩：近 N 轮原文 + 更早摘要 */
    private HistoryCompaction historyCompaction = new HistoryCompaction();

    /** 会话级检索缓存：同主题追问复用上一轮命中文档，话题切换/新话题自动失效 */
    private RetrievalCache retrievalCache = new RetrievalCache();

    /** 聊天附件驱动知识库检索 query 融合（P0） */
    private AttachmentRetrieval attachmentRetrieval = new AttachmentRetrieval();

    /** 设备感知检索：用户问题指明设备时，只使用该设备的资料 */
    private DeviceAwareRetrieval deviceAwareRetrieval = new DeviceAwareRetrieval();

    /**
     * 上下文按 token 估算的硬上限；>0 时在字符预算之外再按估算 token 二次裁剪。
     * 0 表示仅用 maxContextChars（字符）控制。
     */
    private int maxContextTokens = 0;

    /** 估算 token 时的「字符/每 token」系数：CJK 与非 CJK 分别估算 */
    private double charsPerTokenCjk = 1.6;

    private double charsPerTokenLatin = 4.0;

    /** 单张图片估算 token（仅用于上下文预算，不代表具体视觉模型计费） */
    private int imageTokenEstimate = 1024;

    @lombok.Data
    public static class QueryRewrite {
        /** 是否启用 LLM 查询改写（默认关；开知识库时 Planner 亦不会调用，避免检索前多等一轮模型） */
        private boolean enabled = false;

        /** 改写时带入的最近历史轮数（1 轮 = 1 问 + 1 答） */
        private int historyTurns = 3;

        /** 改写调用超时毫秒（本地模型可调小；超时则使用原句并默认需要检索） */
        private long timeoutMs = 8000;

        /** 单条历史消息拼入改写 prompt 的最大字符数 */
        private int perMessageMaxChars = 600;
    }

    @lombok.Data
    public static class HistoryCompaction {
        /** 是否启用历史压缩（近 N 轮原文，更早轮次摘要） */
        private boolean enabled = true;

        /** 保留原文的最近轮数（1 轮 = 1 问 + 1 答） */
        private int recentTurnsVerbatim = 4;

        /** 更早历史摘要后的最大字符数 */
        private int summaryMaxChars = 1200;
    }

    @lombok.Data
    public static class RetrievalCache {
        /** 是否启用会话级检索缓存（Redis） */
        private boolean enabled = true;

        /** 缓存有效期（秒），超时视为失效需重新检索 */
        private int ttlSeconds = 600;
    }

    @lombok.Data
    public static class AttachmentRetrieval {
        private boolean enabled = true;
        private int snippetMaxChars = 800;
        private int totalQueryMaxChars = 1500;
        private int scanMaxChars = 12000;
        private int maxAttachmentsForQuery = 3;
        private boolean genericQueryPrioritizeAttachment = true;
        private boolean includeFileName = true;
        private boolean skipRetrievalCacheWhenAttachments = true;
        private boolean skipWorkingSetWhenAttachments = true;
        private boolean webSearchUseAttachmentSnippet = false;
        /** 可配置泛化问句正则；空则使用内置默认 */
        private List<String> genericQueryPatterns = new java.util.ArrayList<>();
    }

    /**
     * 附件意图识别 + 模板字段抽取。
     * <p>
     * useLlm=true 时走一次轻量 LLM（复用 query-rewrite 同款 ChatModel 通道）做意图判断与模板字段抽取；
     * 超时或失败均退化为规则/正则兜底，保证不因 LLM 抖动拖垮首字延迟。useLlm=false 时全程纯规则。
     */
    @lombok.Data
    public static class AttachmentIntentDetect {
        /** 总开关：关闭后附件不进入意图分流，维持原双预算链路 */
        private boolean enabled = true;
        /** true=LLM 识别意图 + 抽取模板字段；false=纯规则识别 + 正则抽取 */
        private boolean useLlm = true;
        /** 意图识别 LLM 调用超时毫秒 */
        private long intentDetectTimeoutMs = 3000;
        /** 模板字段抽取 LLM 调用超时毫秒 */
        private long templateFieldExtractTimeoutMs = 5000;
        /** 模板 LLM 抽取时单段最大字符；超长模板按段滑动抽取后合并 */
        private int templateExtractSegmentChars = 6000;
        /** 超长模板最多抽取段数（段间重叠见 overlap） */
        private int templateExtractMaxSegments = 3;
        /** 相邻抽取段重叠字符，减少字段落在段缝被漏抽 */
        private int templateExtractSegmentOverlap = 400;
    }

    /**
     * 设备感知检索：识别问题中的设备词，用知识库文档标签做查询扩展与结果过滤。
     * <p>
     * 识别不到设备词、或知识库没有设备标签时完全 no-op，不改变现有行为。
     * 该开关是检索策略，与「句子溯源」展示开关相互独立。
     */
    @lombok.Data
    public static class DeviceAwareRetrieval {
        /** 总开关（默认关）。关闭时查询扩展、结果过滤、提示词规则全部不生效 */
        private boolean enabled = false;
        /** 灰度智能体；为空表示不限制 */
        private java.util.List<Long> agentIds = new java.util.ArrayList<>();
        /** 灰度知识库（二级库 id）；为空表示不限制 */
        private java.util.List<Long> knowledgeIds = new java.util.ArrayList<>();
        /** 过滤后为空：empty=不再用其他设备补位（推荐）；fallback=回退未过滤结果 */
        private String emptyStrategy = "empty";
        /** 模板字段逐字段检索是否也启用（默认关闭，避免影响模板填充） */
        private boolean applyToTemplateFields = false;
        /** 设备词表 / 文档标签缓存 TTL（秒） */
        private int vocabularyCacheSeconds = 600;
    }

    /**
     * 文档总结扩窗：识别「总结/概述」问法后，对命中文档按页序多取 chunk。
     */
    @lombok.Data
    public static class DocSummaryExpand {
        private boolean enabled = true;
        /** 最多对几篇命中文档做扩窗 */
        private int maxDocs = 2;
        /** 单篇扩窗最大字符（合并后 content） */
        private int maxCharsPerDoc = 24000;
        /** 单篇最多页/块数 */
        private int maxPagesPerDoc = 40;
    }
}
