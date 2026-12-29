package com.wanji.know.schedule;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiAgent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 定时任务创建实现：复用现有访问校验与 {@link ScheduleStore#createTask}。
 */
@Service
@RequiredArgsConstructor
public class ScheduleCreationService implements ScheduleCreator {

    private final ScheduleAccess access;
    private final ScheduleStore store;
    private final ScheduleProperties props;

    @Override
    public Long create(Long userId, String username, ScheduleSpec spec) {
        if (spec == null) {
            throw new ServiceException("任务配置不能为空");
        }
        AiAgent agent = access.requireUsableAgent(spec.getAgentId());
        access.requireModeAvailable(spec.getMode(), agent);
        access.requireEnabledModelForAgent(spec.getModelId(), agent);
        access.requireGeneralKnowledgeScope(agent);
        return store.createTask(userId, username, spec,
                LocalDateTime.now(props.zoneId()));
    }
}
