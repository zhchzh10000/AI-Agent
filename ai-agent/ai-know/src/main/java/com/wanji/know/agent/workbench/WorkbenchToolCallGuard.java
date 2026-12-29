package com.wanji.know.agent.workbench;

import cn.hutool.json.JSONUtil;
import com.wanji.know.chat.context.ChatTokenEstimator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * 单轮工具调用限额与步骤回显：防止模型反复调用同一工具，并把工具执行过程推给前端。
 */
@Slf4j
public class WorkbenchToolCallGuard {

    private final int maxCallsPerTool;

    private final int maxTotalCalls;

    private final int maxIdenticalCalls;

    private final String runId;

    private final Long sessionId;

    private final WorkbenchRunAuditService auditService;

    private final Consumer<Map<String, String>> eventEmitter;

    private final WorkbenchProperties properties;

    private final Path sessionDir;

    private final long runDeadlineAt;

    private final ChatTokenEstimator tokenEstimator;

    private final int maxContextTokens;

    /** 当前模型的工具输出预算；为空时使用全局默认值。 */
    private final WorkbenchModelConfig.ToolOutput budget;

    private final AtomicLong consumedOutputTokens = new AtomicLong();

    private final AtomicInteger totalCalls = new AtomicInteger();

    private final Map<String, AtomicInteger> callsByTool = new ConcurrentHashMap<>();

    private final Map<String, AtomicInteger> callsByIdentity = new ConcurrentHashMap<>();

    private final AtomicLong consumedOutputChars = new AtomicLong();

    private final AtomicLong persistedOutputBytes = new AtomicLong();

    /** 预算降级级别：0 正常，1 软降级，2 极简（单 run 上限）。 */
    private final AtomicInteger degradeLevel = new AtomicInteger();

    /** 兼容单测和旧调用：不启用输出落盘/运行截止时间。 */
    public WorkbenchToolCallGuard(int maxCallsPerTool, int maxTotalCalls, int maxIdenticalCalls,
            String runId, Long sessionId,
            WorkbenchRunAuditService auditService, Consumer<Map<String, String>> eventEmitter) {
        this(maxCallsPerTool, maxTotalCalls, maxIdenticalCalls, runId, sessionId,
                auditService, eventEmitter, new WorkbenchProperties(), null, Long.MAX_VALUE,
                null, 524_288);
    }

    public WorkbenchToolCallGuard(int maxCallsPerTool, int maxTotalCalls, int maxIdenticalCalls,
            String runId, Long sessionId,
            WorkbenchRunAuditService auditService, Consumer<Map<String, String>> eventEmitter,
            WorkbenchProperties properties, Path sessionDir, long runDeadlineAt) {
        this(maxCallsPerTool, maxTotalCalls, maxIdenticalCalls, runId, sessionId,
                auditService, eventEmitter, properties, sessionDir, runDeadlineAt,
                null, 524_288);
    }

    public WorkbenchToolCallGuard(int maxCallsPerTool, int maxTotalCalls, int maxIdenticalCalls,
            String runId, Long sessionId,
            WorkbenchRunAuditService auditService, Consumer<Map<String, String>> eventEmitter,
            WorkbenchProperties properties, Path sessionDir, long runDeadlineAt,
            ChatTokenEstimator tokenEstimator, int maxContextTokens) {
        this(maxCallsPerTool, maxTotalCalls, maxIdenticalCalls, runId, sessionId,
                auditService, eventEmitter, properties, sessionDir, runDeadlineAt,
                tokenEstimator, maxContextTokens, null);
    }

    public WorkbenchToolCallGuard(int maxCallsPerTool, int maxTotalCalls, int maxIdenticalCalls,
            String runId, Long sessionId,
            WorkbenchRunAuditService auditService, Consumer<Map<String, String>> eventEmitter,
            WorkbenchProperties properties, Path sessionDir, long runDeadlineAt,
            ChatTokenEstimator tokenEstimator, int maxContextTokens,
            WorkbenchModelConfig.ToolOutput budget) {
        this.maxCallsPerTool = Math.max(1, maxCallsPerTool);
        this.maxTotalCalls = Math.max(1, maxTotalCalls);
        this.maxIdenticalCalls = Math.max(1, maxIdenticalCalls);
        this.runId = runId;
        this.sessionId = sessionId;
        this.auditService = auditService;
        this.eventEmitter = eventEmitter;
        this.properties = properties == null ? new WorkbenchProperties() : properties;
        this.sessionDir = sessionDir;
        this.runDeadlineAt = runDeadlineAt;
        this.tokenEstimator = tokenEstimator;
        this.maxContextTokens = Math.max(1, maxContextTokens);
        this.budget = budget != null ? budget
            : WorkbenchModelConfig.ToolOutput.from(this.properties.getToolOutput());
    }

    public int totalCalls() {
        return totalCalls.get();
    }

    public List<ToolCallback> wrap(List<ToolCallback> tools) {
        if (tools == null || tools.isEmpty()) {
            return tools == null ? List.of() : tools;
        }
        List<ToolCallback> wrapped = new ArrayList<>(tools.size());
        for (ToolCallback tool : tools) {
            wrapped.add(tool == null ? null : new GuardedToolCallback(tool, this));
        }
        return wrapped;
    }

    private String checkLimit(String toolName, String toolInput) {
        int total = totalCalls.incrementAndGet();
        if (total > maxTotalCalls) {
            return "工具调用次数超过单轮总上限（" + maxTotalCalls + " 次），请停止调用工具并结合已有结果回答。";
        }
        int count = callsByTool.computeIfAbsent(toolName, key -> new AtomicInteger()).incrementAndGet();
        if (count > maxCallsPerTool) {
            return "工具「" + toolName + "」调用次数超过单轮上限（" + maxCallsPerTool
                + " 次），请停止重复调用并结合已有结果回答。";
        }
        if ("analyze_image".equals(toolName)
                && count > Math.max(1, properties.getMaxAnalyzeImagePerRun())) {
            return "图片识别调用次数超过本轮上限（" + properties.getMaxAnalyzeImagePerRun()
                + " 次），请停止调用并基于已有识别结果回答。";
        }
        if (runDeadlineAt > 0 && System.currentTimeMillis() >= runDeadlineAt) {
            return "运行已接近最大时长，请停止调用工具并总结已有结果。";
        }
        // 工具输出预算不再拒绝调用：达到软阈值后只降级保留短摘要与完整输出路径，
        // 避免 100+ 次工具调用的长任务在中途被硬性截断。
        // 同一工具 + 同一入参反复出现，通常说明模型在原地打转（例如反复读同一个文件）
        String identity = toolName + '\u0000' + (toolInput == null ? "" : toolInput);
        int same = callsByIdentity.computeIfAbsent(identity, key -> new AtomicInteger()).incrementAndGet();
        if (same > maxIdenticalCalls) {
            return "相同工具与参数的调用已重复 " + maxIdenticalCalls
                + " 次，且没有产生新的结果。请停止重复调用，改用已有结果继续或直接回答。";
        }
        return null;
    }

    private void emit(String stepId, String toolName, String status, String input, String output, long elapsedMs) {
        if (eventEmitter == null) {
            return;
        }
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("stepId", stepId);
            data.put("toolName", toolName);
            data.put("status", status);
            data.put("input", truncate(input, 500));
            data.put("output", truncate(output, 500));
            data.put("elapsedMs", elapsedMs);
            eventEmitter.accept(Map.of("eventType", "tool_step", "data", JSONUtil.toJsonStr(data)));
        } catch (Exception ignored) {
            // 步骤回显失败不影响工具执行
        }
    }


    private String guardOutput(String toolName, String rawResult) {
        WorkbenchModelConfig.ToolOutput cfg = budget;
        String original = rawResult == null ? "" : rawResult;
        String result = original;
        int maxChars = Math.max(1, cfg.getMaxCharsPerResult());
        int maxResultTokens = tokenLimit(cfg.getMaxResultTokenRatio());
        int level = resolveDegradeLevel(cfg);
        if (level >= 1) {
            maxChars = Math.min(maxChars, Math.max(1, cfg.getSoftMaxCharsPerResult()));
            maxResultTokens = Math.min(maxResultTokens, tokenLimit(cfg.getSoftMaxResultTokenRatio()));
        }
        if (level >= 2) {
            maxChars = Math.max(300, maxChars / 4);
            maxResultTokens = Math.max(50, maxResultTokens / 4);
        }

        boolean overChars = result.length() > maxChars;
        boolean overTokens = tokenEstimator != null && estimateTokens(result) > maxResultTokens;
        if (overChars || overTokens) {
            String fullPath = writeFullOutput(toolName, original, properties.getToolOutput());
            int targetChars = maxChars;
            if (overTokens) {
                int tokens = estimateTokens(result);
                long scaled = tokens <= 0 ? targetChars
                        : (long) result.length() * maxResultTokens / tokens;
                targetChars = (int) Math.min(targetChars, Math.max(1, scaled));
            }
            result = truncateHeadTail(original, Math.max(1, targetChars), cfg);
            if (fullPath != null) {
                result += "\n\n[完整输出: " + fullPath + "]";
            }
        }

        consumedOutputChars.addAndGet(result.length());
        consumedOutputTokens.addAndGet(estimateTokens(result));
        return result;
    }

    /**
     * 工具输出预算分两级降级，不拒绝工具调用：
     * <ol>
     *   <li>达到 soft-degrade-ratio：后续结果只保留短摘要 + 完整输出路径；</li>
     *   <li>达到单 run 上限 max-run-token-ratio / max-chars-per-run：进一步压到极简摘要。</li>
     * </ol>
     */
    private int resolveDegradeLevel(WorkbenchModelConfig.ToolOutput cfg) {
        long consumedChars = consumedOutputChars.get();
        long consumedTokens = consumedOutputTokens.get();
        long softChars = (long) (Math.max(1, cfg.getMaxCharsPerRun()) * cfg.getSoftDegradeRatio());
        int softTokens = tokenLimit(cfg.getSoftDegradeRatio());
        long hardChars = Math.max(1, cfg.getMaxCharsPerRun());
        int hardTokens = tokenLimit(cfg.getMaxRunTokenRatio());

        int level = 0;
        if (consumedChars >= softChars || (tokenEstimator != null && consumedTokens >= softTokens)) {
            level = 1;
        }
        if (consumedChars >= hardChars || (tokenEstimator != null && consumedTokens >= hardTokens)) {
            level = 2;
        }
        int current = degradeLevel.get();
        if (level > current && degradeLevel.compareAndSet(current, level)) {
            log.info("工具输出预算降级 runId={} level={} consumedChars={} consumedTokens={}",
                runId, level, consumedChars, consumedTokens);
        }
        return Math.max(level, degradeLevel.get());
    }

    private String truncateHeadTail(String value, int targetChars, WorkbenchModelConfig.ToolOutput cfg) {
        int target = Math.max(1, targetChars);
        if (value.length() <= target) {
            return value;
        }
        int head = Math.max(0, Math.min(cfg.getKeepHeadChars(), target * 2 / 3));
        int tail = Math.max(0, Math.min(cfg.getKeepTailChars(), target - head));
        int omitted = Math.max(0, value.length() - head - tail);
        StringBuilder sb = new StringBuilder(head + tail + 160);
        sb.append(value, 0, Math.min(head, value.length()));
        if (omitted > 0) {
            sb.append("\n\n...[工具输出已截断，省略 ").append(omitted).append(" 字符]...\n\n");
        }
        if (tail > 0 && value.length() > head) {
            sb.append(value.substring(Math.max(head, value.length() - tail)));
        }
        return sb.toString();
    }

    private int tokenLimit(double ratio) {
        return Math.max(1, (int) Math.floor(maxContextTokens * ratio));
    }

    private int estimateTokens(String text) {
        return tokenEstimator == null ? 0 : tokenEstimator.estimate(text);
    }

    private String writeFullOutput(String toolName, String content, WorkbenchProperties.ToolOutput cfg) {
        if (!cfg.isPersistFullOutput() || sessionDir == null || content.isEmpty()) {
            return null;
        }
        try {
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > Math.max(1, cfg.getMaxFileBytes())) {
                return null;
            }
            if (persistedOutputBytes.get() + bytes.length > Math.max(1, cfg.getMaxRunBytes())) {
                return null;
            }
            String safeName = toolName == null ? "tool" : toolName.replaceAll("[^A-Za-z0-9_-]", "_");
            Path root = sessionDir.toAbsolutePath().normalize();
            Path dir = root.resolve(cfg.getOutputDir()).resolve(runId).normalize();
            if (!dir.startsWith(root)) {
                return null;
            }
            Files.createDirectories(dir);
            Path file = dir.resolve(String.format("%03d-%s.txt", Math.max(0, totalCalls.get()), safeName));
            Files.write(file, bytes);
            persistedOutputBytes.addAndGet(bytes.length);
            return file.toAbsolutePath().normalize().toString();
        } catch (Exception e) {
            return null;
        }
    }

    static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, Math.max(0, max - 3)) + "...";
    }

    private final class GuardedToolCallback implements ToolCallback {

        private final ToolCallback delegate;

        private GuardedToolCallback(ToolCallback delegate, WorkbenchToolCallGuard guard) {
            this.delegate = delegate;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public String call(String toolInput) {
            return invoke(toolInput, null);
        }

        @Override
        public String call(String toolInput, ToolContext toolContext) {
            return invoke(toolInput, toolContext);
        }

        private String invoke(String toolInput, ToolContext toolContext) {
            String toolName = delegate.getToolDefinition() == null ? "unknown"
                : delegate.getToolDefinition().name();
            String rejection = checkLimit(toolName, toolInput);
            if (rejection != null) {
                Long stepId = auditService.stepStart(runId, sessionId, "TOOL", toolName, toolInput, null);
                auditService.stepFinish(stepId, "FAILED", rejection, 0);
                emit(stepId == null ? null : String.valueOf(stepId), toolName, "FAILED", toolInput, rejection, 0);
                return rejection;
            }
            long started = System.currentTimeMillis();
            Long stepId = auditService.stepStart(runId, sessionId, "TOOL", toolName, toolInput, null);
            String stepKey = stepId == null ? null : String.valueOf(stepId);
            emit(stepKey, toolName, "RUNNING", toolInput, null, 0);
            try {
                String result = toolContext == null
                    ? delegate.call(toolInput)
                    : delegate.call(toolInput, toolContext);
                String guardedResult = guardOutput(toolName, result);
                long elapsed = System.currentTimeMillis() - started;
                auditService.stepFinish(stepId, "DONE", guardedResult, elapsed);
                emit(stepKey, toolName, "DONE", toolInput, guardedResult, elapsed);
                return guardedResult;
            } catch (Exception e) {
                long elapsed = System.currentTimeMillis() - started;
                auditService.stepFinish(stepId, "FAILED", e.getMessage(), elapsed);
                emit(stepKey, toolName, "FAILED", toolInput, e.getMessage(), elapsed);
                throw e;
            }
        }
    }
}
