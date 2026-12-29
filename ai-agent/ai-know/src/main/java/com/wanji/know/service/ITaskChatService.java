package com.wanji.know.service;

import com.wanji.know.dto.request.TaskChatRequest;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 任务模式聊天服务。
 *
 * <p>一次「工作任务模式」执行：会话归属 → 任务规划 → 逐步执行 → 汇总交付，
 * 全程在单个 SSE 请求内完成（K8s 多实例无粘性，状态落 {@code ai_chat_task}）。
 */
public interface ITaskChatService {

    /**
     * 任务模式流式回答。
     *
     * @param req      任务模式请求
     * @param username 登录用户名（公开端为空）
     * @return SSE 事件流：start → stage(task_plan) → stage(task_step×N) → chunk/think → references → complete
     */
    Flux<Map<String, String>> streamTaskChat(TaskChatRequest req, String username);
}
