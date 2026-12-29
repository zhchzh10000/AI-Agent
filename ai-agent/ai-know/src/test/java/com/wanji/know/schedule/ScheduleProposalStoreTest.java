package com.wanji.know.schedule;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiScheduledTaskProposal;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskProposalMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ScheduleProposalStore 事务边界与状态机单测（不依赖数据库）。
 */
@ExtendWith(MockitoExtension.class)
class ScheduleProposalStoreTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    @Mock
    private AiScheduledTaskProposalMapper proposalMapper;
    @Mock
    private AiScheduledTaskMapper taskMapper;
    @Mock
    private ScheduleCreator scheduleService;

    private ScheduleProperties props;
    private ScheduleProposalStore store;

    @BeforeEach
    void setUp() {
        props = new ScheduleProperties();
        props.setWorkEnabled(true);
        props.setNlCreateEnabled(true);
        store = new ScheduleProposalStore(proposalMapper, taskMapper, scheduleService, props);
    }

    private ScheduleSpec spec() {
        ScheduleSpec spec = new ScheduleSpec();
        spec.setTitle("每日汇总");
        spec.setPrompt("汇总昨天销售数据");
        spec.setAgentId(80L);
        spec.setMode(ScheduleMode.WORK);
        spec.setModelId(null);
        spec.setFrequency("daily");
        spec.setTime("09:00");
        spec.normalize();
        return spec;
    }

    private AiScheduledTaskProposal proposal(String state, Date expireAt) {
        AiScheduledTaskProposal p = new AiScheduledTaskProposal();
        p.setId(100L);
        p.setUserId(5L);
        p.setUserKey("alice");
        p.setAgentId(80L);
        p.setSessionId(200L);
        p.setMessageId(300L);
        p.setSpecJson(spec().toJson());
        p.setState(state);
        p.setExpireAt(expireAt);
        return p;
    }

    private Date toDate(LocalDateTime time) {
        return ScheduleTimeUtils.toDate(time, ZONE);
    }

    @Test
    @DisplayName("创建草案：锁用户行 → 统计 pending → 插入，返回 pending 实体")
    void createPendingOrderAndValues() {
        when(proposalMapper.countPendingByUser(eq(5L), any(Date.class))).thenReturn(2);
        when(proposalMapper.insert(any(AiScheduledTaskProposal.class))).thenAnswer(invocation -> {
            AiScheduledTaskProposal p = invocation.getArgument(0);
            p.setId(100L);
            return 1;
        });

        AiScheduledTaskProposal saved = store.createPending(5L, "alice", 80L, 200L, 300L,
                spec(), NOW);

        InOrder order = inOrder(taskMapper, proposalMapper);
        order.verify(taskMapper).lockUserRow(5L);
        order.verify(proposalMapper).countPendingByUser(eq(5L), eq(toDate(NOW)));
        order.verify(proposalMapper).insert(any(AiScheduledTaskProposal.class));
        assertEquals(100L, saved.getId());
        assertEquals(ScheduleProposalState.PENDING, saved.getState());
        assertEquals("alice", saved.getUserKey());
        assertEquals(200L, saved.getSessionId());
        assertEquals(300L, saved.getMessageId());
        assertEquals(toDate(NOW.plusMinutes(props.getProposalTtlMinutes())), saved.getExpireAt());
        assertNotNull(saved.getSpecJson());
    }

    @Test
    @DisplayName("创建草案：pending 达到硬上限时拒绝")
    void createPendingLimit() {
        when(proposalMapper.countPendingByUser(eq(5L), any(Date.class))).thenReturn(10);
        ServiceException ex = assertThrows(ServiceException.class,
                () -> store.createPending(5L, "alice", 80L, 200L, 300L, spec(), NOW));
        assertTrue(ex.getMessage().contains("待确认的定时任务草案过多"));
        verify(proposalMapper, never()).insert(any(AiScheduledTaskProposal.class));
    }

    @Test
    @DisplayName("确认：pending 已到期时条件更新为 expired 并返回 EXPIRED，不创建任务")
    void confirmExpiredCommitsState() {
        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.PENDING, toDate(NOW.minusMinutes(1))));
        when(proposalMapper.expireById(100L, 5L, toDate(NOW))).thenReturn(1);

        ScheduleProposalStore.ConfirmTxResult result = store.confirmAndCreate(100L, 5L, "alice", NOW);

        assertEquals(ScheduleProposalStore.ConfirmOutcome.EXPIRED, result.outcome());
        verify(proposalMapper).expireById(100L, 5L, toDate(NOW));
        verify(scheduleService, never()).create(anyLong(), any(), any());
        verify(proposalMapper, never()).confirm(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("确认：已确认草案幂等返回原任务 ID，不重复创建")
    void confirmIdempotent() {
        AiScheduledTaskProposal p = proposal(ScheduleProposalState.CONFIRMED,
                toDate(NOW.plusHours(1)));
        p.setTaskId(900L);
        when(proposalMapper.selectByIdForUpdate(100L)).thenReturn(p);

        ScheduleProposalStore.ConfirmTxResult result = store.confirmAndCreate(100L, 5L, "alice", NOW);

        assertEquals(ScheduleProposalStore.ConfirmOutcome.ALREADY_CONFIRMED, result.outcome());
        assertEquals(900L, result.taskId());
        verify(scheduleService, never()).create(anyLong(), any(), any());
        verify(proposalMapper, never()).confirm(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("确认：已取消/已过期终态不再创建")
    void confirmTerminalStates() {
        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.CANCELLED, toDate(NOW.plusHours(1))));
        assertEquals(ScheduleProposalStore.ConfirmOutcome.CANCELLED,
                store.confirmAndCreate(100L, 5L, "alice", NOW).outcome());

        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.EXPIRED, toDate(NOW.minusHours(1))));
        assertEquals(ScheduleProposalStore.ConfirmOutcome.EXPIRED,
                store.confirmAndCreate(100L, 5L, "alice", NOW).outcome());
        verify(scheduleService, never()).create(anyLong(), any(), any());
    }

    @Test
    @DisplayName("确认：pending 正常创建，顺序为草案行锁 → 创建 → 确认更新")
    void confirmCreatesTask() {
        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.PENDING, toDate(NOW.plusMinutes(30))));
        when(scheduleService.create(eq(5L), eq("alice"), any(ScheduleSpec.class))).thenReturn(900L);
        when(proposalMapper.confirm(100L, 5L, 900L, toDate(NOW))).thenReturn(1);

        ScheduleProposalStore.ConfirmTxResult result = store.confirmAndCreate(100L, 5L, "alice", NOW);

        assertEquals(ScheduleProposalStore.ConfirmOutcome.CREATED, result.outcome());
        assertEquals(900L, result.taskId());
        ArgumentCaptor<ScheduleSpec> captor = ArgumentCaptor.forClass(ScheduleSpec.class);
        InOrder order = inOrder(proposalMapper, scheduleService);
        order.verify(proposalMapper).selectByIdForUpdate(100L);
        order.verify(scheduleService).create(eq(5L), eq("alice"), captor.capture());
        order.verify(proposalMapper).confirm(100L, 5L, 900L, toDate(NOW));
        assertEquals(ScheduleMode.WORK, captor.getValue().getMode());
        assertEquals("每日汇总", captor.getValue().getTitle());
    }

    @Test
    @DisplayName("确认：创建失败时异常抛出且不更新草案状态（事务回滚由外层负责）")
    void confirmCreateFailure() {
        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.PENDING, toDate(NOW.plusMinutes(30))));
        when(scheduleService.create(eq(5L), eq("alice"), any(ScheduleSpec.class)))
                .thenThrow(new ServiceException("同时启用的工作模式定时任务最多 2 个"));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> store.confirmAndCreate(100L, 5L, "alice", NOW));
        assertTrue(ex.getMessage().contains("最多 2 个"));
        verify(proposalMapper, never()).confirm(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("确认：开关关闭时直接拒绝且不锁草案")
    void confirmDisabled() {
        props.setNlCreateEnabled(false);
        assertThrows(ServiceException.class, () -> store.confirmAndCreate(100L, 5L, "alice", NOW));
        verify(proposalMapper, never()).selectByIdForUpdate(anyLong());
        verify(scheduleService, never()).create(anyLong(), any(), any());
    }

    @Test
    @DisplayName("确认/取消：非本人草案拒绝")
    void ownershipChecked() {
        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.PENDING, toDate(NOW.plusMinutes(30))));
        assertThrows(ServiceException.class, () -> store.confirmAndCreate(100L, 99L, "other", NOW));
        assertThrows(ServiceException.class, () -> store.cancel(100L, 99L, NOW));
        verify(scheduleService, never()).create(anyLong(), any(), any());
    }

    @Test
    @DisplayName("取消：pending → cancelled；终态幂等或拒绝覆盖 confirmed")
    void cancelStateMachine() {
        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.PENDING, toDate(NOW.plusMinutes(30))));
        when(proposalMapper.cancel(100L, 5L, toDate(NOW))).thenReturn(1);
        assertEquals(ScheduleProposalStore.CancelOutcome.CANCELLED, store.cancel(100L, 5L, NOW).outcome());
        verify(proposalMapper).cancel(100L, 5L, toDate(NOW));

        AiScheduledTaskProposal cancelled = proposal(ScheduleProposalState.CANCELLED,
                toDate(NOW.plusMinutes(30)));
        when(proposalMapper.selectByIdForUpdate(100L)).thenReturn(cancelled);
        assertEquals(ScheduleProposalStore.CancelOutcome.ALREADY_CANCELLED,
                store.cancel(100L, 5L, NOW).outcome());

        AiScheduledTaskProposal confirmed = proposal(ScheduleProposalState.CONFIRMED,
                toDate(NOW.plusMinutes(30)));
        confirmed.setTaskId(900L);
        when(proposalMapper.selectByIdForUpdate(100L)).thenReturn(confirmed);
        assertThrows(ServiceException.class, () -> store.cancel(100L, 5L, NOW));
        verify(proposalMapper, times(1)).cancel(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("取消：pending 已到期时条件更新为 expired 并返回 EXPIRED")
    void cancelExpiredPending() {
        when(proposalMapper.selectByIdForUpdate(100L))
                .thenReturn(proposal(ScheduleProposalState.PENDING, toDate(NOW.minusMinutes(1))));
        when(proposalMapper.expireById(100L, 5L, toDate(NOW))).thenReturn(1);
        assertEquals(ScheduleProposalStore.CancelOutcome.EXPIRED, store.cancel(100L, 5L, NOW).outcome());
        verify(proposalMapper).expireById(100L, 5L, toDate(NOW));
        verify(proposalMapper, never()).cancel(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("清理批次：使用配置的批量大小与保留期")
    void cleanupBatches() {
        props.setProposalCleanupBatchSize(500);
        props.setProposalTerminalRetentionDays(7);
        when(proposalMapper.expirePendingByCondition(toDate(NOW), 500)).thenReturn(500);
        when(proposalMapper.selectTerminalCleanupIds(toDate(NOW.minusDays(7)), 500))
                .thenReturn(List.of(1L, 2L));
        when(proposalMapper.deleteByIds(List.of(1L, 2L))).thenReturn(2);

        assertEquals(500, store.expireOneBatch(NOW));
        assertEquals(2, store.deleteOneBatch(NOW));
        verify(proposalMapper).expirePendingByCondition(toDate(NOW), 500);
        verify(proposalMapper).deleteByIds(List.of(1L, 2L));
    }
}
