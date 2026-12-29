package com.wanji.know.agent.workbench;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.wanji.know.domain.AiAgentRun;
import com.wanji.know.domain.AiAgentRunStep;
import com.wanji.know.mapper.AiAgentRunMapper;
import com.wanji.know.mapper.AiAgentRunStepMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.apache.ibatis.builder.MapperBuilderAssistant;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkbenchRunAuditServiceStaleTest {

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        TableInfoHelper.initTableInfo(assistant, AiAgentRun.class);
        TableInfoHelper.initTableInfo(assistant, AiAgentRunStep.class);
    }

    @Mock
    private AiAgentRunMapper runMapper;

    @Mock
    private AiAgentRunStepMapper stepMapper;

    @Mock
    private AiChatMessageMapper messageMapper;

    private WorkbenchRunAuditService auditService;

    @BeforeEach
    void setUp() {
        auditService = new WorkbenchRunAuditService(runMapper, stepMapper, messageMapper);
    }

    @Test
    void cancelStaleRunsMarksActiveRowsAndSteps() {
        AiAgentRun run = new AiAgentRun();
        run.setRunId("run-1");
        run.setStatus("RUNNING");
        run.setStartedAt(new Date(System.currentTimeMillis() - 60 * 60_000L));
        when(runMapper.selectList(any())).thenReturn(List.of(run));
        when(runMapper.update(any(), any())).thenReturn(1);

        int cancelled = auditService.cancelStaleRuns(new Date(), "服务重启");

        assertEquals(1, cancelled);
        verify(stepMapper).update(any(), any());
    }

    @Test
    void markStaleSkipsAlreadyFinishedRun() {
        boolean marked = auditService.markStale("run-1", 1000L, "服务重启");

        assertFalse(marked);
        verify(stepMapper, never()).update(any(), any());
    }

    @Test
    void markStaleUpdatesStepsWhenRunWasActive() {
        when(runMapper.update(any(), any())).thenReturn(1);

        boolean marked = auditService.markStale("run-1", 1000L, "服务重启");

        assertTrue(marked);
        verify(stepMapper).update(any(), any());
    }
}
