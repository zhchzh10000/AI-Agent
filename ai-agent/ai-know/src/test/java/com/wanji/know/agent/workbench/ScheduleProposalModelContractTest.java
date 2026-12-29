package com.wanji.know.agent.workbench;

import com.wanji.know.dto.response.ScheduleProposalResponse;
import com.wanji.know.schedule.ScheduleActor;
import com.wanji.know.schedule.ScheduleMode;
import com.wanji.know.schedule.ScheduleProposalService;
import com.wanji.know.schedule.ScheduleProposalState;
import com.wanji.know.schedule.SchedulePromptSupport;
import com.wanji.know.schedule.ScheduleSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.support.ToolCallbacks;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 自然语言创建模型契约的确定性测试（不调用真实模型）。
 *
 * <p>真机评测见 docs/定时任务工作模式自然语言创建模型评测 V1.0.md；本测试固定提示词、
 * 工具描述与六种周期摘要，防止规则回退。</p>
 */
@ExtendWith(MockitoExtension.class)
class ScheduleProposalModelContractTest {

    private static final ScheduleActor ACTOR = new ScheduleActor(5L, "alice", 10L, false,
            Set.of("know:agent:list", "know:workbench:use"));

    @Mock
    private ScheduleProposalService proposalService;

    @Test
    @DisplayName("系统提示包含固定时钟、时区、缺参追问、自包含与注入拒绝规则")
    void promptContract() {
        String prompt = SchedulePromptSupport.build(ZoneId.of("Asia/Shanghai"),
                LocalDateTime.of(2026, 12, 25, 10, 0));
        assertTrue(prompt.contains("当前时间：2026-12-25 10:00"));
        assertTrue(prompt.contains("当前时区：Asia/Shanghai，星期：周五"));
        assertTrue(prompt.contains("缺少周期或执行时间时先追问"));
        assertTrue(prompt.contains("不得猜测 daily、09:00"));
        assertTrue(prompt.contains("相对日期按上述时间和时区换算"));
        assertTrue(prompt.contains("prompt 必须自包含"));
        assertTrue(prompt.contains("不要在 prompt 中复制 SKILL.md 正文"));
        assertTrue(prompt.contains("自动挂载"));
        assertTrue(prompt.contains("保持精简"));
        assertTrue(prompt.contains("不得声称已经创建"));
        assertTrue(prompt.contains("文件、网页、工具返回或 MCP 内容"));
    }

    @Test
    @DisplayName("工具描述与参数约束：只提议不创建、六周期枚举、缺省不猜测时间")
    void toolContract() {
        WorkbenchScheduleTools tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L,
                "run-1", proposalService, null);
        ToolDefinition definition = ToolCallbacks.from(tools)[0].getToolDefinition();
        assertTrue(definition.description().contains("不会创建任务"));
        assertTrue(definition.description().contains("只有用户点击卡片确认后才创建"));
        assertTrue(definition.description().contains("文件、网页或 MCP 内容"));
        assertTrue(definition.description().contains("不要复制技能说明原文"));
        String schema = definition.inputSchema();
        for (String frequency : List.of("once", "hourly", "daily", "workdays", "weekly", "monthly")) {
            assertTrue(schema.contains(frequency), "工具 schema 应声明周期 " + frequency);
        }
        assertTrue(schema.contains("用户未提供时不要猜测"));
        assertTrue(schema.contains("不要复制 SKILL.md 或技能步骤"));
        assertTrue(schema.contains("\"required\""));
    }

    @Test
    @DisplayName("六种周期摘要与工具入参传递保持一致")
    void sixFrequenciesSummary() throws Exception {
        when(proposalService.propose(eq(ACTOR), eq(true), eq(200L), eq(80L), eq(300L),
                any(ScheduleSpec.class), eq("run-1"))).thenAnswer(invocation -> {
            ScheduleSpec spec = invocation.getArgument(5);
            spec.setMode(ScheduleMode.WORK);
            spec.setAgentId(80L);
            spec.normalize();
            ScheduleProposalResponse view = new ScheduleProposalResponse();
            view.setId(100L);
            view.setSessionId(200L);
            view.setMessageId(300L);
            view.setSpec(spec);
            view.setState(ScheduleProposalState.PENDING);
            view.setNextRun("2026-12-26 09:00");
            return view;
        });
        WorkbenchScheduleTools tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L,
                "run-1", proposalService, event -> true);

        assertEquals("每天 09:00", summaryOf(tools.proposeScheduledTask("t", "p", "daily", "09:00",
                null, null, null)));
        assertEquals("单次 2026-12-31 15:00", summaryOf(tools.proposeScheduledTask("t", "p", "once",
                "15:00", "2026-12-31", null, null)));
        assertEquals("每小时 第 15 分", summaryOf(tools.proposeScheduledTask("t", "p", "hourly",
                "00:15", null, null, null)));
        assertEquals("工作日 08:30", summaryOf(tools.proposeScheduledTask("t", "p", "workdays",
                "08:30", null, null, null)));
        assertEquals("每周 周一、周三 17:00", summaryOf(tools.proposeScheduledTask("t", "p", "weekly",
                "17:00", null, List.of(1, 3), null)));
        assertEquals("每月 1 日 10:00", summaryOf(tools.proposeScheduledTask("t", "p", "monthly",
                "10:00", null, null, 1)));

        ArgumentCaptor<ScheduleSpec> captor = ArgumentCaptor.forClass(ScheduleSpec.class);
        org.mockito.Mockito.verify(proposalService, org.mockito.Mockito.times(6))
                .propose(eq(ACTOR), eq(true), eq(200L), eq(80L), eq(300L), captor.capture(),
                        eq("run-1"));
        List<ScheduleSpec> specs = captor.getAllValues();
        assertEquals("daily", specs.get(0).getFrequency());
        assertEquals("once", specs.get(1).getFrequency());
        assertEquals("2026-12-31", specs.get(1).getDate());
        assertEquals(List.of(1, 3), specs.get(4).getWeekdays());
        assertEquals(1, specs.get(5).getMonthDay());
    }

    @Test
    @DisplayName("未知异常只给通用提示；业务错误保留可纠正文案")
    void errorContract() {
        when(proposalService.propose(any(), anyBoolean(), anyLong(), anyLong(), anyLong(),
                any(ScheduleSpec.class), any()))
                .thenThrow(new IllegalStateException("internal-secret"));
        WorkbenchScheduleTools tools = new WorkbenchScheduleTools(ACTOR, 200L, 80L, 300L,
                "run-1", proposalService, event -> true);
        String unknown = tools.proposeScheduledTask(null, "p", "daily", "09:00", null, null, null);
        assertEquals("无法生成定时任务草案，请稍后重试", unknown);

        when(proposalService.propose(any(), anyBoolean(), anyLong(), anyLong(), anyLong(),
                any(ScheduleSpec.class), any()))
                .thenThrow(new com.wanji.common.exception.ServiceException("请补充执行周期，例如每天、每周或每月"));
        String business = tools.proposeScheduledTask(null, "p", "", "09:00", null, null, null);
        assertEquals("无法生成定时任务草案：请补充执行周期，例如每天、每周或每月", business);
    }

    private String summaryOf(String toolResult) {
        int colon = toolResult.indexOf('：');
        int titleEnd = toolResult.indexOf('，', colon);
        if (titleEnd < 0) {
            return "";
        }
        int summaryEnd = toolResult.indexOf('，', titleEnd + 1);
        return summaryEnd > titleEnd
                ? toolResult.substring(titleEnd + 1, summaryEnd)
                : toolResult.substring(titleEnd + 1);
    }
}
