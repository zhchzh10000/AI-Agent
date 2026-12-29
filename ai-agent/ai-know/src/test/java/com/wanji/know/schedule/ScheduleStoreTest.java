package com.wanji.know.schedule;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.SessionExecutionAdmissionGuard;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiScheduledTask;
import com.wanji.know.domain.AiScheduledTaskRun;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.agent.workbench.WorkbenchSessionService;
import com.wanji.know.mapper.AiChatTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskRunMapper;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IGeneralAgentConfigService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ScheduleStore 领取与状态变更单测（不依赖数据库）。
 */
@ExtendWith(MockitoExtension.class)
class ScheduleStoreTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2030, 1, 1, 9, 0);

    @Mock
    private AiScheduledTaskMapper taskMapper;
    @Mock
    private AiScheduledTaskRunMapper runMapper;
    @Mock
    private AiChatTaskMapper aiChatTaskMapper;
    @Mock
    private ScheduleQuotaService quotaService;
    @Mock
    private SessionExecutionAdmissionGuard admissionGuard;
    @Mock
    private IAiChatService aiChatService;
    @Mock
    private WorkbenchSessionService workbenchSessionService;
    @Mock
    private WorkbenchProperties workbenchProperties;
    @Mock
    private IGeneralAgentConfigService generalAgentConfigService;

    private ScheduleProperties props;
    private ScheduleStore store;

    @BeforeAll
    static void initTableInfo() {
        // 纯单测没有 MyBatis 容器，需要手动初始化 Lambda 列缓存
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AiScheduledTask.class);
        TableInfoHelper.initTableInfo(assistant, AiScheduledTaskRun.class);
    }

    @BeforeEach
    void setUp() {
        props = new ScheduleProperties();
        store = new ScheduleStore(taskMapper, runMapper, aiChatTaskMapper, quotaService,
                admissionGuard, aiChatService, workbenchSessionService, workbenchProperties,
                generalAgentConfigService, props);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /** 模拟后台执行时的登录态与权限。 */
    private void loginWith(String permission) {
        LoginUser loginUser = new LoginUser(new SysUser(), Set.of(permission));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities()));
    }

    @Test
    @DisplayName("创建任务：创建固定会话并写入任务")
    void createTask() {
        ScheduleSpec spec = dailySpec();
        AiChatSession session = new AiChatSession();
        session.setId(305L);
        when(aiChatService.createSession(eq(1L), eq("定时任务：测试任务"), eq("u"), eq("schedule")))
                .thenReturn(session);
        doAnswer(inv -> {
            AiScheduledTask task = inv.getArgument(0);
            task.setId(42L);
            return 1;
        }).when(taskMapper).insert(any(AiScheduledTask.class));

        Long taskId = store.createTask(1L, "u", spec, NOW);

        assertEquals(42L, taskId);
        verify(quotaService).lockAndCheck(1L, true, true, false);
        verify(aiChatService).createSession(eq(1L), eq("定时任务：测试任务"), eq("u"), eq("schedule"));
    }

    @Test
    @DisplayName("工作模式未开放时拒绝创建工作任务")
    void createWorkModeRejectedWhenDisabled() {
        ScheduleSpec spec = dailySpec();
        spec.setMode(ScheduleMode.WORK);

        assertThrows(ServiceException.class, () -> store.createTask(1L, "u", spec, NOW));

        verify(workbenchSessionService, never()).create(anyString(), anyLong(), anyString());
        verify(taskMapper, never()).insert(any(AiScheduledTask.class));
    }

    @Test
    @DisplayName("创建工作模式任务：使用工作会话并写入 mode=work")
    void createWorkTask() {
        props.setWorkEnabled(true);
        when(workbenchProperties.isEnabled()).thenReturn(true);
        loginWith("know:workbench:use");

        ScheduleSpec spec = dailySpec();
        spec.setMode(ScheduleMode.WORK);
        AiChatSession session = new AiChatSession();
        session.setId(306L);
        when(workbenchSessionService.create("u", 1L, "定时任务：测试任务")).thenReturn(session);
        doAnswer(inv -> {
            AiScheduledTask task = inv.getArgument(0);
            task.setId(43L);
            return 1;
        }).when(taskMapper).insert(any(AiScheduledTask.class));

        Long taskId = store.createTask(1L, "u", spec, NOW);

        assertEquals(43L, taskId);
        verify(quotaService).lockAndCheck(1L, true, true, true);
        ArgumentCaptor<AiScheduledTask> captor = ArgumentCaptor.forClass(AiScheduledTask.class);
        verify(taskMapper).insert(captor.capture());
        assertEquals(ScheduleMode.WORK, captor.getValue().getMode());
        assertEquals(306L, captor.getValue().getSessionId());
        verify(aiChatService, never())
                .createSession(anyLong(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("创建工作模式任务：缺少工作台权限时拒绝")
    void createWorkTaskRejectedWithoutPermission() {
        props.setWorkEnabled(true);
        when(workbenchProperties.isEnabled()).thenReturn(true);

        ScheduleSpec spec = dailySpec();
        spec.setMode(ScheduleMode.WORK);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> store.createTask(1L, "u", spec, NOW));
        assertTrue(ex.getMessage().contains("工作模式权限"));
        verify(workbenchSessionService, never()).create(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("创建通用工作任务：工作会话与 mode=work")
    void createGeneralWorkTask() {
        props.setWorkEnabled(true);
        when(workbenchProperties.isEnabled()).thenReturn(true);
        AiAgent general = new AiAgent();
        general.setId(86L);
        general.setAgentType("GENERAL");
        when(generalAgentConfigService.getGeneralAgent()).thenReturn(general);
        when(generalAgentConfigService.isScheduleEnabled()).thenReturn(true);
        when(generalAgentConfigService.isEnabled()).thenReturn(true);
        when(generalAgentConfigService.isWorkModeEnabled()).thenReturn(true);
        loginWith("know:general:work");

        ScheduleSpec spec = dailySpec();
        spec.setAgentId(86L);
        spec.setMode(ScheduleMode.WORK);
        AiChatSession session = new AiChatSession();
        session.setId(307L);
        when(workbenchSessionService.create("u", 86L, "定时任务：测试任务")).thenReturn(session);
        doAnswer(inv -> {
            AiScheduledTask task = inv.getArgument(0);
            task.setId(44L);
            return 1;
        }).when(taskMapper).insert(any(AiScheduledTask.class));

        Long taskId = store.createTask(1L, "u", spec, NOW);

        assertEquals(44L, taskId);
        verify(quotaService).lockAndCheck(1L, true, true, true);
        ArgumentCaptor<AiScheduledTask> captor = ArgumentCaptor.forClass(AiScheduledTask.class);
        verify(taskMapper).insert(captor.capture());
        assertEquals(ScheduleMode.WORK, captor.getValue().getMode());
        assertEquals(307L, captor.getValue().getSessionId());
    }

    @Test
    @DisplayName("编辑任务：不允许从对话切换为工作")
    void updateModeSwitchRejected() {
        AiScheduledTask task = task("enabled", ScheduleTimeUtils.toDate(NOW.plusMinutes(30), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(0);

        ScheduleSpec spec = dailySpec();
        spec.setMode(ScheduleMode.WORK);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> store.updateTask(42L, 1L, spec, NOW));
        assertTrue(ex.getMessage().contains("不允许切换执行模式"));
    }

    @Test
    @DisplayName("自动领取工作模式任务：运行记录与结果均带 work")
    void claimWorkModeCarriesMode() {
        props.setWorkEnabled(true);
        AiScheduledTask task = task("enabled", ScheduleTimeUtils.toDate(NOW.minusMinutes(1), ZONE));
        task.setMode(ScheduleMode.WORK);
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(0);
        when(admissionGuard.lockAndHasRunningExecution(305L, ScheduleMode.WORK)).thenReturn(false);
        doAnswer(inv -> {
            AiScheduledTaskRun run = inv.getArgument(0);
            run.setId(102L);
            return 1;
        }).when(runMapper).insert(any(AiScheduledTaskRun.class));

        ClaimResult result = store.claim(42L, null, ScheduleTriggerKind.TIMER, NOW);

        assertNotNull(result);
        assertEquals(ScheduleMode.WORK, result.mode());
        ArgumentCaptor<AiScheduledTaskRun> captor = ArgumentCaptor.forClass(AiScheduledTaskRun.class);
        verify(runMapper).insert(captor.capture());
        assertEquals(ScheduleMode.WORK, captor.getValue().getMode());
    }

    @Test
    @DisplayName("自动领取：到期任务插入运行并推进下次时间")
    void claimTimerDue() {
        AiScheduledTask task = task("enabled", ScheduleTimeUtils.toDate(NOW.minusMinutes(1), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(0);
        when(admissionGuard.lockAndHasRunningExecution(305L, ScheduleMode.CHAT)).thenReturn(false);
        doAnswer(inv -> {
            AiScheduledTaskRun run = inv.getArgument(0);
            run.setId(100L);
            return 1;
        }).when(runMapper).insert(any(AiScheduledTaskRun.class));

        ClaimResult result = store.claim(42L, null, ScheduleTriggerKind.TIMER, NOW);

        assertNotNull(result);
        assertEquals(100L, result.runId());
        assertEquals(42L, result.taskId());
        assertEquals(ScheduleMode.CHAT, result.mode());
        verify(runMapper).insert(any(AiScheduledTaskRun.class));
        verify(taskMapper).update(isNull(), any());
    }

    @Test
    @DisplayName("自动领取：未到期返回 null")
    void claimTimerNotDue() {
        AiScheduledTask task = task("enabled", ScheduleTimeUtils.toDate(NOW.plusMinutes(5), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);

        assertNull(store.claim(42L, null, ScheduleTriggerKind.TIMER, NOW));
        verify(runMapper, never()).insert(any(AiScheduledTaskRun.class));
    }

    @Test
    @DisplayName("自动领取：会话有普通聊天在跑时跳过，不推进计划")
    void claimTimerSessionBusy() {
        AiScheduledTask task = task("enabled", ScheduleTimeUtils.toDate(NOW.minusMinutes(1), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(0);
        when(admissionGuard.lockAndHasRunningExecution(305L, ScheduleMode.CHAT)).thenReturn(true);

        assertNull(store.claim(42L, null, ScheduleTriggerKind.TIMER, NOW));
        verify(runMapper, never()).insert(any(AiScheduledTaskRun.class));
        verify(taskMapper, never()).update(isNull(), any());
    }

    @Test
    @DisplayName("手动领取：已暂停任务可执行，不推进 next_run")
    void claimManualPaused() {
        AiScheduledTask task = task("paused", ScheduleTimeUtils.toDate(NOW.plusMinutes(30), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(0);
        when(admissionGuard.lockAndHasRunningExecution(305L, ScheduleMode.CHAT)).thenReturn(false);
        doAnswer(inv -> {
            AiScheduledTaskRun run = inv.getArgument(0);
            run.setId(101L);
            return 1;
        }).when(runMapper).insert(any(AiScheduledTaskRun.class));

        ClaimResult result = store.claim(42L, 1L, ScheduleTriggerKind.MANUAL, NOW);

        assertNotNull(result);
        assertEquals(101L, result.runId());
        assertNull(result.scheduledAt());
        verify(taskMapper, never()).update(isNull(), any());
    }

    @Test
    @DisplayName("自动领取：配置损坏时暂停任务且不创建运行")
    void claimTimerInvalidSpecPausesTask() {
        AiScheduledTask task = task("enabled", ScheduleTimeUtils.toDate(NOW.minusMinutes(1), ZONE));
        task.setSpecJson("{\"frequency\":\"yearly\",\"time\":\"09:00\"}");
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(0);
        when(admissionGuard.lockAndHasRunningExecution(305L, ScheduleMode.CHAT)).thenReturn(false);

        assertNull(store.claim(42L, null, ScheduleTriggerKind.TIMER, NOW));

        verify(runMapper, never()).insert(any(AiScheduledTaskRun.class));
        verify(taskMapper).update(isNull(), any());
    }

    @Test
    @DisplayName("暂停：非启用状态拒绝")
    void pauseNonEnabledRejected() {
        AiScheduledTask task = task("paused", ScheduleTimeUtils.toDate(NOW.plusMinutes(30), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);

        assertThrows(ServiceException.class, () -> store.pause(42L, 1L));
        verify(taskMapper, never()).update(isNull(), any());
    }

    @Test
    @DisplayName("删除：运行中拒绝")
    void deleteRunningRejected() {
        AiScheduledTask task = task("enabled", ScheduleTimeUtils.toDate(NOW.plusMinutes(30), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(1);

        assertThrows(ServiceException.class, () -> store.delete(42L, 1L));
        verify(taskMapper, never()).update(isNull(), any());
    }

    @Test
    @DisplayName("恢复：启用配额不足时拒绝")
    void resumeQuotaRejected() {
        AiScheduledTask task = task("paused", ScheduleTimeUtils.toDate(NOW.plusMinutes(30), ZONE));
        when(taskMapper.selectByIdForUpdate(42L)).thenReturn(task);
        when(runMapper.countRunning(42L)).thenReturn(0);
        doThrow(new ServiceException("同时启用的定时任务最多 3 个，请先暂停其他任务"))
                .when(quotaService).lockAndCheck(1L, false, true, false);

        assertThrows(ServiceException.class, () -> store.resume(42L, 1L, NOW));
        verify(taskMapper, never()).update(isNull(), any());
    }

    private ScheduleSpec dailySpec() {        ScheduleSpec spec = new ScheduleSpec();
        spec.setTitle("测试任务");
        spec.setPrompt("测试指令");
        spec.setAgentId(1L);
        spec.setFrequency("daily");
        spec.setTime("09:00");
        spec.setMode(ScheduleMode.CHAT);
        spec.setWeekdays(List.of());
        return spec;
    }

    private AiScheduledTask task(String state, java.util.Date nextRun) {
        AiScheduledTask task = new AiScheduledTask();
        task.setId(42L);
        task.setUserId(1L);
        task.setUserKey("u");
        task.setAgentId(1L);
        task.setSessionId(305L);
        task.setState(state);
        task.setMode(ScheduleMode.CHAT);
        task.setSpecJson(dailySpec().toJson());
        task.setNextRun(nextRun);
        return task;
    }
}
