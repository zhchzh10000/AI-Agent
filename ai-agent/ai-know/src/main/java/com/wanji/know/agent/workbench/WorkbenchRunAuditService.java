package com.wanji.know.agent.workbench;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.know.chat.ContextUsage;
import com.wanji.know.domain.AiAgentRun;
import com.wanji.know.domain.AiAgentRunStep;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.mapper.AiAgentRunMapper;
import com.wanji.know.mapper.AiAgentRunStepMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 工作台运行与步骤审计。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchRunAuditService {

    private final AiAgentRunMapper runMapper;

    private final AiAgentRunStepMapper stepMapper;

    private final AiChatMessageMapper messageMapper;

    private final Map<String, AtomicInteger> seqCounters = new ConcurrentHashMap<>();

    public void start(String runId, Long sessionId, String userKey, Long agentId, String modelName) {
        try {
            AiAgentRun run = new AiAgentRun();
            run.setRunId(runId);
            run.setSessionId(sessionId);
            run.setUserKey(userKey);
            run.setAgentId(agentId);
            run.setModelName(modelName);
            run.setStatus("RUNNING");
            run.setPhase("QUEUED");
            run.setCancelRequested(0);
            run.setToolCalls(0);
            Date now = new Date();
            run.setStartedAt(now);
            run.setCreateTime(now);
            run.setUpdateTime(now);
            runMapper.insert(run);
            seqCounters.put(runId, new AtomicInteger());
        } catch (Exception e) {
            log.warn("写入运行审计失败 runId={}: {}", runId, e.getMessage());
        }
    }

    public void phase(String runId, String phase) {
        updateRun(runId, wrapper -> wrapper.set(AiAgentRun::getPhase, phase));
    }

    public void markCancelling(String runId) {
        try {
            runMapper.update(null, new LambdaUpdateWrapper<AiAgentRun>()
                .eq(AiAgentRun::getRunId, runId)
                .set(AiAgentRun::getStatus, "CANCELLING")
                .set(AiAgentRun::getCancelRequested, 1)
                .set(AiAgentRun::getUpdateTime, new Date()));
        } catch (Exception e) {
            log.warn("更新运行取消状态失败 runId={}: {}", runId, e.getMessage());
        }
    }

    public Long stepStart(String runId, Long sessionId, String stepType, String toolName,
            String inputSummary, String detailJson) {
        try {
            int seq = seqCounters.computeIfAbsent(runId, key -> new AtomicInteger()).incrementAndGet();
            AiAgentRunStep step = new AiAgentRunStep();
            step.setRunId(runId);
            step.setSessionId(sessionId);
            step.setSeq(seq);
            step.setStepType(stepType);
            step.setToolName(toolName);
            step.setStatus("RUNNING");
            step.setInputSummary(truncate(inputSummary, 2000));
            step.setDetailJson(truncate(detailJson, 8000));
            Date now = new Date();
            step.setStartedAt(now);
            step.setCreateTime(now);
            stepMapper.insert(step);
            return step.getId();
        } catch (Exception e) {
            log.warn("写入运行步骤失败 runId={}: {}", runId, e.getMessage());
            return null;
        }
    }

    public void stepFinish(Long stepId, String status, String outputSummary, long elapsedMs) {
        if (stepId == null) {
            return;
        }
        try {
            stepMapper.update(null, new LambdaUpdateWrapper<AiAgentRunStep>()
                .eq(AiAgentRunStep::getId, stepId)
                .set(AiAgentRunStep::getStatus, status)
                .set(AiAgentRunStep::getOutputSummary, truncate(outputSummary, 2000))
                .set(AiAgentRunStep::getFinishedAt, new Date())
                .set(AiAgentRunStep::getElapsedMs, elapsedMs));
        } catch (Exception e) {
            log.warn("更新运行步骤失败 stepId={}: {}", stepId, e.getMessage());
        }
    }

    public void finish(String runId, String status, Long messageId, long elapsedMs,
            ContextUsage contextUsage, String errorCode, String errorMessage, int toolCalls) {
        try {
            Date now = new Date();
            runMapper.update(null, new LambdaUpdateWrapper<AiAgentRun>()
                .eq(AiAgentRun::getRunId, runId)
                .set(AiAgentRun::getStatus, status)
                .set(AiAgentRun::getPhase, "DONE")
                .set(AiAgentRun::getMessageId, messageId)
                .set(AiAgentRun::getElapsedMs, elapsedMs)
                .set(AiAgentRun::getContextUsageJson,
                    contextUsage == null ? null : JSONUtil.toJsonStr(contextUsage))
                .set(AiAgentRun::getErrorCode, errorCode)
                .set(AiAgentRun::getErrorMessage, truncate(errorMessage, 1024))
                .set(AiAgentRun::getToolCalls, toolCalls)
                .set(AiAgentRun::getFinishedAt, now)
                .set(AiAgentRun::getUpdateTime, now));
            if (messageId != null) {
                stepMapper.update(null, new LambdaUpdateWrapper<AiAgentRunStep>()
                    .eq(AiAgentRunStep::getRunId, runId)
                    .set(AiAgentRunStep::getMessageId, messageId));
            }
            // 收尾兜底：运行已结束但步骤仍为 RUNNING，说明单步收尾失败或与取消并发，
            // 统一按结束态回填，避免历史页面一直显示执行中。
            stepMapper.update(null, new LambdaUpdateWrapper<AiAgentRunStep>()
                .eq(AiAgentRunStep::getRunId, runId)
                .eq(AiAgentRunStep::getStatus, "RUNNING")
                .set(AiAgentRunStep::getStatus, "FAILED".equals(status) ? "FAILED" : "DONE")
                .set(AiAgentRunStep::getFinishedAt, now));
            if (messageId != null) {
                Long stepCount = stepMapper.selectCount(new LambdaQueryWrapper<AiAgentRunStep>()
                    .eq(AiAgentRunStep::getRunId, runId));
                messageMapper.update(null, new LambdaUpdateWrapper<AiChatMessage>()
                    .eq(AiChatMessage::getId, messageId)
                    .set(AiChatMessage::getWorkStepsCount, stepCount == null ? 0 : stepCount.intValue())
                    .set(AiChatMessage::getWorkStepsCleaned, 0));
            }
            seqCounters.remove(runId);
        } catch (Exception e) {
            log.warn("完成运行审计失败 runId={}: {}", runId, e.getMessage());
        }
    }

    /**
     * 将指定时间之前仍未结束的运行标记为取消，用于启动清理和数据库残留巡检。
     * 只更新 RUNNING/CANCELLING，避免覆盖已经正常收尾的记录。
     */
    public int cancelStaleRuns(Date startedBefore, String reason) {
        if (startedBefore == null) {
            return 0;
        }
        List<AiAgentRun> staleRuns;
        try {
            staleRuns = runMapper.selectList(new LambdaQueryWrapper<AiAgentRun>()
                .in(AiAgentRun::getStatus, List.of("RUNNING", "CANCELLING"))
                .lt(AiAgentRun::getStartedAt, startedBefore));
        } catch (Exception e) {
            log.warn("查询残留运行失败: {}", e.getMessage());
            return 0;
        }
        int cancelled = 0;
        long now = System.currentTimeMillis();
        for (AiAgentRun run : staleRuns) {
            if (run.getRunId() == null) {
                continue;
            }
            long elapsed = run.getStartedAt() == null ? 0 : Math.max(0, now - run.getStartedAt().getTime());
            if (markStale(run.getRunId(), elapsed, reason)) {
                cancelled++;
            }
        }
        if (cancelled > 0) {
            log.warn("清理残留运行 {} 条，原因：{}", cancelled, reason);
        }
        return cancelled;
    }

    /**
     * 标记单条运行因服务重启或长时间无收尾而终止。
     *
     * @return 是否实际更新了记录（已被正常收尾的记录返回 false）
     */
    public boolean markStale(String runId, long elapsedMs, String reason) {
        if (runId == null) {
            return false;
        }
        try {
            Date now = new Date();
            int updated = runMapper.update(null, new LambdaUpdateWrapper<AiAgentRun>()
                .eq(AiAgentRun::getRunId, runId)
                .in(AiAgentRun::getStatus, List.of("RUNNING", "CANCELLING"))
                .set(AiAgentRun::getStatus, "CANCELLED")
                .set(AiAgentRun::getPhase, "DONE")
                .set(AiAgentRun::getCancelRequested, 1)
                .set(AiAgentRun::getErrorCode, "STALE_RUN")
                .set(AiAgentRun::getErrorMessage, truncate(reason, 1024))
                .set(AiAgentRun::getElapsedMs, elapsedMs)
                .set(AiAgentRun::getFinishedAt, now)
                .set(AiAgentRun::getUpdateTime, now));
            if (updated > 0) {
                stepMapper.update(null, new LambdaUpdateWrapper<AiAgentRunStep>()
                    .eq(AiAgentRunStep::getRunId, runId)
                    .eq(AiAgentRunStep::getStatus, "RUNNING")
                    .set(AiAgentRunStep::getStatus, "DONE")
                    .set(AiAgentRunStep::getFinishedAt, now));
                seqCounters.remove(runId);
                return true;
            }
        } catch (Exception e) {
            log.warn("标记残留运行失败 runId={}: {}", runId, e.getMessage());
        }
        return false;
    }

    private void updateRun(String runId, java.util.function.Consumer<LambdaUpdateWrapper<AiAgentRun>> customizer) {
        try {
            LambdaUpdateWrapper<AiAgentRun> wrapper = new LambdaUpdateWrapper<AiAgentRun>()
                .eq(AiAgentRun::getRunId, runId)
                .set(AiAgentRun::getUpdateTime, new Date());
            customizer.accept(wrapper);
            runMapper.update(null, wrapper);
        } catch (Exception e) {
            log.warn("更新运行审计失败 runId={}: {}", runId, e.getMessage());
        }
    }

    static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, Math.max(0, max - 3)) + "...";
    }
}
