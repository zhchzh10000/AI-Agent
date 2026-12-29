package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.schedule.ScheduleActor;
import com.wanji.know.schedule.ScheduleProposalService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工作台定时任务工具注入闸门单测：默认关闭、Runner 关闭、会话归属与服务层判定。
 */
@ExtendWith(MockitoExtension.class)
class WorkbenchScheduleToolInjectionTest {

    @Mock
    private ScheduleProposalService proposalService;

    private final ScheduleActor actor = new ScheduleActor(5L, "alice", 10L, false,
            Set.of("know:agent:list", "know:workbench:use"));

    private AiChatSession session() {
        AiChatSession session = new AiChatSession();
        session.setId(200L);
        session.setAgentId(80L);
        session.setUserKey("alice");
        session.setSource("workbench");
        return session;
    }

    private AiAgent agent() {
        AiAgent agent = new AiAgent();
        agent.setId(80L);
        return agent;
    }

    @Test
    @DisplayName("默认关闭：allowScheduleCreation=false 不注入且不调用资格判定（Runner 两处默认值）")
    void disabledByDefault() {
        AiChatSession session = session();
        AiAgent agent = agent();
        assertFalse(WorkbenchStreamService.shouldInjectScheduleTool(
                proposalService, false, actor, session, agent));
        verify(proposalService, never()).canPropose(actor, session, agent);
    }

    @Test
    @DisplayName("空 actor/session/agent 不注入")
    void nullContexts() {
        AiChatSession session = session();
        AiAgent agent = agent();
        assertFalse(WorkbenchStreamService.shouldInjectScheduleTool(
                proposalService, true, null, session, agent));
        assertFalse(WorkbenchStreamService.shouldInjectScheduleTool(
                proposalService, true, actor, null, agent));
        assertFalse(WorkbenchStreamService.shouldInjectScheduleTool(
                proposalService, true, actor, session, null));
        verify(proposalService, never()).canPropose(actor, session, agent);
    }

    @Test
    @DisplayName("允许时委托服务层 canPropose 判定")
    void delegatesToServiceGate() {
        AiChatSession session = session();
        AiAgent agent = agent();
        when(proposalService.canPropose(actor, session, agent)).thenReturn(false);
        assertFalse(WorkbenchStreamService.shouldInjectScheduleTool(
                proposalService, true, actor, session, agent));

        when(proposalService.canPropose(actor, session, agent)).thenReturn(true);
        assertTrue(WorkbenchStreamService.shouldInjectScheduleTool(
                proposalService, true, actor, session, agent));
    }
}
