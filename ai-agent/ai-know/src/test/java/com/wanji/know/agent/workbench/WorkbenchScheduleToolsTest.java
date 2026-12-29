package com.wanji.know.agent.workbench;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.dto.response.ScheduleProposalResponse;
import com.wanji.know.schedule.ScheduleActor;
import com.wanji.know.schedule.ScheduleMode;
import com.wanji.know.schedule.ScheduleProposalService;
import com.wanji.know.schedule.ScheduleProposalState;
import com.wanji.know.schedule.ScheduleSpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工作台定时任务草案工具单测：草案术语、事件发送与异常脱敏。
 */
@ExtendWith(MockitoExtension.class)
class WorkbenchScheduleToolsTest {

    private static final ScheduleActor ACTOR = new ScheduleActor(5L, "alice", 10L, false,
            Set.of("know:agent:list", "know:workbench:use"));

    @Mock
    private ScheduleProposalService proposalService;

    private WorkbenchScheduleTools tools;

    @BeforeEach
    void setUp() {
        tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L, "run-1",
                proposalService, event -> true);
    }

    private ScheduleProposalResponse view() {
        ScheduleSpec spec = new ScheduleSpec();
        spec.setTitle("每日销售汇总");
        spec.setPrompt("汇总昨天销售数据并生成报告");
        spec.setAgentId(80L);
        spec.setMode(ScheduleMode.WORK);
        spec.setFrequency("daily");
        spec.setTime("09:00");
        spec.normalize();
        ScheduleProposalResponse view = new ScheduleProposalResponse();
        view.setId(100L);
        view.setSessionId(200L);
        view.setMessageId(300L);
        view.setAgentId(80L);
        view.setAgentName("数据分析助手");
        view.setSpec(spec);
        view.setNextRun("2026-12-26 09:00");
        view.setState(ScheduleProposalState.PENDING);
        view.setTimezone("Asia/Shanghai");
        return view;
    }

    @Test
    @DisplayName("成功：返回草案文案与草案 ID，发送 schedule_proposal 事件")
    void successEmitsEvent() {
        AtomicReference<Map<String, String>> emitted = new AtomicReference<>();
        tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L, "run-1",
                proposalService, event -> {
                    emitted.set(event);
                    return true;
                });
        when(proposalService.propose(eq(ACTOR), eq(true), eq(200L), eq(80L), eq(300L),
                any(ScheduleSpec.class), eq("run-1"))).thenReturn(view());

        String result = tools.proposeScheduledTask("每日销售汇总", "汇总昨天销售数据并生成报告",
                "daily", "09:00", null, null, null);

        assertTrue(result.contains("已生成定时任务草案（草案 ID: 100）"));
        assertTrue(result.contains("每天 09:00"));
        assertTrue(result.contains("预计下次执行 2026-12-26 09:00"));
        assertTrue(result.contains("请勿声称任务已创建"));
        assertEquals("schedule_proposal", emitted.get().get("eventType"));
        JSONObject data = JSONUtil.parseObj(emitted.get().get("data"));
        assertEquals(100L, data.getLong("id"));
        assertEquals(200L, data.getLong("sessionId"));
        assertEquals(300L, data.getLong("messageId"));
        assertEquals("pending", data.getStr("state"));
    }

    @Test
    @DisplayName("业务异常：返回可纠正文案，不发送事件")
    void businessError() {
        when(proposalService.propose(any(), anyBoolean(), anyLong(), anyLong(), anyLong(),
                any(ScheduleSpec.class), any()))
                .thenThrow(new ServiceException("请补充执行时间，例如 09:00"));
        tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L, "run-1",
                proposalService, event -> {
                    throw new AssertionError("不应发送事件");
                });

        String result = tools.proposeScheduledTask(null, "汇总数据", "daily", "", null, null, null);

        assertEquals("无法生成定时任务草案：请补充执行时间，例如 09:00", result);
    }

    @Test
    @DisplayName("未知异常：只返回通用文案，不泄露内部异常信息")
    void unknownErrorIsSanitized() {
        when(proposalService.propose(any(), anyBoolean(), anyLong(), anyLong(), anyLong(),
                any(ScheduleSpec.class), any()))
                .thenThrow(new IllegalStateException("数据库密码=secret 内部堆栈"));

        String result = tools.proposeScheduledTask(null, "汇总数据", "daily", "09:00", null,
                List.of(1), null);

        assertEquals("无法生成定时任务草案，请稍后重试", result);
        assertFalse(result.contains("secret"));
    }

    @Test
    @DisplayName("事件发送失败或空发送器：草案已落库，工具仍返回成功文案")
    void eventFailureDoesNotFailTool() {
        when(proposalService.propose(any(), anyBoolean(), anyLong(), anyLong(), anyLong(),
                any(ScheduleSpec.class), any())).thenReturn(view());
        tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L, "run-1",
                proposalService, event -> false);

        String result = tools.proposeScheduledTask(null, "汇总数据", "weekly", "17:30",
                null, List.of(1, 5), null);
        assertTrue(result.contains("已生成定时任务草案（草案 ID: 100）"));

        tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L, "run-1",
                proposalService, null);
        String result2 = tools.proposeScheduledTask(null, "汇总数据", "monthly", "08:15",
                null, null, 1);
        assertTrue(result2.contains("已生成定时任务草案（草案 ID: 100）"));
    }

    @Test
    @DisplayName("工具仅调用 propose，不调用任何直接创建入口")
    void onlyProposes() {
        when(proposalService.propose(any(), anyBoolean(), anyLong(), anyLong(), anyLong(),
                any(ScheduleSpec.class), any())).thenReturn(view());

        tools.proposeScheduledTask(null, "汇总数据", "once", "10:00", "2026-12-26", null, null);

        verify(proposalService).propose(eq(ACTOR), eq(true), eq(200L), eq(80L), eq(300L),
                any(ScheduleSpec.class), eq("run-1"));
        verify(proposalService, never()).confirm(any(), any(), any());
        verify(proposalService, never()).cancel(any(), any());
    }
}
