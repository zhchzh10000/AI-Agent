package com.wanji.know.schedule;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定时任务容量校验：单用户未删除任务 ≤50、同时启用 ≤3、启用工作模式 ≤2。
 *
 * <p>必须在已有事务内调用；通过锁定 {@code sys_user} 行把同一用户的
 * 创建/复制/恢复串行化，保证多实例并发下也不突破上限。</p>
 */
@Service
@RequiredArgsConstructor
public class ScheduleQuotaService {

    private final AiScheduledTaskMapper taskMapper;
    private final ScheduleProperties props;

    /**
     * 锁定用户行并校验容量。
     *
     * @param userId          用户 ID
     * @param checkTotal      是否校验未删除任务总数
     * @param checkEnabled    是否校验启用任务数
     * @param checkWorkEnabled 是否校验启用的工作模式任务数
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockAndCheck(Long userId, boolean checkTotal, boolean checkEnabled,
                             boolean checkWorkEnabled) {
        taskMapper.lockUserRow(userId);
        checkWithoutLock(userId, checkTotal, checkEnabled, checkWorkEnabled);
    }

    /**
     * 仅做容量预检，不锁定用户行；用于草案提议阶段提示用户，最终仍以确认阶段加锁校验为准。
     */
    public void checkWithoutLock(Long userId, boolean checkTotal, boolean checkEnabled,
                                 boolean checkWorkEnabled) {
        if (checkTotal && taskMapper.countByUserNonDeleted(userId) >= props.getMaxTasksPerUser()) {
            throw new ServiceException("单个用户最多创建 " + props.getMaxTasksPerUser()
                    + " 个定时任务，请先删除不再使用的任务");
        }
        if (checkEnabled && taskMapper.countEnabledByUser(userId) >= props.getMaxEnabledPerUser()) {
            throw new ServiceException("同时启用的定时任务最多 " + props.getMaxEnabledPerUser()
                    + " 个，请先暂停其他任务");
        }
        if (checkWorkEnabled
                && taskMapper.countWorkEnabledByUser(userId) >= props.getMaxWorkEnabledPerUser()) {
            throw new ServiceException("同时启用的工作模式定时任务最多 "
                    + props.getMaxWorkEnabledPerUser() + " 个，请先暂停其他工作任务");
        }
    }
}
