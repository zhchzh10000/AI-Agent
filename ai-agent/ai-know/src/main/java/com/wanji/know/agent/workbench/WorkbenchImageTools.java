package com.wanji.know.agent.workbench;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.image.ImageMediaSupport;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 工作台按需图片识别工具。
 */
public class WorkbenchImageTools {

    private static final String DEFAULT_QUESTION = "请描述图片内容，并准确提取其中的关键文字、数据、图表和异常信息。";

    private final Path sessionDir;

    private final ChatModel chatModel;

    private final ImageMediaSupport imageSupport;

    private final int timeoutSeconds;

    private final long runDeadlineAt;

    private static final ExecutorService VISION_EXECUTOR = new ThreadPoolExecutor(
            4, 4, 60L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(8),
            new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "workbench-vision");
                    thread.setDaemon(true);
                    return thread;
                }
            }, new ThreadPoolExecutor.AbortPolicy());

    public WorkbenchImageTools(Path sessionDir, ChatModel chatModel, ImageMediaSupport imageSupport) {
        this(sessionDir, chatModel, imageSupport, 120, Long.MAX_VALUE);
    }

    public WorkbenchImageTools(Path sessionDir, ChatModel chatModel, ImageMediaSupport imageSupport,
            int timeoutSeconds) {
        this(sessionDir, chatModel, imageSupport, timeoutSeconds, Long.MAX_VALUE);
    }

    public WorkbenchImageTools(Path sessionDir, ChatModel chatModel, ImageMediaSupport imageSupport,
            int timeoutSeconds, long runDeadlineAt) {
        this.sessionDir = sessionDir.toAbsolutePath().normalize();
        this.chatModel = chatModel;
        this.imageSupport = imageSupport;
        this.timeoutSeconds = Math.max(1, timeoutSeconds);
        this.runDeadlineAt = runDeadlineAt;
    }

    @Tool(name = "analyze_image", description = "识别当前工作区内的一张已有图片。"
        + "仅在任务需要查看图片内容、提取文字、分析图表或检查生成结果时调用。"
        + "path 必须是工作区相对路径，例如 uploads/a.png 或 outputs/chart.png；不要自动识别新生成的图片。")
    public String analyzeImage(
            @ToolParam(description = "当前工作区内的图片相对路径") String path,
            @ToolParam(description = "希望从图片中了解的问题；为空时进行通用描述和文字提取", required = false)
            String question) {
        try {
            Path imagePath = resolveWorkspaceImage(path);
            Media media = imageSupport.toMedia(imagePath);
            String prompt = question == null || question.isBlank() ? DEFAULT_QUESTION : question.trim();
            UserMessage userMessage = UserMessage.builder()
                .text(prompt)
                .media(media)
                .build();
            int effectiveTimeout = timeoutSeconds;
            if (runDeadlineAt > 0 && runDeadlineAt != Long.MAX_VALUE) {
                long remainingSeconds = (runDeadlineAt - System.currentTimeMillis()) / 1000L;
                if (remainingSeconds <= 0) {
                    return "运行已接近最大时长，请停止调用图片识别并总结已有结果";
                }
                effectiveTimeout = (int) Math.min(effectiveTimeout, remainingSeconds);
            }
            java.util.concurrent.Future<ChatResponse> future;
            try {
                future = VISION_EXECUTOR.submit(() -> chatModel.call(new Prompt(userMessage)));
            } catch (java.util.concurrent.RejectedExecutionException e) {
                return "图片识别服务繁忙，请稍后重试";
            }
            ChatResponse response;
            try {
                response = future.get(effectiveTimeout, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                future.cancel(true);
                return "图片识别超时（" + effectiveTimeout + " 秒），请稍后重试";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                future.cancel(true);
                return "图片识别被中断";
            }
            if (response == null || response.getResult() == null || response.getResult().getOutput() == null
                    || response.getResult().getOutput().getText() == null
                    || response.getResult().getOutput().getText().isBlank()) {
                return "图片识别失败：视觉模型未返回内容";
            }
            return response.getResult().getOutput().getText().trim();
        } catch (ServiceException e) {
            return "图片识别失败：" + e.getMessage();
        } catch (Exception e) {
            return "图片识别失败：视觉模型调用失败";
        }
    }

    private Path resolveWorkspaceImage(String rawPath) {
        if (rawPath == null || rawPath.isBlank() || rawPath.length() > 4096) {
            throw new ServiceException("图片路径不能为空");
        }
        String path = rawPath.trim();
        if (path.matches("^[A-Za-z][A-Za-z0-9+.-]*:.*") || path.startsWith("/")
                || path.startsWith("\\") || path.startsWith("~")) {
            throw new ServiceException("图片路径必须是工作区相对路径");
        }
        try {
            Path root = sessionDir.toRealPath();
            Path candidate = sessionDir.resolve(path).normalize();
            if (!candidate.startsWith(sessionDir)) {
                throw new ServiceException("图片路径超出当前工作区");
            }
            Path realPath = candidate.toRealPath();
            if (!realPath.startsWith(root) || !Files.isRegularFile(realPath)) {
                throw new ServiceException("图片不存在或路径超出当前工作区");
            }
            return realPath;
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("图片不存在或路径无效");
        }
    }
}
