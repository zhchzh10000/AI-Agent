package com.wanji.know.agent.workbench;

import com.wanji.know.chat.ContextUsage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * 单个工作模式 run 的上下文压缩状态。
 *
 * <p>通过 {@code toolContext} 传入 {@link ContextCompactionToolCallingManager}，
 * 让压缩次数、最近一次工具执行后的完整历史、用量回调和事件回调在工具循环各轮之间共享。
 * 所有字段都是内存对象，不序列化、不写日志、不发送给模型。</p>
 */
@Slf4j
public class CompactionRunState {

    private final String runId;

    private final AtomicInteger compactionCount = new AtomicInteger();

    private final AtomicBoolean forceCompaction = new AtomicBoolean(false);

    /** 最近一次工具执行后的完整历史，供产物补跑续接。 */
    private volatile List<Message> lastHistory;

    /** 最近一次本地估算用量。 */
    private volatile ContextUsage lastUsage;

    /** 当前模型的工作模式预算配置；为空时使用全局默认值。 */
    private volatile WorkbenchModelConfig modelConfig;

    private volatile Consumer<ContextUsage> usageListener;

    private volatile Consumer<CompactionEvent> compactionListener;

    /** provider 累计 token 只用于事件与审计，不参与压缩判定。 */
    private volatile LongSupplier cumulativeTokensSupplier = () -> 0L;

    public CompactionRunState(String runId) {
        this.runId = runId;
    }

    public String runId() {
        return runId;
    }

    public int compactionCount() {
        return compactionCount.get();
    }

    public int incrementCompactionCount() {
        return compactionCount.incrementAndGet();
    }

    public boolean consumeForceCompaction() {
        return forceCompaction.getAndSet(false);
    }

    public void requestForceCompaction() {
        forceCompaction.set(true);
    }

    public List<Message> lastHistory() {
        return lastHistory;
    }

    public void recordHistory(List<Message> history) {
        this.lastHistory = history == null ? null : List.copyOf(history);
    }

    public ContextUsage lastUsage() {
        return lastUsage;
    }

    public WorkbenchModelConfig modelConfig() {
        return modelConfig;
    }

    public void modelConfig(WorkbenchModelConfig modelConfig) {
        this.modelConfig = modelConfig;
    }

    public long cumulativeTokens() {
        LongSupplier supplier = this.cumulativeTokensSupplier;
        return supplier == null ? 0L : supplier.getAsLong();
    }

    public void cumulativeTokensSupplier(LongSupplier supplier) {
        this.cumulativeTokensSupplier = supplier;
    }

    public void usageListener(Consumer<ContextUsage> listener) {
        this.usageListener = listener;
    }

    public void compactionListener(Consumer<CompactionEvent> listener) {
        this.compactionListener = listener;
    }

    /** 回写用量并触发 {@code context_usage} 事件；回调异常不影响工具循环。 */
    public void updateUsage(ContextUsage usage) {
        if (usage == null) {
            return;
        }
        this.lastUsage = usage;
        Consumer<ContextUsage> listener = this.usageListener;
        if (listener == null) {
            return;
        }
        try {
            listener.accept(usage);
        } catch (Exception e) {
            log.warn("工作模式上下文用量回写失败 runId={}: {}", runId, e.getMessage());
        }
    }

    /** 发送 {@code context_compacted} 事件；失败只记录日志。 */
    public void emitCompaction(CompactionEvent event) {
        Consumer<CompactionEvent> listener = this.compactionListener;
        if (listener == null || event == null) {
            return;
        }
        try {
            listener.accept(event);
        } catch (Exception e) {
            log.warn("工作模式上下文压缩事件发送失败 runId={}: {}", runId, e.getMessage());
        }
    }

    /**
     * 压缩事件；字段与 SSE {@code context_compacted.data} 一致。
     */
    public record CompactionEvent(
            String runId,
            int beforeTokens,
            int afterTokens,
            int maxTokens,
            int usedTokens,
            int percent,
            int usedChars,
            int maxChars,
            int removedToolPairs,
            int compactionIndex,
            String reason,
            boolean targetMissed,
            boolean hardCeilingMissed) {
    }
}
