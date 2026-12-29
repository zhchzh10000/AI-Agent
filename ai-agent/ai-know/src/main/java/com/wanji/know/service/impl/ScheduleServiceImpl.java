package com.wanji.know.service.impl;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiScheduledTask;
import com.wanji.know.dto.response.ScheduleOptionsResponse;
import com.wanji.know.dto.response.ScheduleRunItemResponse;
import com.wanji.know.dto.response.ScheduleTaskItemResponse;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.schedule.ScheduleAccess;
import com.wanji.know.schedule.ScheduleCreator;
import com.wanji.know.schedule.ScheduleExecutionService;
import com.wanji.know.schedule.ScheduleProperties;
import com.wanji.know.schedule.ScheduleQueryService;
import com.wanji.know.schedule.ScheduleSpec;
import com.wanji.know.schedule.ScheduleStore;
import com.wanji.know.schedule.ScheduleTaskState;
import com.wanji.know.service.IScheduleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 聊天定时任务应用服务实现：编排访问校验、事务存储、执行与查询。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScheduleServiceImpl implements IScheduleService {

    private final ScheduleAccess access;
    private final ScheduleStore store;
    private final ScheduleCreator scheduleCreator;
    private final ScheduleExecutionService executionService;
    private final ScheduleQueryService queryService;
    private final ScheduleProperties props;
    private final AiScheduledTaskMapper taskMapper;

    @Override
    public ScheduleOptionsResponse options() {
        return access.options();
    }

    @Override
    public List<ScheduleTaskItemResponse> list(Long userId) {
        return queryService.list(userId);
    }

    @Override
    public Long create(Long userId, String username, ScheduleSpec spec) {
        return scheduleCreator.create(userId, username, spec);
    }

    @Override
    public void update(Long taskId, Long userId, ScheduleSpec spec) {
        if (spec == null) {
            throw new ServiceException("任务配置不能为空");
        }
        AiAgent agent = access.requireUsableAgent(spec.getAgentId());
        access.requireModeAvailable(spec.getMode(), agent);
        access.requireEnabledModelForAgent(spec.getModelId(), agent);
        access.requireGeneralKnowledgeScope(agent);
        store.updateTask(taskId, userId, spec, now());
    }

    @Override
    public void delete(Long taskId, Long userId) {
        store.delete(taskId, userId);
    }

    @Override
    public void pause(Long taskId, Long userId) {
        store.pause(taskId, userId);
    }

    @Override
    public void resume(Long taskId, Long userId) {
        AiScheduledTask task = taskMapper.selectById(taskId);
        requireOwned(task, userId);

        ScheduleSpec spec = parseSpec(task.getSpecJson());
        AiAgent agent = access.requireUsableAgent(spec.getAgentId());
        access.requireModeAvailable(spec.getMode(), agent);
        access.requireEnabledModelForAgent(spec.getModelId(), agent);
        access.requireGeneralKnowledgeScope(agent);
        access.requireOwnedSession(task.getSessionId(), task.getAgentId(), task.getUserKey());

        store.resume(taskId, userId, now());
    }

    @Override
    public Long execute(Long taskId, Long userId) {
        return executionService.executeManual(taskId, userId, now());
    }

    @Override
    public List<ScheduleRunItemResponse> history(Long taskId, Long userId, Long before) {
        return queryService.history(taskId, userId, before);
    }

    @Override
    public String progress(Long taskId, Long userId) {
        return queryService.progress(taskId, userId);
    }

    @Override
    public void markRead(Long taskId, Long userId, Long through) {
        queryService.markRead(taskId, userId, through);
    }

    private void requireOwned(AiScheduledTask task, Long userId) {
        if (task == null
                || ScheduleTaskState.DELETED.equals(task.getState())
                || !task.getUserId().equals(userId)) {
            throw new ServiceException("任务不存在或无权限");
        }
    }

    private ScheduleSpec parseSpec(String json) {
        try {
            ScheduleSpec spec = ScheduleSpec.fromJson(json);
            spec.normalize();
            return spec;
        } catch (Exception e) {
            throw new ServiceException("任务配置损坏，请重新创建");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(props.zoneId());
    }
}
