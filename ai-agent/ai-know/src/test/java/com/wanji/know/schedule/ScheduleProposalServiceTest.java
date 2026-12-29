package com.wanji.know.schedule;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.agent.workbench.WorkbenchSkillService;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiScheduledTask;
import com.wanji.know.domain.AiScheduledTaskProposal;
import com.wanji.know.dto.response.ScheduleProposalConfirmResponse;
import com.wanji.know.dto.response.ScheduleProposalListResponse;
import com.wanji.know.dto.response.ScheduleProposalResponse;
import com.wanji.know.dto.workbench.WorkbenchSkillView;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskProposalMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ScheduleProposalService 单测：开关、权限语义、字段固定、缺参拒绝、分页与批量组装。
 */
@ExtendWith(MockitoExtension.class)
class ScheduleProposalServiceTest {

    private static final Long USER_ID = 5L;
    private static final Long AGENT_ID = 80L;
    private static final Long SESSION_ID = 200L;
    private static final Long MESSAGE_ID = 300L;
    private static final ScheduleActor ACTOR = new ScheduleActor(USER_ID, "alice", 10L, false,
            Set.of("know:agent:list", "know:workbench:use"));

    @Mock
    private AiScheduledTaskProposalMapper proposalMapper;
    @Mock
    private AiScheduledTaskMapper taskMapper;
    @Mock
    private AiAgentMapper agentMapper;
    @Mock
    private AiChatSessionMapper sessionMapper;
    @Mock
    private ScheduleAccess access;
    @Mock
    private ScheduleQuotaService quotaService;
    @Mock
    private ScheduleProposalStore store;
    @Mock
    private WorkbenchProperties workbenchProperties;
    @Mock
    private WorkbenchSkillService skillService;

    private ScheduleProperties props;
    private ScheduleProposalService service;

    @BeforeEach
    void setUp() {
        props = new ScheduleProperties();
        props.setWorkEnabled(true);
        props.setNlCreateEnabled(true);
        service = new ScheduleProposalService(proposalMapper, taskMapper, agentMapper, sessionMapper,
                access, quotaService, store, props, workbenchProperties, skillService);
    }

    private AiAgent agent() {
        AiAgent agent = new AiAgent();
        agent.setId(AGENT_ID);
        agent.setName("数据分析助手");
        agent.setAgentType(AgentType.NORMAL);
        return agent;
    }

    private AiChatSession session() {
        AiChatSession session = new AiChatSession();
        session.setId(SESSION_ID);
        session.setAgentId(AGENT_ID);
        session.setUserKey("alice");
        session.setSource("workbench");
        session.setDeleted(0L);
        return session;
    }

    private ScheduleSpec input() {
        ScheduleSpec spec = new ScheduleSpec();
        spec.setTitle("每日销售汇总");
        spec.setPrompt("汇总昨天销售数据并生成报告");
        spec.setFrequency("daily");
        spec.setTime("09:00");
        spec.setMode("chat");
        spec.setAgentId(999L);
        spec.setModelId(77L);
        return spec;
    }

    private void stubProposeHappyPath() {
        AiAgent agent = agent();
        when(sessionMapper.selectById(SESSION_ID)).thenReturn(session());
        when(access.requireUsableAgent(AGENT_ID, ACTOR)).thenReturn(agent);
        when(skillService.listSkills("alice")).thenReturn(List.of(
                WorkbenchSkillView.builder().instanceId(1L).enabled(true).build(),
                WorkbenchSkillView.builder().instanceId(2L).enabled(false).build(),
                WorkbenchSkillView.builder().instanceId(3L).enabled(true).build()));
        when(store.createPending(eq(USER_ID), eq("alice"), eq(AGENT_ID), eq(SESSION_ID),
                eq(MESSAGE_ID), any(ScheduleSpec.class), any())).thenAnswer(invocation -> {
                    ScheduleSpec saved = invocation.getArgument(5);
                    AiScheduledTaskProposal p = new AiScheduledTaskProposal();
                    p.setId(100L);
                    p.setUserId(USER_ID);
                    p.setUserKey("alice");
                    p.setAgentId(AGENT_ID);
                    p.setSessionId(SESSION_ID);
                    p.setMessageId(MESSAGE_ID);
                    p.setSpecJson(saved.toJson());
                    p.setState(ScheduleProposalState.PENDING);
                    p.setExpireAt(ScheduleTimeUtils.toDate(
                            ((java.time.LocalDateTime) invocation.getArgument(6)).plusHours(24),
                            props.zoneId()));
                    return p;
                });
    }

    @Test
    @DisplayName("提议：服务端固定 mode=work/agentId/模型为空，忽略入参伪造值")
    void proposeFixesServerFields() {
        stubProposeHappyPath();
        ScheduleSpec spec = input();

        ScheduleProposalResponse response = service.propose(ACTOR, true, SESSION_ID,
                AGENT_ID, MESSAGE_ID, spec, "run-1");

        assertEquals(100L, response.getId());
        assertEquals(ScheduleMode.WORK, spec.getMode());
        assertEquals(AGENT_ID, spec.getAgentId());
        assertNull(spec.getModelId());
        assertEquals(ScheduleMode.WORK, response.getSpec().getMode());
        assertEquals("数据分析助手", response.getAgentName());
        assertEquals(ScheduleProposalState.PENDING, response.getState());
        assertEquals("Asia/Shanghai", response.getTimezone());
        assertNotNull(response.getNextRun());
        assertEquals(2, response.getEnabledWorkSkillCount());
        assertNull(response.getPromptWarning());
        verify(access).requireModeAvailable(eq(ScheduleMode.WORK), any(AiAgent.class), eq(ACTOR));
        verify(access).requireEnabledModelForAgent(isNull(), any(AiAgent.class));
        verify(quotaService).checkWithoutLock(USER_ID, true, true, true);
    }

    @Test
    @DisplayName("提议：任务内容疑似复制技能说明时返回软提示，不阻断生成")
    void proposeSetsPromptWarningForSkillDoc() {
        stubProposeHappyPath();
        ScheduleSpec spec = input();
        spec.setPrompt("---\nname: daily-report\ndescription: 日报\n---\n汇总昨天销售数据");

        ScheduleProposalResponse response = service.propose(ACTOR, true, SESSION_ID,
                AGENT_ID, MESSAGE_ID, spec, "run-1");

        assertEquals(100L, response.getId());
        assertNotNull(response.getPromptWarning());
        assertTrue(response.getPromptWarning().contains("疑似包含技能说明原文"));
    }

    @Test
    @DisplayName("提议：使用调度配置时区生成响应并校验下次执行时间")
    void proposeUsesConfiguredZone() {
        props.setZone("UTC");
        stubProposeHappyPath();
        ScheduleSpec spec = input();
        spec.setPrompt("按月汇总销售数据");
        spec.setFrequency("monthly");
        spec.setMonthDay(1);
        spec.setTime("00:30");

        ScheduleProposalResponse response = service.propose(ACTOR, true, SESSION_ID,
                AGENT_ID, MESSAGE_ID, spec, "run-zone");

        assertEquals("UTC", response.getTimezone());
        assertNotNull(response.getNextRun());
        verify(access).requireModeAvailable(eq(ScheduleMode.WORK), any(AiAgent.class), eq(ACTOR));
    }

    @Test
    @DisplayName("提议：缺少原始 frequency/time 时先拒绝，不使用 normalize 默认值")
    void proposeRejectsMissingFrequencyOrTime() {
        when(sessionMapper.selectById(SESSION_ID)).thenReturn(session());
        when(access.requireUsableAgent(AGENT_ID, ACTOR)).thenReturn(agent());

        ScheduleSpec noFrequency = input();
        noFrequency.setFrequency("");
        ServiceException f = assertThrows(ServiceException.class,
                () -> service.propose(ACTOR, true, SESSION_ID, AGENT_ID, MESSAGE_ID, noFrequency, "r"));
        assertEquals("请补充执行周期，例如每天、每周或每月", f.getMessage());

        ScheduleSpec noTime = input();
        noTime.setTime("  ");
        ServiceException t = assertThrows(ServiceException.class,
                () -> service.propose(ACTOR, true, SESSION_ID, AGENT_ID, MESSAGE_ID, noTime, "r"));
        assertEquals("请补充执行时间，例如 09:00", t.getMessage());
        verify(store, never()).createPending(anyLong(), any(), anyLong(), anyLong(), anyLong(), any(), any());
    }

    @Test
    @DisplayName("提议：标题为空时从 prompt 截取最多 64 字符")
    void proposeDerivesTitle() {
        stubProposeHappyPath();
        ScheduleSpec spec = input();
        spec.setTitle(" ");
        spec.setPrompt("  " + "甲".repeat(80) + "  ");

        ScheduleProposalResponse response = service.propose(ACTOR, true, SESSION_ID,
                AGENT_ID, MESSAGE_ID, spec, "run-1");

        assertEquals(64, response.getSpec().getTitle().length());
        assertEquals("甲".repeat(64), response.getSpec().getTitle());
    }

    @Test
    @DisplayName("提议：空 actor、非交互来源、开关关闭、跨用户会话与聊天会话均拒绝")
    void proposeRejections() {
        assertThrows(ServiceException.class, () -> service.propose(null, true, SESSION_ID,
                AGENT_ID, MESSAGE_ID, input(), "r"));
        assertThrows(ServiceException.class, () -> service.propose(ACTOR, false, SESSION_ID,
                AGENT_ID, MESSAGE_ID, input(), "r"));

        props.setNlCreateEnabled(false);
        assertThrows(ServiceException.class, () -> service.propose(ACTOR, true, SESSION_ID,
                AGENT_ID, MESSAGE_ID, input(), "r"));
        props.setNlCreateEnabled(true);

        AiChatSession foreign = session();
        foreign.setUserKey("bob");
        when(sessionMapper.selectById(SESSION_ID)).thenReturn(foreign);
        ServiceException cross = assertThrows(ServiceException.class, () -> service.propose(
                ACTOR, true, SESSION_ID, AGENT_ID, MESSAGE_ID, input(), "r"));
        assertEquals("只能在本人会话中生成定时任务草案", cross.getMessage());

        AiChatSession chat = session();
        chat.setSource("platform");
        when(sessionMapper.selectById(SESSION_ID)).thenReturn(chat);
        ServiceException chatEx = assertThrows(ServiceException.class, () -> service.propose(
                ACTOR, true, SESSION_ID, AGENT_ID, MESSAGE_ID, input(), "r"));
        assertEquals("仅工作模式会话允许生成定时任务草案", chatEx.getMessage());
    }

    @Test
    @DisplayName("注入闸门：开关、know:agent:list、会话归属与智能体校验任一失败即 false")
    void canProposeMatrix() {
        AiAgent agent = agent();
        AiChatSession session = session();
        when(workbenchProperties.isEnabled()).thenReturn(true);
        when(access.requireUsableAgent(AGENT_ID, ACTOR)).thenReturn(agent);

        assertTrue(service.canPropose(ACTOR, session, agent));

        ScheduleActor noEntry = new ScheduleActor(USER_ID, "alice", 10L, false,
                Set.of("know:workbench:use"));
        assertFalse(service.canPropose(noEntry, session, agent));

        ScheduleActor wildcard = new ScheduleActor(USER_ID, "alice", 10L, false,
                Set.of("know:agent:list", "know:workbench:*"));
        assertTrue(service.canPropose(wildcard, session, agent));

        assertFalse(service.canPropose(new ScheduleActor(USER_ID, "bob", 10L, false,
                ACTOR.permissions()), session, agent));

        props.setNlCreateEnabled(false);
        assertFalse(service.canPropose(ACTOR, session, agent));
        props.setNlCreateEnabled(true);

        when(workbenchProperties.isEnabled()).thenReturn(false);
        assertFalse(service.canPropose(ACTOR, session, agent));
        when(workbenchProperties.isEnabled()).thenReturn(true);

        doThrow(new ServiceException("智能体未发布，不能创建定时任务"))
                .when(access).requireUsableAgent(AGENT_ID, ACTOR);
        assertFalse(service.canPropose(ACTOR, session, agent));
    }

    @Test
    @DisplayName("确认：开关关闭直接拒绝；过期映射业务错误并保留提交后的状态")
    void confirmGuards() {
        props.setNlCreateEnabled(false);
        assertThrows(ServiceException.class, () -> service.confirm(100L, USER_ID, "alice"));
        verify(store, never()).confirmAndCreate(anyLong(), anyLong(), any(), any());

        props.setNlCreateEnabled(true);
        when(store.confirmAndCreate(eq(100L), eq(USER_ID), eq("alice"), any()))
                .thenReturn(new ScheduleProposalStore.ConfirmTxResult(
                        ScheduleProposalStore.ConfirmOutcome.EXPIRED, null));
        ServiceException expired = assertThrows(ServiceException.class,
                () -> service.confirm(100L, USER_ID, "alice"));
        assertEquals("草案已过期，请重新提出", expired.getMessage());

        when(store.confirmAndCreate(eq(100L), eq(USER_ID), eq("alice"), any()))
                .thenReturn(new ScheduleProposalStore.ConfirmTxResult(
                        ScheduleProposalStore.ConfirmOutcome.CANCELLED, null));
        assertThrows(ServiceException.class, () -> service.confirm(100L, USER_ID, "alice"));
    }

    @Test
    @DisplayName("确认响应：任务已删除时返回 deleted 且 nextRun 为空，不新建任务")
    void confirmResponseDeletedTask() {
        AiScheduledTaskProposal p = new AiScheduledTaskProposal();
        p.setId(100L);
        p.setSessionId(SESSION_ID);
        p.setSpecJson(inputWithValidFields().toJson());
        when(proposalMapper.selectById(100L)).thenReturn(p);
        AiScheduledTask deleted = new AiScheduledTask();
        deleted.setId(900L);
        deleted.setSessionId(888L);
        deleted.setState(ScheduleTaskState.DELETED);
        deleted.setSpecJson(inputWithValidFields().toJson());
        when(taskMapper.selectById(900L)).thenReturn(deleted);
        when(store.confirmAndCreate(eq(100L), eq(USER_ID), eq("alice"), any()))
                .thenReturn(new ScheduleProposalStore.ConfirmTxResult(
                        ScheduleProposalStore.ConfirmOutcome.ALREADY_CONFIRMED, 900L));

        ScheduleProposalConfirmResponse response = service.confirm(100L, USER_ID, "alice");

        assertEquals(900L, response.getTaskId());
        assertEquals(888L, response.getSessionId());
        assertEquals("每日销售汇总", response.getTitle());
        assertEquals(ScheduleTaskState.DELETED, response.getTaskState());
        assertNull(response.getNextRun());
        verify(store, times(1)).confirmAndCreate(anyLong(), anyLong(), any(), any());
    }

    private ScheduleSpec inputWithValidFields() {
        ScheduleSpec spec = input();
        spec.setTitle("每日销售汇总");
        spec.setMode(ScheduleMode.WORK);
        spec.setAgentId(AGENT_ID);
        spec.setModelId(null);
        spec.normalize();
        return spec;
    }

    @Test
    @DisplayName("确认响应：正常任务返回当前 taskState 与 nextRun")
    void confirmResponseActiveTask() {
        ScheduleSpec spec = inputWithValidFields();
        AiScheduledTaskProposal p = new AiScheduledTaskProposal();
        p.setId(100L);
        p.setSessionId(SESSION_ID);
        p.setSpecJson(spec.toJson());
        when(proposalMapper.selectById(100L)).thenReturn(p);
        AiScheduledTask task = new AiScheduledTask();
        task.setId(900L);
        task.setSessionId(888L);
        task.setState(ScheduleTaskState.ENABLED);
        task.setNextRun(ScheduleTimeUtils.toDate(java.time.LocalDateTime.of(2026, 12, 26, 9, 0),
                props.zoneId()));
        task.setSpecJson(spec.toJson());
        when(taskMapper.selectById(900L)).thenReturn(task);
        when(store.confirmAndCreate(eq(100L), eq(USER_ID), eq("alice"), any()))
                .thenReturn(new ScheduleProposalStore.ConfirmTxResult(
                        ScheduleProposalStore.ConfirmOutcome.CREATED, 900L));

        ScheduleProposalConfirmResponse response = service.confirm(100L, USER_ID, "alice");
        assertEquals(ScheduleTaskState.ENABLED, response.getTaskState());
        assertEquals("2026-12-26 09:00", response.getNextRun());
    }

    @Test
    @DisplayName("列表：30 条游标分页、批量加载智能体与技能、确认任务状态、损坏草案跳过")
    void listPaginationAndBatchAssembly() {
        props.setProposalPageSize(30);
        List<AiScheduledTaskProposal> rows = new ArrayList<>();
        for (int i = 0; i < 31; i++) {
            rows.add(proposalRow(1000L - i, ScheduleProposalState.PENDING, null,
                    inputWithValidFields().toJson()));
        }
        when(proposalMapper.selectPageBySession(USER_ID, SESSION_ID, null, 31)).thenReturn(rows);
        AiAgent agent = agent();
        when(agentMapper.selectBatchIds(any())).thenReturn(List.of(agent));
        when(skillService.listSkills("alice")).thenReturn(List.of(
                WorkbenchSkillView.builder().instanceId(1L).enabled(true).build()));

        ScheduleProposalListResponse response = service.list(USER_ID, "alice", SESSION_ID, null);

        verify(proposalMapper).expirePendingBySession(eq(USER_ID), eq(SESSION_ID), any(Date.class));
        verify(agentMapper, times(1)).selectBatchIds(any());
        verify(skillService, times(1)).listSkills("alice");
        assertEquals(30, response.getList().size());
        assertTrue(response.isHasMore());
        assertEquals(971L, response.getNextBeforeId());
        assertEquals(1000L, response.getList().get(0).getId());
        assertEquals("数据分析助手", response.getList().get(0).getAgentName());
        assertEquals(1, response.getList().get(0).getEnabledWorkSkillCount());
    }

    @Test
    @DisplayName("列表：confirmed 关联任务被删除时返回 deleted；损坏 spec 跳过")
    void listConfirmedDeletedAndCorruptSpec() {
        ScheduleSpec spec = inputWithValidFields();
        AiScheduledTaskProposal ok = proposalRow(10L, ScheduleProposalState.CONFIRMED, 900L,
                spec.toJson());
        AiScheduledTaskProposal corrupt = proposalRow(9L, ScheduleProposalState.PENDING, null,
                "{not-json");
        when(proposalMapper.selectPageBySession(USER_ID, SESSION_ID, null, 31))
                .thenReturn(List.of(ok, corrupt));
        when(agentMapper.selectBatchIds(any())).thenReturn(List.of(agent()));
        when(taskMapper.selectBatchIds(any())).thenReturn(List.of());
        when(skillService.listSkills("alice")).thenReturn(List.of());

        ScheduleProposalListResponse response = service.list(USER_ID, "alice", SESSION_ID, null);

        assertEquals(1, response.getList().size());
        ScheduleProposalResponse item = response.getList().get(0);
        assertEquals(ScheduleTaskState.DELETED, item.getTaskState());
        assertNull(item.getNextRun());
    }

    @Test
    @DisplayName("取消：已过期映射业务错误；正常取消成功")
    void cancelOutcomes() {
        when(store.cancel(eq(100L), eq(USER_ID), any()))
                .thenReturn(new ScheduleProposalStore.CancelTxResult(
                        ScheduleProposalStore.CancelOutcome.EXPIRED));
        ServiceException ex = assertThrows(ServiceException.class, () -> service.cancel(100L, USER_ID));
        assertEquals("草案已过期", ex.getMessage());

        when(store.cancel(eq(100L), eq(USER_ID), any()))
                .thenReturn(new ScheduleProposalStore.CancelTxResult(
                        ScheduleProposalStore.CancelOutcome.CANCELLED));
        service.cancel(100L, USER_ID);
    }

    @Test
    @DisplayName("清理：按批循环并在批次未满时停止")
    void cleanupOnce() {
        props.setProposalCleanupBatchSize(500);
        props.setProposalCleanupMaxBatches(5);
        when(store.expireOneBatch(any())).thenReturn(500, 0);
        when(store.deleteOneBatch(any())).thenReturn(500, 0);
        assertEquals(1000, service.cleanupOnce());
        verify(store, times(2)).expireOneBatch(any());
        verify(store, times(2)).deleteOneBatch(any());
    }

    private AiScheduledTaskProposal proposalRow(Long id, String state, Long taskId, String specJson) {
        AiScheduledTaskProposal p = new AiScheduledTaskProposal();
        p.setId(id);
        p.setUserId(USER_ID);
        p.setUserKey("alice");
        p.setAgentId(AGENT_ID);
        p.setSessionId(SESSION_ID);
        p.setMessageId(MESSAGE_ID);
        p.setSpecJson(specJson);
        p.setState(state);
        p.setTaskId(taskId);
        p.setExpireAt(new Date(System.currentTimeMillis() + 3_600_000L));
        return p;
    }
}
