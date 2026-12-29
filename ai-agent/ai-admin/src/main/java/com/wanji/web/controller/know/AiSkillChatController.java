package com.wanji.web.controller.know;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.domain.AiSkillChatMessage;
import com.wanji.know.domain.AiSkillChatSession;
import com.wanji.know.dto.request.SkillChatAppendMessageRequest;
import com.wanji.know.dto.request.SkillChatSendRequest;
import com.wanji.know.service.IAiSkillChatService;
import com.wanji.know.service.ISkillChatSendService;
import com.wanji.common.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 技能「立即使用」会话与聊天记录（know:skill:use 或 know:skill:add，便于创建向导内对话）。
 * 会话按当前登录用户名隔离。
 */
@Tag(name = "技能使用会话")
@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("/know/skill/chat")
public class AiSkillChatController extends BaseController {

    private final IAiSkillChatService aiSkillChatService;
    private final ISkillChatSendService skillChatSendService;

    private String currentUser() {
        return SecurityUtils.getUsername();
    }

    @Operation(summary = "会话列表")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @GetMapping("/sessions")
    public AjaxResult listSessions(@RequestParam @NotNull Long skillId) {
        List<AiSkillChatSession> list = aiSkillChatService.listSessions(skillId, currentUser());
        return success(list);
    }

    @Operation(summary = "创建会话")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @PostMapping("/session")
    public AjaxResult createSession(@RequestParam @NotNull Long skillId,
            @RequestParam String title) {
        AiSkillChatSession s = aiSkillChatService.createSession(skillId, title, currentUser());
        return success(s);
    }

    @Operation(summary = "更新会话标题")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @PutMapping("/session/{sessionId}")
    public AjaxResult updateTitle(@PathVariable Long sessionId, @RequestBody java.util.Map<String, String> body) {
        String title = body == null ? null : body.get("title");
        aiSkillChatService.updateSessionTitle(sessionId, title, currentUser());
        return success();
    }

    @Operation(summary = "删除会话")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @DeleteMapping("/session/{sessionId}")
    public AjaxResult deleteSession(@PathVariable Long sessionId) {
        aiSkillChatService.deleteSession(sessionId, currentUser());
        return success();
    }

    @Operation(summary = "会话消息列表")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @GetMapping("/messages/{sessionId}")
    public AjaxResult messages(@PathVariable Long sessionId) {
        List<AiSkillChatMessage> list = aiSkillChatService.listMessages(sessionId, currentUser());
        return success(list);
    }

    @Operation(summary = "追加一条消息（用于前端发送/模拟流结束时持久化）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @PostMapping("/message")
    public AjaxResult appendMessage(@RequestBody SkillChatAppendMessageRequest req) {
        if (req == null || req.getSessionId() == null) {
            return error("sessionId不能为空");
        }
        AiSkillChatMessage m = aiSkillChatService.appendMessage(
                req.getSessionId(),
                req.getRole(),
                req.getContent(),
                currentUser());
        return success(m);
    }

    @Operation(summary = "删除一条消息")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @DeleteMapping("/message/{messageId}")
    public AjaxResult deleteMessage(@PathVariable Long messageId) {
        aiSkillChatService.deleteMessage(messageId, currentUser());
        return success();
    }

    @Operation(summary = "技能对话发送（非流式，整包返回并落库助手消息）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @PostMapping("/send")
    public AjaxResult send(@RequestBody SkillChatSendRequest body) {
        if (body == null || body.getSkillId() == null || body.getSessionId() == null) {
            return error("skillId 与 sessionId 不能为空");
        }
        if (body.getUserMessageId() == null) {
            return error("userMessageId 不能为空");
        }
        return success(skillChatSendService.send(body, currentUser()));
    }
}
