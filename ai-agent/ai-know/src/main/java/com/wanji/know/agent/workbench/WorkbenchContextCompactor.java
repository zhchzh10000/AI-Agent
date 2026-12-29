package com.wanji.know.agent.workbench;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.chat.ContextUsage;
import com.wanji.know.chat.context.ChatTokenEstimator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 工作模式工具循环上下文压缩器。
 *
 * <p>默认抽取式摘要，不调用 LLM：工具结果里的路径、数字、文件名优先保真，
 * 且不会在工具循环里再引入一次阻塞调用。压缩只移除较早的工具组与非最近助手文本，
 * System、全部 User、最近一组工具及最近一条助手文本始终保留。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WorkbenchContextCompactor {

    /** 摘要块标题前缀；重复压缩时用于识别并合并旧摘要。 */
    static final String SUMMARY_TITLE_PREFIX = "【已压缩的工具执行摘要（第 ";

    private static final Pattern FULL_OUTPUT_PATTERN =
        Pattern.compile("\\[完整输出:\\s*([^\\]\\r\\n]+)]");

    private final ChatTokenEstimator tokenEstimator;

    private final WorkbenchProperties properties;

    /**
     * 估算历史 + 工具 Schema 的 token。
     */
    public int estimateTokens(List<Message> history, List<ToolCallback> tools) {
        if (history == null || history.isEmpty()) {
            return 0;
        }
        String schema = toolSchemaText(tools);
        return Math.max(0, tokenEstimator.estimateMessages(history))
            + Math.max(0, tokenEstimator.estimateToolSchema(schema));
    }

    public int estimateChars(List<Message> history, List<ToolCallback> tools) {
        if (history == null || history.isEmpty()) {
            return 0;
        }
        return Math.max(0, tokenEstimator.estimateChars(history)) + toolSchemaText(tools).length();
    }

    public ContextUsage buildUsage(List<Message> history, List<ToolCallback> tools,
            int maxTokens, int maxChars, long cumulativeTokens) {
        int usedTokens = estimateTokens(history, tools);
        int usedChars = estimateChars(history, tools);
        int effectiveMaxTokens = Math.max(1, maxTokens);
        int percent = (int) Math.min(100, (long) usedTokens * 100 / effectiveMaxTokens);
        return ContextUsage.builder()
            .usedChars(usedChars)
            .maxChars(Math.max(0, maxChars))
            .usedTokens(usedTokens)
            .maxTokens(effectiveMaxTokens)
            .percent(percent)
            .cumulativeTokens(cumulativeTokens)
            .source("estimated")
            .capacitySource("config")
            .build();
    }

    /**
     * 达到触发阈值（默认 90%）或收到强制压缩请求时执行压缩。
     * 未触发时仍会回写最新用量，保证页面上下文比例随工具循环实时变化。
     */
    public CompactionResult maybeCompact(List<Message> history, List<ToolCallback> tools,
            int maxTokens, int maxChars, CompactionRunState state) {
        int beforeTokens = estimateTokens(history, tools);
        if (state != null) {
            state.updateUsage(buildUsage(history, tools, maxTokens, maxChars, state.cumulativeTokens()));
        }
        WorkbenchModelConfig modelConfig = state == null || state.modelConfig() == null
            ? defaultModelConfig() : state.modelConfig();
        WorkbenchModelConfig.Compaction cfg = modelConfig.compaction();
        if (cfg == null || !cfg.isEnabled() || state == null
                || history == null || history.isEmpty() || maxTokens <= 0) {
            return CompactionResult.unchanged(history, beforeTokens);
        }

        boolean forced = state.consumeForceCompaction();
        int triggerTokens = ratioTokens(maxTokens, cfg.getTriggerRatio());
        log.debug("上下文压缩判定 runId={} before={} trigger={} forced={} compactionCount={}",
            state.runId(), beforeTokens, triggerTokens, forced, state.compactionCount());
        if (!forced && beforeTokens < triggerTokens) {
            return CompactionResult.unchanged(history, beforeTokens);
        }

        int overflowTokens = ratioTokens(maxTokens, 0.95);
        if (state.compactionCount() >= Math.max(0, cfg.getMaxCompactionsPerRun())) {
            if (beforeTokens > overflowTokens) {
                return new CompactionResult(history, false, true, beforeTokens, beforeTokens,
                    0, state.compactionCount(), true, true);
            }
            return CompactionResult.unchanged(history, beforeTokens);
        }

        int targetTokens = ratioTokens(maxTokens, cfg.getTargetRatio());
        int hardCeilingTokens = ratioTokens(maxTokens, cfg.getHardCeilingRatio());
        int nextCompactionIndex = state.compactionCount() + 1;
        List<Message> best = null;
        int bestTokens = Integer.MAX_VALUE;
        int bestRemovedGroups = 0;

        List<Integer> keepCandidates = keepCandidates(cfg.getKeepRecentToolPairs());
        for (Integer keep : keepCandidates) {
            Compressed compressed = compress(history, keep, cfg, nextCompactionIndex);
            String invalidReason = compressed == null || compressed.messages().isEmpty()
                ? "压缩结果为空"
                : MessageSequenceValidator.invalidReason(compressed.messages(), history);
            if (invalidReason != null) {
                log.debug("上下文压缩候选不合法 runId={} keep={} reason={}",
                    state.runId(), keep, invalidReason);
                continue;
            }
            int tokens = estimateTokens(compressed.messages(), tools);
            log.debug("上下文压缩候选 runId={} keep={} removedGroups={} after={} valid=true",
                state.runId(), keep, compressed.removedGroups(), tokens);
            if (tokens < bestTokens) {
                best = compressed.messages();
                bestTokens = tokens;
                bestRemovedGroups = compressed.removedGroups();
            }
            if (tokens <= targetTokens) {
                break;
            }
        }
        if (best == null) {
            log.warn("工作模式上下文压缩未产生合法序列，保持原历史 runId={} tokens={}",
                state.runId(), beforeTokens);
            return CompactionResult.unchanged(history, beforeTokens);
        }

        // 降级到只保留 1 组仍高于目标：继续截断保留组的工具输出
        if (bestTokens > targetTokens) {
            List<Message> truncated = truncateRetainedToolResponses(best, modelConfig.toolOutput());
            int tokens = estimateTokens(truncated, tools);
            if (tokens < bestTokens && MessageSequenceValidator.validate(truncated, history)) {
                best = truncated;
                bestTokens = tokens;
            }
        }

        if (bestTokens >= beforeTokens) {
            log.info("工作模式上下文压缩无收益，保持原历史 runId={} before={} after={}",
                state.runId(), beforeTokens, bestTokens);
            return CompactionResult.unchanged(history, beforeTokens);
        }

        boolean targetMissed = bestTokens > targetTokens;
        boolean hardCeilingMissed = bestTokens > hardCeilingTokens;
        boolean overflow = bestTokens > overflowTokens;
        int compactionIndex = state.incrementCompactionCount();
        String reason = forced ? "RUN_BUDGET_EXCEEDED"
            : (Math.abs(cfg.getTriggerRatio() - 0.90) < 1e-6 ? "AUTO_90_PERCENT" : "AUTO_THRESHOLD");
        ContextUsage usage = buildUsage(best, tools, maxTokens, maxChars, state.cumulativeTokens());
        state.recordHistory(best);
        state.updateUsage(usage);
        state.emitCompaction(new CompactionRunState.CompactionEvent(
            state.runId(), beforeTokens, bestTokens, maxTokens, usage.getUsedTokens(), usage.getPercent(),
            usage.getUsedChars(), usage.getMaxChars(), bestRemovedGroups, compactionIndex,
            reason, targetMissed, hardCeilingMissed));

        log.info("工作模式上下文已压缩 runId={} before={} after={} max={} removedGroups={} "
                + "index={} targetMissed={} hardCeilingMissed={}",
            state.runId(), beforeTokens, bestTokens, maxTokens, bestRemovedGroups,
            compactionIndex, targetMissed, hardCeilingMissed);

        return new CompactionResult(best, true, overflow, beforeTokens, bestTokens,
            bestRemovedGroups, compactionIndex, targetMissed, hardCeilingMissed);
    }

    /**
     * 压缩一轮：移除较早工具组和非最近助手文本，把摘要追加到最新 UserMessage。
     */
    private Compressed compress(List<Message> history, int keepRecentGroups,
            WorkbenchModelConfig.Compaction cfg, int compactionIndex) {
        List<ToolGroup> groups = findToolGroups(history);
        Set<Integer> removed = new HashSet<>();
        List<ToolGroup> removedGroups = new ArrayList<>();
        int keepFrom = Math.max(0, groups.size() - Math.max(1, keepRecentGroups));
        if (keepFrom == 0) {
            return new Compressed(new ArrayList<>(history), 0);
        }
        for (int i = 0; i < keepFrom; i++) {
            ToolGroup group = groups.get(i);
            removedGroups.add(group);
            for (int index = group.start(); index <= group.end(); index++) {
                removed.add(index);
            }
        }

        // 仅移除“后面紧跟另一条助手消息”的中间说明；保留每轮最终回答（后面是 User 或已到末尾），
        // 否则会把历史轮次压成相邻 User，严格模板会拒绝。
        List<Integer> removedPlainAssistants = new ArrayList<>();
        for (int i = 0; i < history.size(); i++) {
            Message message = history.get(i);
            if (!(message instanceof AssistantMessage assistant) || assistant.hasToolCalls()) {
                continue;
            }
            Message next = i + 1 < history.size() ? history.get(i + 1) : null;
            if (next instanceof AssistantMessage) {
                removed.add(i);
                removedPlainAssistants.add(i);
            }
        }

        if (removed.isEmpty()) {
            return new Compressed(new ArrayList<>(history), 0);
        }

        String summary = buildSummary(history, removedGroups, removedPlainAssistants, cfg, compactionIndex);
        if (StrUtil.isBlank(summary)) {
            return null;
        }
        List<Message> result = new ArrayList<>(history.size());
        for (int i = 0; i < history.size(); i++) {
            if (!removed.contains(i)) {
                result.add(history.get(i));
            }
        }
        // ChatTurnPipeline 可能产生连续 User（如检索上下文 + 当前问题）；合并后再写摘要，
        // 避免替换 User 对象后形成“新增相邻同角色消息”。
        result = mergeAdjacentUsers(result);
        if (!appendSummary(result, summary, cfg.getSummaryMaxChars())) {
            return null;
        }
        return new Compressed(result, removedGroups.size());
    }

    /**
     * 合并连续 UserMessage，保留两段文本与全部图片，避免严格模板拒绝 User/User。
     */
    private List<Message> mergeAdjacentUsers(List<Message> messages) {
        List<Message> merged = new ArrayList<>(messages.size());
        for (Message message : messages) {
            if (message instanceof UserMessage current && !merged.isEmpty()
                    && merged.get(merged.size() - 1) instanceof UserMessage previous) {
                List<Media> media = new ArrayList<>(previous.getMedia());
                media.addAll(current.getMedia());
                String text = mergeText(previous.getText(), current.getText());
                merged.set(merged.size() - 1, UserMessage.builder()
                    .text(text)
                    .media(media)
                    .metadata(current.getMetadata())
                    .build());
            } else {
                merged.add(message);
            }
        }
        return merged;
    }

    private static String mergeText(String first, String second) {
        String left = StrUtil.nullToEmpty(first).stripTrailing();
        String right = StrUtil.nullToEmpty(second).stripLeading();
        if (left.isEmpty()) {
            return right;
        }
        if (right.isEmpty()) {
            return left;
        }
        return left + "\n\n" + right;
    }

    /**
     * 识别工具组：一条含 toolCalls 的 AssistantMessage + 紧随其后的全部 ToolResponseMessage。
     */
    private List<ToolGroup> findToolGroups(List<Message> history) {
        List<ToolGroup> groups = new ArrayList<>();
        for (int i = 0; i < history.size(); i++) {
            if (history.get(i) instanceof AssistantMessage assistant && assistant.hasToolCalls()) {
                int end = i;
                int j = i + 1;
                while (j < history.size() && history.get(j) instanceof ToolResponseMessage) {
                    end = j;
                    j++;
                }
                groups.add(new ToolGroup(i, end));
                i = end;
            }
        }
        return groups;
    }

    private String buildSummary(List<Message> history, List<ToolGroup> removedGroups,
            List<Integer> removedPlainAssistants, WorkbenchModelConfig.Compaction cfg,
            int compactionIndex) {
        int detailCount = Math.min(8, removedGroups.size());
        int detailFrom = Math.max(0, removedGroups.size() - detailCount);
        Set<Integer> detailedStarts = new HashSet<>();
        for (int i = detailFrom; i < removedGroups.size(); i++) {
            detailedStarts.add(removedGroups.get(i).start());
        }

        List<SummaryItem> items = new ArrayList<>();
        for (ToolGroup group : removedGroups) {
            String line = groupLine(history, group, detailedStarts.contains(group.start()));
            if (StrUtil.isNotBlank(line)) {
                items.add(new SummaryItem(group.start(), line));
            }
        }
        for (Integer index : removedPlainAssistants) {
            Message message = history.get(index);
            String text = oneLine(message.getText(), 200);
            if (StrUtil.isNotBlank(text)) {
                items.add(new SummaryItem(index, "- 助手说明：" + text));
            }
        }
        if (items.isEmpty()) {
            return "";
        }
        items.sort((a, b) -> Integer.compare(a.index(), b.index()));

        int headerReserve = 80;
        int lineBudget = Math.max(200, cfg.getSummaryMaxChars() - headerReserve);
        List<SummaryItem> selected = new ArrayList<>();
        int used = 0;
        // 从新到旧选行，预算不足时优先丢弃更早的记录
        for (int i = items.size() - 1; i >= 0; i--) {
            SummaryItem item = items.get(i);
            if (used + item.line().length() + 1 > lineBudget) {
                continue;
            }
            selected.add(item);
            used += item.line().length() + 1;
        }
        selected.sort((a, b) -> Integer.compare(a.index(), b.index()));

        StringBuilder sb = new StringBuilder(headerReserve + used);
        sb.append(SUMMARY_TITLE_PREFIX).append(compactionIndex).append(" 次）】\n");
        sb.append("已压缩较早的 ").append(removedGroups.size())
            .append(" 组工具调用，保留最近工具原文；以下为抽取式摘要：\n");
        for (SummaryItem item : selected) {
            sb.append(item.line()).append('\n');
        }
        if (selected.size() < items.size()) {
            sb.append("- （较早的 ").append(items.size() - selected.size())
                .append(" 条记录已按摘要预算省略）\n");
        }
        return sb.toString();
    }

    private String groupLine(List<Message> history, ToolGroup group, boolean detailed) {
        Message message = history.get(group.start());
        if (!(message instanceof AssistantMessage assistant)) {
            return "";
        }
        List<String> names = new ArrayList<>();
        List<String> arguments = new ArrayList<>();
        for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
            if (call == null) {
                continue;
            }
            names.add(StrUtil.blankToDefault(call.name(), "tool"));
            arguments.add(StrUtil.nullToEmpty(call.arguments()));
        }
        if (names.isEmpty()) {
            return "";
        }
        String toolName = String.join(",", names);
        String args = String.join(" ", arguments);

        StringBuilder output = new StringBuilder();
        for (int i = group.start() + 1; i <= group.end(); i++) {
            Message item = history.get(i);
            if (item instanceof ToolResponseMessage response) {
                for (ToolResponseMessage.ToolResponse toolResponse : response.getResponses()) {
                    if (toolResponse == null) {
                        continue;
                    }
                    if (output.length() > 0) {
                        output.append('\n');
                    }
                    output.append(StrUtil.nullToEmpty(toolResponse.responseData()));
                }
            }
        }
        String outputText = output.toString();
        String path = extractFullOutputPath(outputText);
        String assistantText = oneLine(assistant.getText(), 120);

        if (detailed) {
            StringBuilder line = new StringBuilder(512);
            line.append("- ").append(toolName)
                .append(" 参数：").append(oneLine(args, 120))
                .append(" → 结果：").append(excerpt(outputText, 200, 100));
            if (StrUtil.isNotBlank(assistantText)) {
                line.append("；说明：").append(assistantText);
            }
            if (StrUtil.isNotBlank(path)) {
                line.append("；完整输出：").append(path);
            }
            return line.toString();
        }
        StringBuilder line = new StringBuilder(160);
        line.append("- ").append(toolName)
            .append("(").append(oneLine(args, 40)).append(") → ")
            .append(oneLine(firstLine(outputText), 60));
        if (StrUtil.isNotBlank(path)) {
            line.append(" [").append(path).append(']');
        }
        return line.toString();
    }

    /** 把摘要追加到最新 UserMessage；没有 User 时退回 System，避免新增相邻同角色消息。 */
    private boolean appendSummary(List<Message> messages, String summary, int summaryMaxChars) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            Message message = messages.get(i);
            if (message instanceof UserMessage user) {
                String merged = mergeSummary(user.getText(), summary, summaryMaxChars);
                messages.set(i, user.mutate().text(merged).build());
                return true;
            }
        }
        for (int i = 0; i < messages.size(); i++) {
            Message message = messages.get(i);
            if (message instanceof SystemMessage system) {
                String merged = mergeSummary(system.getText(), summary, summaryMaxChars);
                messages.set(i, system.mutate().text(merged).build());
                return true;
            }
        }
        return false;
    }

    private String mergeSummary(String text, String summary, int summaryMaxChars) {
        String original = StrUtil.nullToEmpty(text);
        int marker = original.indexOf(SUMMARY_TITLE_PREFIX);
        String base = marker >= 0 ? original.substring(0, marker).stripTrailing() : original.stripTrailing();
        String oldSummary = "";
        if (marker >= 0) {
            int lineEnd = original.indexOf('\n', marker);
            oldSummary = lineEnd >= 0 ? original.substring(lineEnd + 1).strip() : "";
        }
        StringBuilder addition = new StringBuilder(summary.length() + 64);
        addition.append("\n\n").append(summary);
        if (StrUtil.isNotBlank(oldSummary)) {
            int remaining = summaryMaxChars - summary.length() - 32;
            if (remaining > 120) {
                addition.append("[更早压缩摘要]\n").append(head(oldSummary, remaining)).append('\n');
            }
        }
        return base + addition;
    }

    /**
     * 保留最近一组仍超目标时，对保留组工具结果做头尾截断（保持 toolCall id 不变）。
     */
    private List<Message> truncateRetainedToolResponses(List<Message> messages,
            WorkbenchModelConfig.ToolOutput toolOutput) {
        int targetChars = Math.max(400, toolOutput.getMaxCharsPerResult() / 2);
        List<Message> result = new ArrayList<>(messages.size());
        for (Message message : messages) {
            if (!(message instanceof ToolResponseMessage response)) {
                result.add(message);
                continue;
            }
            List<ToolResponseMessage.ToolResponse> truncated = new ArrayList<>(response.getResponses().size());
            boolean changed = false;
            for (ToolResponseMessage.ToolResponse item : response.getResponses()) {
                if (item == null) {
                    continue;
                }
                String data = StrUtil.nullToEmpty(item.responseData());
                if (data.length() > targetChars) {
                    data = excerpt(data, targetChars * 2 / 3, targetChars / 3);
                    changed = true;
                }
                truncated.add(new ToolResponseMessage.ToolResponse(item.id(), item.name(), data));
            }
            if (!changed) {
                result.add(message);
            } else {
                result.add(ToolResponseMessage.builder()
                    .responses(truncated)
                    .metadata(response.getMetadata())
                    .build());
            }
        }
        return result;
    }

    private List<Integer> keepCandidates(int configuredKeep) {
        List<Integer> candidates = new ArrayList<>();
        int keep = Math.max(1, configuredKeep);
        while (true) {
            candidates.add(keep);
            if (keep == 1) {
                break;
            }
            keep = Math.max(1, keep / 2);
        }
        return candidates;
    }

    private WorkbenchModelConfig defaultModelConfig() {
        return new WorkbenchModelConfig(
            WorkbenchModelConfig.ToolOutput.from(properties.getToolOutput()),
            WorkbenchModelConfig.Compaction.from(properties.getContextCompaction()));
    }

    private int ratioTokens(int maxTokens, double ratio) {
        return Math.max(1, (int) Math.floor(maxTokens * ratio));
    }

    private String toolSchemaText(List<ToolCallback> tools) {
        if (tools == null || tools.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (ToolCallback tool : tools) {
            if (tool == null || tool.getToolDefinition() == null) {
                continue;
            }
            sb.append(tool.getToolDefinition().name()).append('\n')
                .append(tool.getToolDefinition().description()).append('\n')
                .append(tool.getToolDefinition().inputSchema()).append('\n');
        }
        return sb.toString();
    }

    private static String extractFullOutputPath(String text) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        Matcher matcher = FULL_OUTPUT_PATTERN.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    private static String firstLine(String value) {
        if (StrUtil.isBlank(value)) {
            return "";
        }
        int index = value.indexOf('\n');
        return index < 0 ? value : value.substring(0, index);
    }

    private static String oneLine(String value, int max) {
        String text = StrUtil.nullToEmpty(value).replaceAll("\\s+", " ").trim();
        if (text.length() <= max) {
            return text;
        }
        return text.substring(0, Math.max(0, max - 1)) + "…";
    }

    private static String excerpt(String value, int headChars, int tailChars) {
        String text = StrUtil.nullToEmpty(value).replaceAll("\\s+", " ").trim();
        int head = Math.max(0, headChars);
        int tail = Math.max(0, tailChars);
        if (text.length() <= head + tail + 20) {
            return text;
        }
        return text.substring(0, head) + " … " + text.substring(text.length() - tail);
    }

    private static String head(String value, int max) {
        if (value == null || value.length() <= max) {
            return StrUtil.nullToEmpty(value);
        }
        return value.substring(0, Math.max(0, max - 1)) + "…";
    }

    private record ToolGroup(int start, int end) {
    }

    private record SummaryItem(int index, String line) {
    }

    private record Compressed(List<Message> messages, int removedGroups) {
    }

    /**
     * 压缩结果；{@code overflow=true} 时由管理器抛异常，由流服务统一失败收尾。
     */
    public record CompactionResult(
            List<Message> messages,
            boolean changed,
            boolean overflow,
            int beforeTokens,
            int afterTokens,
            int removedToolPairs,
            int compactionIndex,
            boolean targetMissed,
            boolean hardCeilingMissed) {

        static CompactionResult unchanged(List<Message> messages, int tokens) {
            return new CompactionResult(messages, false, false, tokens, tokens, 0, 0, false, false);
        }
    }
}
