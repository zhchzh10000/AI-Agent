package com.wanji.know.schedule;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiScheduledTaskProposal;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskProposalMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

/**
 * 定时任务草案事务边界：创建 pending、确认创建、取消与清理批次。
 *
 * <p><b>固定锁顺序：草案行 → sys_user 行 → 新会话/任务插入。</b>
 * 确认与取消都先锁定草案行，再调用现有创建链路（其内部锁定 sys_user 行并插入新记录）；
 * 后续不得新增反向嵌套路径，避免死锁。</p>
 *
 * <p>确认时若草案已到期，只提交 pending → expired 条件更新并返回状态结果（由应用服务映射为业务错误），
 * 不通过异常回滚该状态；任务创建失败则由 ServiceException 回滚整个事务，草案保持 pending。</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScheduleProposalStore {

    private final AiScheduledTaskProposalMapper proposalMapper;
    private final AiScheduledTaskMapper taskMapper;
    private final ScheduleCreator scheduleCreator;
    private final ScheduleProperties props;

    /** 确认事务结果。 */
    public enum ConfirmOutcome {
        CREATED,
        ALREADY_CONFIRMED,
        EXPIRED,
        CANCELLED
    }

    public record ConfirmTxResult(ConfirmOutcome outcome, Long taskId) {
    }

    /** 取消事务结果。 */
    public enum CancelOutcome {
        CANCELLED,
        ALREADY_CANCELLED,
        EXPIRED
    }

    public record CancelTxResult(CancelOutcome outcome) {
    }

    /**
     * 短事务创建 pending 草案：锁定用户行 → 校验 pending 硬上限 → 插入。
     * 事务内不允许包含模型调用、网络请求或文件/Shell 操作。
     */
    @Transactional
    public AiScheduledTaskProposal createPending(Long userId, String userKey, Long agentId,
                                                 Long sessionId, Long messageId,
                                                 ScheduleSpec spec, LocalDateTime now) {
        taskMapper.lockUserRow(userId);
        Date nowDate = toDate(now);
        int pending = proposalMapper.countPendingByUser(userId, nowDate);
        if (pending >= props.getMaxPendingProposalsPerUser()) {
            throw new ServiceException("待确认的定时任务草案过多（最多 "
                    + props.getMaxPendingProposalsPerUser() + " 个），请先确认或取消现有草案");
        }

        AiScheduledTaskProposal proposal = new AiScheduledTaskProposal();
        proposal.setUserId(userId);
        proposal.setUserKey(userKey);
        proposal.setAgentId(agentId);
        proposal.setSessionId(sessionId);
        proposal.setMessageId(messageId);
        proposal.setSpecJson(spec.toJson());
        proposal.setState(ScheduleProposalState.PENDING);
        proposal.setExpireAt(toDate(now.plusMinutes(props.getProposalTtlMinutes())));
        proposal.setCreateTime(nowDate);
        proposal.setUpdateTime(nowDate);
        proposalMapper.insert(proposal);
        return proposal;
    }

    /**
     * 确认并创建任务。锁顺序：草案行 → sys_user 行 → 新会话/任务插入。
     */
    @Transactional
    public ConfirmTxResult confirmAndCreate(Long proposalId, Long userId, String username,
                                            LocalDateTime now) {
        if (!props.isNlCreateEnabled()) {
            throw new ServiceException("自然语言创建定时任务未开放");
        }
        AiScheduledTaskProposal proposal = requireOwnedForUpdate(proposalId, userId);
        String state = proposal.getState();
        if (ScheduleProposalState.CONFIRMED.equals(state)) {
            return new ConfirmTxResult(ConfirmOutcome.ALREADY_CONFIRMED, proposal.getTaskId());
        }
        if (ScheduleProposalState.CANCELLED.equals(state)) {
            return new ConfirmTxResult(ConfirmOutcome.CANCELLED, null);
        }
        if (ScheduleProposalState.EXPIRED.equals(state)) {
            return new ConfirmTxResult(ConfirmOutcome.EXPIRED, null);
        }

        Date nowDate = toDate(now);
        if (proposal.getExpireAt() == null || !proposal.getExpireAt().after(nowDate)) {
            // 条件更新后正常提交，由应用服务返回“已过期”业务错误，避免状态被异常回滚
            proposalMapper.expireById(proposalId, userId, nowDate);
            return new ConfirmTxResult(ConfirmOutcome.EXPIRED, null);
        }

        ScheduleSpec spec;
        try {
            spec = ScheduleSpec.fromJson(proposal.getSpecJson());
            spec.normalize();
        } catch (Exception e) {
            throw new ServiceException("草案配置损坏，请重新提出");
        }

        Long taskId = scheduleCreator.create(userId, username, spec);
        int rows = proposalMapper.confirm(proposalId, userId, taskId, nowDate);
        if (rows != 1) {
            throw new ServiceException("草案状态已变化，请刷新后重试");
        }
        return new ConfirmTxResult(ConfirmOutcome.CREATED, taskId);
    }

    /**
     * 取消草案。锁顺序与确认一致；终态不可被覆盖。
     */
    @Transactional
    public CancelTxResult cancel(Long proposalId, Long userId, LocalDateTime now) {
        AiScheduledTaskProposal proposal = requireOwnedForUpdate(proposalId, userId);
        String state = proposal.getState();
        if (ScheduleProposalState.CONFIRMED.equals(state)) {
            throw new ServiceException("草案已创建任务，不能取消，请到定时任务中删除任务");
        }
        if (ScheduleProposalState.CANCELLED.equals(state)) {
            return new CancelTxResult(CancelOutcome.ALREADY_CANCELLED);
        }
        if (ScheduleProposalState.EXPIRED.equals(state)) {
            return new CancelTxResult(CancelOutcome.EXPIRED);
        }
        Date nowDate = toDate(now);
        if (proposal.getExpireAt() == null || !proposal.getExpireAt().after(nowDate)) {
            proposalMapper.expireById(proposalId, userId, nowDate);
            return new CancelTxResult(CancelOutcome.EXPIRED);
        }
        int rows = proposalMapper.cancel(proposalId, userId, nowDate);
        if (rows == 0) {
            throw new ServiceException("草案状态已变化，请刷新后重试");
        }
        return new CancelTxResult(CancelOutcome.CANCELLED);
    }

    /** 清理批次：到期的 pending 草案置为 expired（每批最多 batchSize）。 */
    @Transactional
    public int expireOneBatch(LocalDateTime now) {
        return proposalMapper.expirePendingByCondition(toDate(now), props.getProposalCleanupBatchSize());
    }

    /** 清理批次：删除超过保留期的 cancelled/expired 草案（每批最多 batchSize）。 */
    @Transactional
    public int deleteOneBatch(LocalDateTime now) {
        LocalDateTime cutoffLocal = now.minusDays(props.getProposalTerminalRetentionDays());
        List<Long> ids = proposalMapper.selectTerminalCleanupIds(
                toDate(cutoffLocal), props.getProposalCleanupBatchSize());
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return proposalMapper.deleteByIds(ids);
    }

    private AiScheduledTaskProposal requireOwnedForUpdate(Long proposalId, Long userId) {
        AiScheduledTaskProposal proposal = proposalMapper.selectByIdForUpdate(proposalId);
        if (proposal == null || !proposal.getUserId().equals(userId)) {
            throw new ServiceException("草案不存在或无权限");
        }
        return proposal;
    }

    private Date toDate(LocalDateTime time) {
        return ScheduleTimeUtils.toDate(time, zone());
    }

    private ZoneId zone() {
        return props.zoneId();
    }
}
