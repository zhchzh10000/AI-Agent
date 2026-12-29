package com.wanji.know.schedule;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiScheduledTask;
import com.wanji.know.domain.AiScheduledTaskRun;
import com.wanji.know.dto.response.ScheduleRunItemResponse;
import com.wanji.know.dto.response.ScheduleTaskItemResponse;
import com.wanji.know.dto.response.ScheduleTaskRunBrief;
import com.wanji.know.dto.response.ScheduleTaskUnreadCount;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 定时任务查询：列表、执行历史、进度、已读。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScheduleQueryService {

    private static final int HISTORY_PAGE_SIZE = 20;
    private static final int ANSWER_PREVIEW_MAX = 4000;

    private final AiScheduledTaskMapper taskMapper;
    private final AiScheduledTaskRunMapper runMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiAgentMapper aiAgentMapper;
    private final ScheduleProperties props;

    /**
     * 当前用户全部未删除任务，按任务 ID 倒序；附带最新运行与未读数。
     */
    public List<ScheduleTaskItemResponse> list(Long userId) {
        List<AiScheduledTask> tasks = taskMapper.selectList(new LambdaQueryWrapper<AiScheduledTask>()
                .eq(AiScheduledTask::getUserId, userId)
                .ne(AiScheduledTask::getState, ScheduleTaskState.DELETED)
                .orderByDesc(AiScheduledTask::getId));
        if (CollUtil.isEmpty(tasks)) {
            return List.of();
        }

        List<Long> taskIds = tasks.stream().map(AiScheduledTask::getId).toList();
        Map<Long, ScheduleTaskRunBrief> latestRuns = new HashMap<>();
        List<ScheduleTaskRunBrief> briefs = runMapper.selectLatestRunsByTaskIds(taskIds);
        if (CollUtil.isNotEmpty(briefs)) {
            for (ScheduleTaskRunBrief brief : briefs) {
                latestRuns.put(brief.getTaskId(), brief);
            }
        }
        Map<Long, Integer> unreadCounts = new HashMap<>();
        List<ScheduleTaskUnreadCount> counts = runMapper.selectUnreadCounts(taskIds);
        if (CollUtil.isNotEmpty(counts)) {
            for (ScheduleTaskUnreadCount count : counts) {
                unreadCounts.put(count.getTaskId(), count.getCnt() == null ? 0 : count.getCnt());
            }
        }

        Set<Long> agentIds = tasks.stream()
                .map(AiScheduledTask::getAgentId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<Long, AiAgent> agents = new HashMap<>();
        if (!agentIds.isEmpty()) {
            List<AiAgent> list = aiAgentMapper.selectBatchIds(agentIds);
            if (CollUtil.isNotEmpty(list)) {
                for (AiAgent agent : list) {
                    agents.put(agent.getId(), agent);
                }
            }
        }

        List<ScheduleTaskItemResponse> result = new ArrayList<>(tasks.size());
        for (AiScheduledTask task : tasks) {
            ScheduleTaskItemResponse item = new ScheduleTaskItemResponse();
            item.setId(task.getId());
            item.setSessionId(task.getSessionId());
            item.setAgentId(task.getAgentId());
            AiAgent agent = agents.get(task.getAgentId());
            if (agent != null) {
                item.setAgentName(agent.getName());
                item.setAgentUniqueKey(agent.getUniqueKey());
                item.setAgentStage(agent.getStage());
            }
            item.setState(task.getState());
            item.setMode(task.getMode());
            item.setNextRun(formatMinute(task.getNextRun()));

            ScheduleTaskRunBrief run = latestRuns.get(task.getId());
            if (run != null) {
                item.setRunId(run.getRunId());
                item.setRunState(run.getState());
                item.setErrorText(run.getErrorText());
                item.setStartedAt(formatSecond(run.getStartedAt()));
            }
            item.setUnread(unreadCounts.getOrDefault(task.getId(), 0));
            item.setSpec(safeSpec(task.getSpecJson()));
            result.add(item);
        }
        return result;
    }

    /**
     * 执行历史：按运行 ID 倒序，每批 20 条；before 为上一批最后一条 ID。
     */
    public List<ScheduleRunItemResponse> history(Long taskId, Long userId, Long before) {
        AiScheduledTask task = requireOwnedTask(taskId, userId);
        List<AiScheduledTaskRun> runs = runMapper.selectList(new LambdaQueryWrapper<AiScheduledTaskRun>()
                .eq(AiScheduledTaskRun::getTaskId, taskId)
                .lt(before != null, AiScheduledTaskRun::getId, before)
                .orderByDesc(AiScheduledTaskRun::getId)
                .last("LIMIT " + HISTORY_PAGE_SIZE));
        if (CollUtil.isEmpty(runs)) {
            return List.of();
        }

        List<Long> messageIds = runs.stream()
                .map(AiScheduledTaskRun::getMessageId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        Map<Long, String> answers = new HashMap<>();
        if (!messageIds.isEmpty()) {
            List<AiChatMessage> messages = aiChatMessageMapper.selectList(
                    new LambdaQueryWrapper<AiChatMessage>()
                            .in(AiChatMessage::getId, messageIds)
                            .eq(AiChatMessage::getSessionId, task.getSessionId()));
            if (CollUtil.isNotEmpty(messages)) {
                for (AiChatMessage message : messages) {
                    answers.put(message.getId(), message.getContent());
                }
            }
        }

        List<ScheduleRunItemResponse> result = new ArrayList<>(runs.size());
        for (AiScheduledTaskRun run : runs) {
            ScheduleRunItemResponse item = new ScheduleRunItemResponse();
            item.setId(run.getId());
            item.setTriggerKind(run.getTriggerKind());
            item.setState(run.getState());
            item.setMode(run.getMode());
            item.setStartedAt(formatSecond(run.getStartedAt()));
            item.setSeconds(computeSeconds(run));
            item.setMessageId(run.getMessageId());
            item.setErrorText(run.getErrorText());
            ScheduleSpec spec = safeSpec(run.getSpecJson());
            item.setPrompt(spec == null ? null : spec.getPrompt());
            item.setAnswer(truncate(answers.get(run.getMessageId())));
            result.add(item);
        }
        return result;
    }

    private Integer computeSeconds(AiScheduledTaskRun run) {
        if (run.getStartedAt() == null || run.getEndedAt() == null) {
            return null;
        }
        long millis = run.getEndedAt().getTime() - run.getStartedAt().getTime();
        return (int) Math.max(0, millis / 1000);
    }

    /**
     * 运行中累计进度；无运行中记录返回空字符串。
     */
    public String progress(Long taskId, Long userId) {
        requireOwnedTask(taskId, userId);
        return StrUtil.nullToEmpty(runMapper.selectRunningProgress(taskId));
    }

    /**
     * 将 id<=through 的运行标记为已读。
     */
    public void markRead(Long taskId, Long userId, Long through) {
        requireOwnedTask(taskId, userId);
        if (through != null) {
            runMapper.markRead(taskId, through);
        }
    }

    private AiScheduledTask requireOwnedTask(Long taskId, Long userId) {
        AiScheduledTask task = taskMapper.selectById(taskId);
        if (task == null
                || ScheduleTaskState.DELETED.equals(task.getState())
                || !task.getUserId().equals(userId)) {
            throw new ServiceException("任务不存在或无权限");
        }
        return task;
    }

    private ScheduleSpec safeSpec(String json) {
        try {
            ScheduleSpec spec = ScheduleSpec.fromJson(json);
            spec.normalize();
            return spec;
        } catch (Exception e) {
            log.warn("[Schedule] 任务配置解析失败: {}", e.getMessage());
            ScheduleSpec fallback = new ScheduleSpec();
            fallback.setTitle("（配置损坏）");
            return fallback;
        }
    }

    private String formatMinute(java.util.Date date) {
        return ScheduleTimeUtils.formatMinute(
                ScheduleTimeUtils.toLocalDateTime(date, props.zoneId()));
    }

    private String formatSecond(java.util.Date date) {
        return ScheduleTimeUtils.formatSecond(
                ScheduleTimeUtils.toLocalDateTime(date, props.zoneId()));
    }

    private String truncate(String content) {
        String text = StrUtil.nullToEmpty(content)
                // 历史预览只展示正文，去掉思考链块与残留标签
                .replaceAll("(?is)<(?:redacted_thinking|thinking|think)>.*?</(?:redacted_thinking|thinking|think)>", "")
                .replaceAll("(?is)<(?:redacted_thinking|thinking|think)>.*$", "")
                .replaceAll("(?i)</?(?:redacted_thinking|thinking|think)>", "")
                .trim();
        return text.length() > ANSWER_PREVIEW_MAX
                ? text.substring(0, ANSWER_PREVIEW_MAX)
                : text;
    }
}
