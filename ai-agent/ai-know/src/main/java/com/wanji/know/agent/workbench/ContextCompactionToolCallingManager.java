package com.wanji.know.agent.workbench;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 工作模式工具循环入口：执行工具后重新估算上下文，达到阈值时压缩历史。
 *
 * <p>仅当 {@code toolContext} 携带工作模式标记与 {@link CompactionRunState} 时生效；
 * 普通聊天、任务模式直接透传默认工具执行器，行为不变。</p>
 */
@Component
@Slf4j
public class ContextCompactionToolCallingManager implements ToolCallingManager {

    private static final String CONTEXT_ENABLED = "workbench.context.compaction.enabled";
    private static final String CONTEXT_RUN_ID = "workbench.context.runId";
    private static final String CONTEXT_MAX_TOKENS = "workbench.context.maxTokens";
    private static final String CONTEXT_MAX_CHARS = "workbench.context.maxChars";
    private static final String CONTEXT_STATE = "workbench.context.state";

    /** 未显式注入时使用 Spring AI 默认工具执行器。 */
    private final ToolCallingManager delegate;

    private final WorkbenchContextCompactor compactor;

    @Autowired
    public ContextCompactionToolCallingManager(WorkbenchContextCompactor compactor) {
        this(ToolCallingManager.builder().build(), compactor);
    }

    ContextCompactionToolCallingManager(ToolCallingManager delegate, WorkbenchContextCompactor compactor) {
        this.delegate = delegate;
        this.compactor = compactor;
    }

    @Override
    public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions options) {
        return delegate.resolveToolDefinitions(options);
    }

    @Override
    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse response) {
        ToolExecutionResult result = delegate.executeToolCalls(prompt, response);
        WorkbenchContext context = extractContext(prompt);
        if (context == null) {
            return result;
        }

        List<Message> history = result.conversationHistory();
        context.state().recordHistory(history);
        WorkbenchContextCompactor.CompactionResult compacted;
        try {
            compacted = compactor.maybeCompact(history, toolCallbacks(prompt),
                context.maxTokens(), context.maxChars(), context.state());
        } catch (Exception e) {
            log.warn("工作模式上下文压缩失败，继续使用原历史 runId={}: {}",
                context.runId(), e.getMessage());
            return result;
        }

        if (compacted.overflow()) {
            throw new WorkbenchContextOverflowException(
                "上下文已超过模型容量的 95%，自动压缩后仍无法收敛，请拆分任务或新建会话");
        }
        if (!compacted.changed()) {
            return result;
        }
        return ToolExecutionResult.builder()
            .conversationHistory(compacted.messages())
            .returnDirect(result.returnDirect())
            .build();
    }

    private WorkbenchContext extractContext(Prompt prompt) {
        if (prompt == null || !(prompt.getOptions() instanceof ToolCallingChatOptions options)) {
            return null;
        }
        Map<String, Object> context = options.getToolContext();
        if (context == null || !Boolean.TRUE.equals(context.get(CONTEXT_ENABLED))) {
            return null;
        }
        if (!(context.get(CONTEXT_STATE) instanceof CompactionRunState state)) {
            return null;
        }
        Object maxTokens = context.get(CONTEXT_MAX_TOKENS);
        if (!(maxTokens instanceof Number number) || number.intValue() <= 0) {
            return null;
        }
        int maxChars = context.get(CONTEXT_MAX_CHARS) instanceof Number chars ? chars.intValue() : 0;
        String runId = context.get(CONTEXT_RUN_ID) == null ? state.runId()
            : String.valueOf(context.get(CONTEXT_RUN_ID));
        return new WorkbenchContext(runId, number.intValue(), Math.max(0, maxChars), state);
    }

    private List<ToolCallback> toolCallbacks(Prompt prompt) {
        if (prompt.getOptions() instanceof ToolCallingChatOptions options
                && options.getToolCallbacks() != null) {
            return options.getToolCallbacks();
        }
        return List.of();
    }

    private record WorkbenchContext(String runId, int maxTokens, int maxChars, CompactionRunState state) {
    }
}
