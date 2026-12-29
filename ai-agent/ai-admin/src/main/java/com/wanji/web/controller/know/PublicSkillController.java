package com.wanji.web.controller.know;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.annotation.Anonymous;
import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiSkill;
import com.wanji.know.domain.AiSkillChatMessage;
import com.wanji.know.domain.AiSkillChatSession;
import com.wanji.know.dto.request.SkillChatAppendMessageRequest;
import com.wanji.know.dto.request.SkillChatSendRequest;
import com.wanji.know.service.IAiSkillChatService;
import com.wanji.know.service.IAiSkillService;
import com.wanji.know.service.ISkillChatSendService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 技能对外发布：详情页公开；使用页与 API 需登录。
 */
@Tag(name = "技能对外发布")
@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("/public/skill")
public class PublicSkillController extends BaseController {

    private final IAiSkillService aiSkillService;
    private final IAiSkillChatService aiSkillChatService;
    private final ISkillChatSendService skillChatSendService;

    private String currentUser() {
        return SecurityUtils.getUsername();
    }

    private AjaxResult requireLoggedIn() {
        try {
            if (StrUtil.isBlank(SecurityUtils.getUsername())) {
                return error("请先登录");
            }
        } catch (Exception e) {
            return error("请先登录");
        }
        return null;
    }

    private AiSkill resolvePublished(String publishKey) {
        return aiSkillService.requirePublishedSkillByKey(publishKey);
    }

    private AjaxResult toAjaxOr404(ServiceException e) {
        if (e.getCode() != null && e.getCode() == HttpStatus.NOT_FOUND) {
            return AjaxResult.error(HttpStatus.NOT_FOUND, e.getMessage());
        }
        return error(e.getMessage());
    }

    @Anonymous
    @Operation(summary = "检查技能是否已对外发布")
    @GetMapping("/check")
    public AjaxResult check(@RequestParam String publishKey) {
        try {
            resolvePublished(publishKey);
            return success();
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Anonymous
    @Operation(summary = "发布详情（公开）")
    @GetMapping("/detail")
    public AjaxResult detail(@RequestParam String publishKey) {
        try {
            return success(aiSkillService.getPublicDetailByPublishKey(publishKey));
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "发布使用页技能信息")
    @GetMapping("/info")
    public AjaxResult info(@RequestParam String publishKey) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            AiSkill skill = resolvePublished(publishKey);
            return success(aiSkillService.getDetailForPublishedPage(skill.getId()));
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "会话列表（已发布技能）")
    @GetMapping("/chat/sessions")
    public AjaxResult listSessions(@RequestParam @NotNull String publishKey) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            AiSkill skill = resolvePublished(publishKey);
            List<AiSkillChatSession> list = aiSkillChatService.listSessionsForPublished(skill.getId(), currentUser());
            return success(list);
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "创建会话（已发布技能）")
    @PostMapping("/chat/session")
    public AjaxResult createSession(@RequestParam @NotNull String publishKey, @RequestParam String title) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            AiSkill skill = resolvePublished(publishKey);
            AiSkillChatSession s = aiSkillChatService.createSessionForPublished(skill.getId(), title, currentUser());
            return success(s);
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "更新会话标题")
    @PutMapping("/chat/session/{sessionId}")
    public AjaxResult updateTitle(@PathVariable Long sessionId, @RequestBody Map<String, String> body) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        String title = body == null ? null : body.get("title");
        try {
            aiSkillChatService.updateSessionTitleForPublished(sessionId, title, currentUser());
            return success();
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "删除会话")
    @DeleteMapping("/chat/session/{sessionId}")
    public AjaxResult deleteSession(@PathVariable Long sessionId) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            aiSkillChatService.deleteSessionForPublished(sessionId, currentUser());
            return success();
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "会话消息列表")
    @GetMapping("/chat/messages/{sessionId}")
    public AjaxResult messages(@PathVariable Long sessionId) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            List<AiSkillChatMessage> list = aiSkillChatService.listMessagesForPublished(sessionId, currentUser());
            return success(list);
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "追加消息")
    @PostMapping("/chat/message")
    public AjaxResult appendMessage(@RequestBody SkillChatAppendMessageRequest req) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        if (req == null || req.getSessionId() == null) {
            return error("sessionId不能为空");
        }
        try {
            AiSkillChatMessage m = aiSkillChatService.appendMessageForPublished(
                    req.getSessionId(), req.getRole(), req.getContent(), currentUser());
            return success(m);
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "删除消息")
    @DeleteMapping("/chat/message/{messageId}")
    public AjaxResult deleteMessage(@PathVariable Long messageId) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            aiSkillChatService.deleteMessageForPublished(messageId, currentUser());
            return success();
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    @Operation(summary = "技能对话发送（非流式）")
    @PostMapping("/chat/send")
    public AjaxResult send(@RequestParam @NotNull String publishKey, @RequestBody SkillChatSendRequest body) {
        AjaxResult loginErr = requireLoggedIn();
        if (loginErr != null) {
            return loginErr;
        }
        if (body == null) {
            return error("请求体不能为空");
        }
        try {
            AiSkill skill = resolvePublished(publishKey);
            body.setSkillId(skill.getId());
            return success(skillChatSendService.sendForPublished(body, currentUser()));
        } catch (ServiceException e) {
            return toAjaxOr404(e);
        }
    }

    /**
     * 已发布技能列表（无鉴权）：供 agentChat 公开页技能选择。
     */
    @Anonymous
    @Operation(summary = "已发布技能列表")
    @GetMapping("/list")
    public AjaxResult listPublished() {
        return success(aiSkillService.listPublishedSkills());
    }
}
