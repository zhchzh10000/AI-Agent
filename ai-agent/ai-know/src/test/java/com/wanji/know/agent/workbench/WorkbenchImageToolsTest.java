package com.wanji.know.agent.workbench;

import com.wanji.know.chat.image.ImageMediaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkbenchImageToolsTest {

    @TempDir
    Path sessionDir;

    private ChatModel chatModel;

    private WorkbenchImageTools tools;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        tools = new WorkbenchImageTools(sessionDir, chatModel, new ImageMediaSupport());
    }

    @Test
    void analyzesWorkspaceImageWithCurrentChatModel() throws Exception {
        Path outputs = Files.createDirectories(sessionDir.resolve("outputs"));
        Path image = outputs.resolve("code.png");
        ImageIO.write(new BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB), "png", image.toFile());
        ChatResponse chatResponse = response("7429");
        when(chatModel.call(any(Prompt.class))).thenReturn(chatResponse);

        String result = tools.analyzeImage("outputs/code.png", "图片中的数字是什么？");

        assertEquals("7429", result);
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        UserMessage userMessage = (UserMessage) captor.getValue().getInstructions().get(0);
        assertEquals("图片中的数字是什么？", userMessage.getText());
        assertEquals(1, userMessage.getMedia().size());
    }

    @Test
    void returnsTimeoutWhenVisionModelBlocks() throws Exception {
        Path image = sessionDir.resolve("slow.png");
        ImageIO.write(new BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB), "png", image.toFile());
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Thread.sleep(2000);
            return response("late");
        });
        WorkbenchImageTools timeoutTools = new WorkbenchImageTools(
            sessionDir, chatModel, new ImageMediaSupport(), 1);

        String result = timeoutTools.analyzeImage("slow.png", null);

        assertTrue(result.contains("超时"), result);
    }

    @Test
    void exposesExplicitToolName() {
        ToolCallback[] callbacks = ToolCallbacks.from(tools);

        assertEquals(1, callbacks.length);
        assertEquals("analyze_image", callbacks[0].getToolDefinition().name());
    }

    @Test
    void rejectsPathsOutsideWorkspaceWithoutCallingModel() {
        assertTrue(tools.analyzeImage("../outside.png", null).contains("失败"));
        assertTrue(tools.analyzeImage("https://example.com/a.png", null).contains("失败"));
        assertTrue(tools.analyzeImage("C:/temp/a.png", null).contains("失败"));

        verifyNoInteractions(chatModel);
    }

    @Test
    void returnsModelFailureAsToolText() throws Exception {
        Path image = sessionDir.resolve("code.png");
        ImageIO.write(new BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB), "png", image.toFile());
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("boom"));

        String result = tools.analyzeImage("code.png", null);

        assertTrue(result.contains("视觉模型调用失败"));
    }

    private static ChatResponse response(String text) {
        ChatResponse response = mock(ChatResponse.class);
        Generation generation = mock(Generation.class);
        AssistantMessage output = mock(AssistantMessage.class);
        when(response.getResult()).thenReturn(generation);
        when(generation.getOutput()).thenReturn(output);
        when(output.getText()).thenReturn(text);
        return response;
    }
}
