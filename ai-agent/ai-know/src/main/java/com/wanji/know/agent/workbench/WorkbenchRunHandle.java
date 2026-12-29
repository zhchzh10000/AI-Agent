package com.wanji.know.agent.workbench;

import com.wanji.know.chat.ContextUsage;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 单轮工作台运行句柄。
 */
public class WorkbenchRunHandle {

    private final String runId;

    private final Long sessionId;

    private final String userKey;

    /** 是否绑定客户端租约：交互式 SSE 运行为 true；定时任务等服务端驱动的运行没有客户端，为 false。 */
    private final boolean clientBound;

    private final long startedAt = System.currentTimeMillis();

    /** 最近一次确认客户端仍在的时间，用于断开租约。 */
    private volatile long lastClientSeenAt = this.startedAt;

    /** 结束时间；为空表示仍在运行 */
    private volatile Long finishedAt;

    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    private volatile String status = "RUNNING";

    private volatile String phase = "QUEUED";

    private volatile Long assistantMessageId;

    private volatile ContextUsage contextUsage;

    private volatile Integer promptTokens;
    private volatile Integer lastPromptTokens;
    private volatile long cumulativePromptTokens;
    private volatile int maxContextTokens = 524_288;

    private volatile WorkbenchToolCallGuard toolGuard;

    /** 本轮 RAG/联网引用 JSON，收尾时写入 assistant 消息 */
    private volatile String referencesJson;

    private final StringBuilder content = new StringBuilder();

    /** 流式正文增量落库节流状态。 */
    private volatile long lastDraftPersistAt;

    private volatile int lastDraftPersistLength;

    /** 运行事件缓冲：刷新后可带 afterSeq 续传。 */
    private final List<RunEvent> events = new CopyOnWriteArrayList<>();

    private final java.util.concurrent.atomic.AtomicLong eventSequence = new java.util.concurrent.atomic.AtomicLong();

    private volatile long eventBytes;

    private static final int MAX_EVENTS = 5000;

    private static final long MAX_EVENT_BYTES = 4L * 1024 * 1024;

    /** 取消时执行的清理钩子（如强杀工具进程） */
    private final List<Runnable> cancelHooks = new CopyOnWriteArrayList<>();

    public WorkbenchRunHandle(String runId, Long sessionId, String userKey) {
        this(runId, sessionId, userKey, true);
    }

    public WorkbenchRunHandle(String runId, Long sessionId, String userKey, boolean clientBound) {
        this.runId = runId;
        this.sessionId = sessionId;
        this.userKey = userKey;
        this.clientBound = clientBound;
    }

    public String runId() {
        return runId;
    }

    public Long sessionId() {
        return sessionId;
    }

    public String userKey() {
        return userKey;
    }

    /** 是否参与客户端断开租约巡检。 */
    public boolean isClientBound() {
        return clientBound;
    }

    public long startedAt() {
        return startedAt;
    }

    /** 客户端 SSE 心跳、active-run、事件续传或状态查询都会续租。 */
    public void touchClient() {
        this.lastClientSeenAt = System.currentTimeMillis();
    }

    public long lastClientSeenAt() {
        return this.lastClientSeenAt;
    }

    public Long finishedAt() {
        return finishedAt;
    }

    public void finishedAt(Long finishedAt) {
        this.finishedAt = finishedAt;
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public void cancel() {
        if (!cancelled.compareAndSet(false, true)) {
            return;
        }
        this.status = "CANCELLING";
        this.phase = "CANCELLING";
        for (Runnable hook : cancelHooks) {
            try {
                hook.run();
            } catch (Exception ignored) {
                // 单个清理钩子失败不影响取消流程
            }
        }
    }

    public void onCancel(Runnable hook) {
        if (hook != null) {
            cancelHooks.add(hook);
        }
    }

    public String status() {
        return status;
    }

    public void status(String status) {
        this.status = status;
    }

    public String phase() {
        return phase;
    }

    public void phase(String phase) {
        this.phase = phase;
    }

    public Long assistantMessageId() {
        return assistantMessageId;
    }

    public void assistantMessageId(Long assistantMessageId) {
        this.assistantMessageId = assistantMessageId;
    }

    public ContextUsage contextUsage() {
        return contextUsage;
    }

    public void contextUsage(ContextUsage contextUsage) {
        this.contextUsage = contextUsage;
    }

    public Integer promptTokens() {
        return promptTokens;
    }

    public void promptTokens(Integer promptTokens) {
        this.promptTokens = promptTokens;
    }

    public Integer lastPromptTokens() {
        return lastPromptTokens;
    }

    public long cumulativePromptTokens() {
        return cumulativePromptTokens;
    }

    public int maxContextTokens() {
        return maxContextTokens;
    }

    public void maxContextTokens(int maxContextTokens) {
        this.maxContextTokens = Math.max(1, maxContextTokens);
    }

    /**
     * 记录模型返回的 prompt token；provider 在工具循环中返回的是累计值，
     * 页面只使用相对上一轮的增量，累计值仅审计。
     */
    public void recordPromptTokens(Integer promptTokens, int maxContextTokens) {
        if (promptTokens == null || promptTokens <= 0) {
            return;
        }
        int previous = this.promptTokens == null ? 0 : this.promptTokens;
        this.promptTokens = promptTokens;
        this.cumulativePromptTokens = Math.max(this.cumulativePromptTokens, promptTokens);
        int delta = promptTokens - previous;
        int limit = Math.max(1, maxContextTokens) * 12 / 10;
        if (delta > 0 && delta <= limit) {
            this.lastPromptTokens = delta;
        }
    }

    public WorkbenchToolCallGuard toolGuard() {
        return toolGuard;
    }

    public void toolGuard(WorkbenchToolCallGuard toolGuard) {
        this.toolGuard = toolGuard;
    }

    public String referencesJson() {
        return referencesJson;
    }

    public void referencesJson(String referencesJson) {
        this.referencesJson = referencesJson;
    }

    public StringBuilder content() {
        return content;
    }

    /** 是否应该把当前正文增量写入 assistant 占位。 */
    public boolean shouldPersistDraft(long now, long minIntervalMillis, int minChars) {
        if (assistantMessageId == null) {
            return false;
        }
        return now - lastDraftPersistAt >= minIntervalMillis
            || content.length() - lastDraftPersistLength >= minChars;
    }

    public void markDraftPersisted(long now) {
        this.lastDraftPersistAt = now;
        this.lastDraftPersistLength = content.length();
    }

    /** 记录一条运行事件并分配递增 seq；缓冲区超限时丢弃最旧事件。 */
    public synchronized long appendEvent(String eventType, String data) {
        long seq = eventSequence.incrementAndGet();
        RunEvent event = new RunEvent(seq, eventType, data == null ? "" : data);
        events.add(event);
        eventBytes += event.size();
        while (events.size() > MAX_EVENTS || eventBytes > MAX_EVENT_BYTES) {
            RunEvent removed = events.remove(0);
            eventBytes -= removed.size();
        }
        return seq;
    }

    public List<RunEvent> eventsAfter(long afterSeq) {
        java.util.List<RunEvent> result = new java.util.ArrayList<>();
        for (RunEvent event : events) {
            if (event.seq() > afterSeq) {
                result.add(event);
            }
        }
        return result;
    }

    public long lastEventSeq() {
        return eventSequence.get();
    }

    public long firstEventSeq() {
        return events.isEmpty() ? 0 : events.get(0).seq();
    }

    public long eventBytes() {
        return eventBytes;
    }

    public record RunEvent(long seq, String eventType, String data) {
        long size() {
            return 64L + (eventType == null ? 0 : eventType.length()) + (data == null ? 0 : data.length());
        }
    }
}
