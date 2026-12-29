package com.wanji.know.agent.workbench;

import lombok.Data;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 工作台配置。
 */
@Data
@Slf4j
@Component
@ConfigurationProperties(prefix = "wanji.agent.workbench")
public class WorkbenchProperties {

    /** 新工作台总开关；旧技能接口不受影响 */
    private boolean enabled = true;

    /** 单轮最多展示的产物数量 */
    private int maxArtifactFiles = 50;

    /** 单轮产物总大小上限 */
    private long maxArtifactBytes = 100L * 1024 * 1024;

    /** 单个会话工作区磁盘配额（字节），0 表示不限制 */
    private long maxSessionDiskBytes = 2L * 1024 * 1024 * 1024;

    /** 单个用户工作区磁盘配额（字节），0 表示不限制 */
    private long maxUserDiskBytes = 20L * 1024 * 1024 * 1024;

    /** 产物文件保留天数，超期后同时删除索引与磁盘文件 */
    private int artifactRetentionDays = 180;

    /** 软删除会话在多少天后彻底清理消息、附件与工作区文件 */
    private int deletedSessionRetentionDays = 30;

    /** 已下架/移除的技能实例在多少天后彻底清理数据库记录与物化目录 */
    private int removedSkillInstanceRetentionDays = 30;

    /** 组装上下文时最多带入的历史消息数 */
    private int maxHistoryMessages = 12;

    /** 单轮超时（分钟） */
    /** 单次运行最长执行时间（分钟），超时后强制取消并收尾 */
    private int runTimeoutMinutes = 30;

    /** 已结束运行在内存中保留的时长（分钟），用于状态查询，超时后回收 */
    private int runRetentionMinutes = 10;

    /** SSE 心跳间隔（秒），用于及时发现客户端断开 */
    private int sseHeartbeatSeconds = 15;

    /** SSE 客户端断开后延迟取消的宽限秒数；刷新页面不应立即杀任务，默认 5 分钟 */
    private int disconnectGraceSeconds = 300;

    /** 运行超过“单轮超时 + 宽限”仍为 RUNNING 时，巡检判定为僵尸运行并取消 */
    private int staleRunGraceMinutes = 2;

    /** 启动时清理数据库残留 RUNNING 记录的最小时长（分钟），0 表示清理全部残留 */
    private int startupStaleRunGraceMinutes = 0;

    /** 是否在启动时清理数据库残留 RUNNING 记录（多副本部署应关闭） */
    private boolean startupStaleCleanupEnabled = true;

    /** 是否定期清理数据库中超过最大执行时长的 RUNNING 记录 */
    private boolean staleRunDbCleanupEnabled = true;

    /** 运行步骤明细保留天数，超期后清理并标记消息为已归档 */
    private int runStepRetentionDays = 90;

    /** 运行主记录保留天数，超期后清理 */
    private int runRetentionDays = 180;

    /** 单条 assistant 消息最大保存字符数，超出截断 */
    private int maxAssistantContentChars = 200_000;

    /** 会话列表最多返回条数 */
    private int maxSessions = 50;

    /** 每个用户最多同时开启的技能数 */
    private int maxEnabledSkills = 50;

    /** 技能私有/公开配置 */
    private Skill skill = new Skill();

    @Data
    public static class Skill {

        /** 普通用户是否允许上传私有技能（仅在远程执行器模式下生效） */
        private boolean userImportEnabled = false;

        /** 普通用户是否允许对话生成技能（仅在远程执行器模式下生效） */
        private boolean userGenerateEnabled = false;

        /** 非超级管理员（含普通管理员）导入是否必须配置远程执行器 */
        private boolean adminImportRequiresRemoteExecutor = true;

        /** 超级管理员在本地执行器模式下是否允许导入（break-glass） */
        private boolean superAdminLocalImportEnabled = false;

        /** 单用户私有技能数量上限 */
        private int maxPrivateSkillsPerUser = 20;

        /** 单用户私有技能总存储上限（字节） */
        private long maxPrivateStorageBytesPerUser = 20L * 1024 * 1024;

        /** 审核角色 role_key 名单，逗号分隔；为空表示仅超级管理员具备审核资格 */
        private String publishReviewRoleKeys = "";

        /** 默认审核人解析范围：dept / global */
        private String publishReviewDefaultScope = "dept";

        /** 全局审核角色数据范围：all / dept */
        private String publishReviewRoleScope = "all";

        /** 审核模式：assigned / dept-pool */
        private String publishReviewMode = "assigned";

        /** 是否允许向上级部门审核管理员兜底 */
        private boolean publishReviewAllowParentDept = true;

        /** 是否允许超级管理员免审公开本人私有技能 */
        private boolean superAdminExemptPublishEnabled = true;
    }

    /** 外部技能根目录；每个一级子目录需包含 SKILL.md */
    private String externalSkillsDir = "/opt/ai-agent/skills";

    /** 单轮最多挂载的 MCP 工具数 */
    private int maxMcpToolsPerRequest = 40;

    /** 单个工具单轮最多调用次数 */
    private int maxCallsPerTool = 100;

    /** 单轮工具调用总次数上限 */
    private int maxTotalToolCalls = 300;

    /** 相同工具 + 相同入参在单轮内允许重复的最大次数（防止模型原地打转） */
    private int maxIdenticalToolCalls = 8;

    /** 单次模型请求超时（分钟） */
    private int modelTimeoutMinutes = 15;

    /** 单条 shell 命令最大执行时间（秒） */
    private int toolTimeoutSeconds = 120;

    /** 远程执行器地址，例如 http://agent-office-executor:8090；为空时使用本地执行 */
    private String executorUrl = "";

    /** 远程执行器 Bearer token，配置了 executor-url 时必填 */
    private String executorToken = "";

    /** 远程沙箱内工作区路径前缀，最终路径为 {prefix}/{sandboxId} */
    private String executorWorkdirPrefix = "data/ws";

    /** 单次上传/回传 tar 大小上限（字节） */
    private long executorMaxTarBytes = 200L * 1024 * 1024;

    /** 远程执行 HTTP 超时余量（毫秒） */
    private long executorHttpTimeoutPaddingMillis = 30_000L;

    /** 是否把本轮启用的技能同步到远程沙箱；关闭后技能脚本只能依赖沙箱镜像内置内容 */
    private boolean executorSyncSkills = true;

    /** 全局并发工作台任务上限 */
    private int maxConcurrentRuns = 8;

    /** 单用户并发工作台任务上限 */
    private int maxConcurrentRunsPerUser = 2;

    /** 运行截止时间安全余量（秒） */
    private int runDeadlineSafetySeconds = 60;

    /** 工具输出预算与落盘 */
    private ToolOutput toolOutput = new ToolOutput();

    /** 单次图片识别超时（秒） */
    private int analyzeImageTimeoutSeconds = 120;

    /** 单 run 图片识别次数上限（会话 50 实测 20 次，默认覆盖正常长任务） */
    private int maxAnalyzeImagePerRun = 30;

    /** 专用视觉调用重试次数，默认不重试，避免 781 秒放大 */
    private int visionMaxAttempts = 1;

    /** 专用视觉客户端读超时（秒） */
    private int visionResponseTimeoutSeconds = 90;

    /** 是否探测模型 /v1/models 的 max_model_len */
    private boolean probeModelCapacity = false;

    /** 工作模式工具循环上下文压缩（P1 使用） */
    private ContextCompaction contextCompaction = new ContextCompaction();

    @Data
    public static class ToolOutput {
        /** 单条工具结果最多保留字符数；超出部分落盘 */
        private int maxCharsPerResult = 40000;
        private int keepHeadChars = 24000;
        private int keepTailChars = 12000;
        /** 单 run 工具输出字符预算；达到软阈值后降级为短摘要，不拒绝工具调用 */
        private long maxCharsPerRun = 400000L;
        /** 单条工具结果占模型上下文的比例上限 */
        private double maxResultTokenRatio = 0.05;
        /** 单 run 工具输出占模型上下文的比例上限 */
        private double maxRunTokenRatio = 0.40;
        /** 达到该比例后进入软降级：后续结果只保留短摘要 + 完整输出路径 */
        private double softDegradeRatio = 0.25;
        /** 软降级后单条结果保留字符数 */
        private int softMaxCharsPerResult = 4000;
        /** 软降级后单条结果保留 token 比例 */
        private double softMaxResultTokenRatio = 0.01;
        private boolean persistFullOutput = true;
        private String outputDir = ".tool_cache";
        private long maxFileBytes = 10L * 1024 * 1024;
        private long maxRunBytes = 50L * 1024 * 1024;
        private int retentionDays = 30;
    }

    @Data
    public static class ContextCompaction {
        private boolean enabled = true;
        private double triggerRatio = 0.90;
        private double targetRatio = 0.50;
        private double hardCeilingRatio = 0.60;
        private int keepRecentToolPairs = 4;
        private int maxCompactionsPerRun = 3;
        private int summaryMaxChars = 4000;
        private boolean llmSummaryEnabled = false;
        private int llmSummaryTimeoutSeconds = 30;
    }

    @PostConstruct
    void validateRemoteExecutor() {
        if (this.executorUrl != null && !this.executorUrl.isBlank()
                && (this.executorToken == null || this.executorToken.isBlank())) {
            throw new IllegalStateException(
                "配置了 wanji.agent.workbench.executor-url 时必须配置 executor-token");
        }
        if (toolOutput == null) {
            toolOutput = new ToolOutput();
        }
        if (toolOutput.getMaxCharsPerResult() <= 0
                || toolOutput.getKeepHeadChars() < 0
                || toolOutput.getKeepTailChars() < 0
                || toolOutput.getKeepHeadChars() + toolOutput.getKeepTailChars()
                    >= toolOutput.getMaxCharsPerResult()) {
            throw new IllegalStateException("工具输出 keep-head + keep-tail 必须小于 max-chars-per-result");
        }
        if (toolOutput.getMaxResultTokenRatio() <= 0 || toolOutput.getMaxResultTokenRatio() >= 1
                || toolOutput.getMaxRunTokenRatio() <= 0 || toolOutput.getMaxRunTokenRatio() >= 1
                || toolOutput.getSoftDegradeRatio() <= 0 || toolOutput.getSoftDegradeRatio() >= 1
                || toolOutput.getSoftMaxResultTokenRatio() <= 0
                || toolOutput.getSoftMaxResultTokenRatio() >= 1) {
            throw new IllegalStateException("工具输出 token 比例必须位于 0~1 之间");
        }
        if (toolOutput.getSoftDegradeRatio() >= toolOutput.getMaxRunTokenRatio()) {
            throw new IllegalStateException("工具输出软降级比例必须小于单 run 上限比例");
        }
        if (toolOutput.getSoftMaxCharsPerResult() <= 0
                || toolOutput.getSoftMaxCharsPerResult() > toolOutput.getMaxCharsPerResult()) {
            throw new IllegalStateException("工具输出软降级字符数必须位于 (0, max-chars-per-result]");
        }
        if (contextCompaction != null) {
            double trigger = contextCompaction.getTriggerRatio();
            double target = contextCompaction.getTargetRatio();
            double hard = contextCompaction.getHardCeilingRatio();
            if (trigger <= 0.5 || trigger >= 1 || target <= 0 || target >= trigger
                    || hard < target || hard > 1) {
                throw new IllegalStateException("context-compaction 比例配置不合法");
            }
        }
        if (analyzeImageTimeoutSeconds <= 0 || maxAnalyzeImagePerRun <= 0
                || visionMaxAttempts <= 0 || visionResponseTimeoutSeconds <= 0) {
            throw new IllegalStateException("分析图片超时/次数/重试配置必须大于 0");
        }
        if (contextCompaction != null) {
            log.info("工作台上下文压缩配置 enabled={} trigger={} target={} hardCeiling={} "
                    + "keepRecentToolPairs={} maxCompactionsPerRun={}",
                contextCompaction.isEnabled(), contextCompaction.getTriggerRatio(),
                contextCompaction.getTargetRatio(), contextCompaction.getHardCeilingRatio(),
                contextCompaction.getKeepRecentToolPairs(), contextCompaction.getMaxCompactionsPerRun());
        }
    }

    public boolean isRemoteExecutorConfigured() {
        return this.executorUrl != null && !this.executorUrl.isBlank();
    }
}
