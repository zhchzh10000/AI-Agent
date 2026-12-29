package com.wanji.web.controller.api;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.response.ChatResponseRsult;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.support.ChatConcurrencyLimiter;
import com.wanji.know.service.support.DeptAccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 聊天对外API接口（使用API Key认证）
 *
 * @author wanji
 * @date 2026-02-03
 */
@Tag(name = "智能体聊天API")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/chat")
public class AiChatApiController extends BaseController {

    private final IAiChatService aiChatService;
    private final AiAgentMapper aiAgentMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final DeptAccessGuard deptAccessGuard;
    private final ChatConcurrencyLimiter chatConcurrencyLimiter;

    /**
     * 部门归属校验：按 uniqueKey 解析智能体，当前用户部门须落在智能体归属部门树内。
     */
    private AjaxResult requireAgentDeptByUniqueKey(String uniqueKey) {
        if (StrUtil.isBlank(uniqueKey)) {
            return error("uniqueKey不能为空");
        }
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>()
                        .eq(AiAgent::getUniqueKey, uniqueKey)
        );
        if (agents.isEmpty()) {
            return error("智能体不存在或未发布！");
        }
        return deptAccessGuard.check(agents.get(0).getDeptId(), "没有权限：仅智能体所属部门可访问");
    }

    /**
     * 部门归属校验：按 sessionId 解析所属智能体。
     */
    private AjaxResult requireAgentDeptBySessionId(Long sessionId) {
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null) {
            return error("会话不存在！");
        }
        AiAgent agent = aiAgentMapper.selectById(session.getAgentId());
        if (agent == null) {
            return error("智能体不存在！");
        }
        return deptAccessGuard.check(agent.getDeptId(), "没有权限：仅智能体所属部门可访问");
    }

    /**
     * 发送消息
     */
    @Operation(summary = "发送消息")
    @PostMapping("/send")
    public AjaxResult sendMessage(@Valid @RequestBody ChatRequest request) {
        AjaxResult err = requireAgentDeptByUniqueKey(request.getUniqueKey());
        if (err != null) {
            return err;
        }
        String chatUserKey = currentChatUserKey();
        if (!chatConcurrencyLimiter.tryAcquire(chatUserKey)) {
            return error(chatConcurrencyLimiter.busyMessage());
        }
        try {
            ChatResponseRsult response = aiChatService.chat(request);
            return success(response);
        } finally {
            chatConcurrencyLimiter.release(chatUserKey);
        }
    }

    /**
     * 创建会话
     */
    @Operation(summary = "创建会话")
    @PostMapping("/session")
    public AjaxResult createSession(@RequestParam String uniqueKey,
                                    @RequestParam String title,
                                    @RequestParam(required = false, defaultValue = "default") String userKey) {
        AjaxResult err = requireAgentDeptByUniqueKey(uniqueKey);
        if (err != null) {
            return err;
        }
        // 根据uniqueKey查找agentId
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>()
                        .eq(AiAgent::getUniqueKey, uniqueKey)
                        .eq(AiAgent::getStatus, "open")
        );

        if (agents.isEmpty()) {
            return error("智能体不存在或未发布！");
        }

        AiChatSession session = aiChatService.createSession(agents.get(0).getId(), title, userKey);
        return success(session);
    }

    /**
     * 获取会话列表
     */
    @Operation(summary = "获取会话列表")
    @GetMapping("/sessions")
    public AjaxResult getSessions(@RequestParam String uniqueKey,
                                   @RequestParam(required = false, defaultValue = "default") String userKey) {
        AjaxResult err = requireAgentDeptByUniqueKey(uniqueKey);
        if (err != null) {
            return err;
        }
        // 根据uniqueKey查找agentId
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>()
                        .eq(AiAgent::getUniqueKey, uniqueKey)
                        .eq(AiAgent::getStatus, "open")
        );

        if (agents.isEmpty()) {
            return error("智能体不存在或未发布！");
        }

        List<AiChatSession> sessions = aiChatService.getSessions(agents.get(0).getId(), userKey);
        return success(sessions);
    }

    /**
     * 获取会话消息列表
     */
    @Operation(summary = "获取会话消息列表")
    @GetMapping("/messages/{sessionId}")
    public AjaxResult getMessages(@PathVariable Long sessionId) {
        AjaxResult err = requireAgentDeptBySessionId(sessionId);
        if (err != null) {
            return err;
        }
        List<AiChatMessage> messages = aiChatService.getMessages(sessionId);
        return success(messages);
    }

    /**
     * 删除会话
     */
    @Operation(summary = "删除会话")
    @DeleteMapping("/session/{sessionId}")
    public AjaxResult deleteSession(@PathVariable Long sessionId) {
        AjaxResult err = requireAgentDeptBySessionId(sessionId);
        if (err != null) {
            return err;
        }
        aiChatService.deleteSession(sessionId);
        return success();
    }

    /** 当前 API 调用者标识（并发限制用）。 */
    private String currentChatUserKey() {
        try {
            String username = getUsername();
            return StrUtil.isNotBlank(username) ? username : "anonymous";
        } catch (Exception e) {
            return "anonymous";
        }
    }

}
