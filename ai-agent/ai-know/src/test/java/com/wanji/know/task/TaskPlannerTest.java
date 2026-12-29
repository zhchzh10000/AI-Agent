package com.wanji.know.task;

import com.wanji.know.model.ModelManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskPlannerTest {

    private ChatModel chatModel;
    private TaskPlanner planner;

    @BeforeEach
    void setUp() {
        ModelManager modelManager = mock(ModelManager.class);
        chatModel = mock(ChatModel.class);
        when(modelManager.getChatModel(1L)).thenReturn(chatModel);
        ChatResponse response = mock(ChatResponse.class);
        Generation generation = mock(Generation.class);
        when(response.getResult()).thenReturn(generation);
        when(generation.getOutput()).thenReturn(new AssistantMessage("[]"));
        when(chatModel.call(any(Prompt.class))).thenReturn(response);
        planner = new TaskPlanner(modelManager);
    }

    @Test
    void pureCurrentTurnImageDoesNotForceRetrieveKb() {
        List<TaskStep> steps = planner.plan("看图", 1L, 4, false, false, true, false);

        String system = captureSystemPrompt();
        assertTrue(system.contains("当前轮图片"));
        assertFalse(system.contains("必须至少规划一个 retrieve_kb 步骤用于阅读理解附件内容"));
        assertEquals("answer", steps.get(0).getStepType());
    }

    @Test
    void documentAttachmentStillForcesRetrieveKb() {
        planner.plan("读文档", 1L, 4, false, true, false, false);

        String system = captureSystemPrompt();
        assertTrue(system.contains("文档附件，必须至少规划一个 retrieve_kb"));
    }

    private String captureSystemPrompt() {
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        Object first = captor.getValue().getInstructions().get(0);
        return ((SystemMessage) first).getText();
    }
}
