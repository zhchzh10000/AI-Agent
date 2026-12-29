package com.wanji.web.controller.know;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.common.annotation.Anonymous;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.TreeUtils;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.request.ChatKbSupplementSubmitRequest;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.request.AgentSkillRagBridgeRequest;
import com.wanji.know.dto.request.FlowChatRequest;
import com.wanji.know.dto.request.TaskChatRequest;
import com.wanji.know.dto.general.GeneralChatPrincipal;
import com.wanji.know.dto.response.ChatResponseRsult;
import com.wanji.know.dto.response.AgentPublicDetailResponse;
import com.wanji.know.dto.response.ChatKnowledgeBaseResponse;
import com.wanji.know.dto.response.TreeKnowledgeResponse;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.service.support.AccessibleKnowledgeResolver;
import com.wanji.know.service.crm.CrmIdentityResolver;
import com.wanji.know.service.crm.PublicChatCrmSupport;
import com.wanji.know.service.IChatSpeechTranscribeService;
import com.wanji.know.service.IChatKbSupplementService;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.service.support.GeneralAgentRequestGuard;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IAiChatAttachmentService;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.service.IFlowModelService;
import com.wanji.know.service.ISessionKnowledgeSelectionService;
import com.wanji.know.service.ISkillStreamService;
import com.wanji.know.service.ITaskChatService;
import com.wanji.know.service.StreamContextHolder;
import com.wanji.know.service.support.ChatConcurrencyLimiter;
import com.wanji.know.service.support.DeptAccessGuard;
import com.wanji.system.service.ISysDeptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 公开聊天 Controller（发布链接使用，无需登录）
 *
 * @author wanji
 */
@Tag(name = "公开聊天")
@Anonymous
@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("/public/chat")
public class PublicChatController extends BaseController {

    private static final String AGENT_STATUS_OPEN = "open";
    private static final String MSG_AGENT_NOT_PUBLISHED = "无法访问";
    /** 已登录用户不属于智能体归属部门（及子部门）时拒绝访问发布页 */
    private static final String MSG_AGENT_DEPT_DENIED = "您不属于该智能体所属部门，无法访问发布页";

    private final IAiChatService aiChatService;
    private final ChatModelCapabilityResolver capabilityResolver;
    private final IFlowModelService flowModelService;
    private final ISkillStreamService skillStreamService;
    private final ITaskChatService taskChatService;
    private final IAiChatAttachmentService aiChatAttachmentService;
    private final AiAgentMapper aiAgentMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final ISessionKnowledgeSelectionService sessionKnowledgeSelectionService;
    private final IChatKbSupplementService chatKbSupplementService;
    private final IChatSpeechTranscribeService chatSpeechTranscribeService;
    private final com.wanji.know.service.speech.SpeechStreamSessionManager speechStreamSessionManager;
    private final com.wanji.know.service.IAgentSuggestionFeedbackService agentSuggestionFeedbackService;
    private final PublicChatCrmSupport publicChatCrmSupport;
    private final CrmIdentityResolver crmIdentityResolver;
    private final DeptAccessGuard deptAccessGuard;
    private final ChatConcurrencyLimiter chatConcurrencyLimiter;
    private final ISysDeptService deptService;
    private final GeneralAgentRequestGuard generalAgentRequestGuard;
    private final IGeneralAgentConfigService generalAgentConfigService;
    private final AccessibleKnowledgeResolver accessibleKnowledgeResolver;

    /**
     * 校验智能体已发布，未发布则返回错误 AjaxResult
     */
    private AjaxResult requireAgentPublishedByUniqueKey(String uniqueKey) {
        return requireAgentPublishedByUniqueKey(uniqueKey, true);
    }

    private AjaxResult requireAgentPublishedByUniqueKey(String uniqueKey, boolean checkDeptAccess) {
        if (StrUtil.isBlank(uniqueKey)) return error("uniqueKey不能为空");
        AiAgent agent = aiAgentMapper.selectOne(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey).last("LIMIT 1"));
        return checkAgentPublished(agent, checkDeptAccess);
    }

    private AjaxResult requireAgentPublishedByAgentId(Long agentId) {
        if (agentId == null) return error("agentId不能为空");
        AiAgent agent = aiAgentMapper.selectById(agentId);
        return checkAgentPublished(agent, true);
    }

    /** 按 uniqueKey 加载智能体；用于 Controller 层按 agent_type 分支 */
    private AiAgent findAgentByUniqueKey(String uniqueKey) {
        if (StrUtil.isBlank(uniqueKey)) {
            return null;
        }
        return aiAgentMapper.selectOne(new LambdaQueryWrapper<AiAgent>()
                .eq(AiAgent::getUniqueKey, uniqueKey)
                .last("LIMIT 1"));
    }

    /** 是否通用智能体；用于拒绝任务/技能/工作模式入口 */
    private boolean isGeneralAgent(String uniqueKey) {
        AiAgent agent = findAgentByUniqueKey(uniqueKey);
        return agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType());
    }

    private AjaxResult checkAgentPublished(AiAgent agent) {
        return checkAgentPublished(agent, true);
    }

    private AjaxResult checkAgentPublished(AiAgent agent, boolean checkDeptAccess) {
        if (agent == null) return error("智能体不存在！");
        if (!AGENT_STATUS_OPEN.equals(agent.getStatus())) {
            return error(MSG_AGENT_NOT_PUBLISHED);
        }
        if (!checkDeptAccess) {
            return null;
        }
        return requireLoggedInUserInAgentDept(agent);
    }

    /**
     * 发布页部门访问控制：已登录且非管理员时，用户部门须落在智能体归属部门及其子部门内。
     * 未登录不拦截（页面可打开后引导登录）；CRM / 发布详情等无 Token 或文档页可传 checkDeptAccess=false。
     */
    private AjaxResult requireLoggedInUserInAgentDept(AiAgent agent) {
        if (agent == null || agent.getDeptId() == null) {
            return null;
        }
        return deptAccessGuard.check(agent.getDeptId(), MSG_AGENT_DEPT_DENIED);
    }

    /**
     * 校验会话所属智能体已发布
     */
    private AjaxResult requireAgentPublishedBySessionId(Long sessionId) {
        if (sessionId == null) return error("sessionId不能为空");
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null) return error("会话不存在！");
        AiAgent agent = aiAgentMapper.selectById(session.getAgentId());
        if (agent == null) return error("智能体不存在！");
        // 通用智能体：强制登录、公开可用，并校验会话归属当前 Token 用户
        if (com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            try {
                generalAgentRequestGuard.requirePublicAvailable();
                com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
                generalAgentRequestGuard.requireOwnedSession(sessionId, principal);
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
            return null;
        }
        if (!AGENT_STATUS_OPEN.equals(agent.getStatus())) {
            return error(MSG_AGENT_NOT_PUBLISHED);
        }
        return null;
    }

    /** 公开页附件/知识库选择：GENERAL 工作会话本人放行，其他保持发布校验。 */
    private AjaxResult requireWorkOrPublishedSession(Long sessionId) {
        AiChatSession session = sessionId == null ? null : aiChatSessionMapper.selectById(sessionId);
        AiAgent agent = session == null ? null : aiAgentMapper.selectById(session.getAgentId());
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())
                && com.wanji.know.constant.ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            generalAgentRequestGuard.requireWebAvailable();
            com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
            generalAgentRequestGuard.requireOwnedGeneralWorkSession(sessionId, principal);
            return null;
        }
        return requireAgentPublishedBySessionId(sessionId);
    }

    /** 手动补充录入不关联会话消息，使用 messageId=0 */
    private static boolean isManualKbSupplementMessageId(Long messageId) {
        return messageId != null && messageId == 0L;
    }

    /**
     * 校验消息所属智能体已发布
     */
    private AjaxResult requireAgentPublishedByMessageId(Long messageId) {
        if (messageId == null) return error("messageId不能为空");
        if (isManualKbSupplementMessageId(messageId)) {
            return error("手动录入请传 sessionId 校验");
        }
        AiChatMessage msg = aiChatMessageMapper.selectById(messageId);
        if (msg == null) return error("消息不存在！");
        return requireAgentPublishedBySessionId(msg.getSessionId());
    }

    /**
     * 检查智能体是否可用（页面进入时优先调用）。
     * 统一返回 code=200 + {available, reason}，避免把“未发布/无权限”表达成“无法访问”错误。
     */
    @Operation(summary = "检查智能体可用状态")
    @GetMapping("/agent-check")
    public AjaxResult checkAgentAccess(@RequestParam String uniqueKey) {
        AiAgent agent = findAgentByUniqueKey(uniqueKey);
        Map<String, Object> unavailable = agentUnavailable(agent);
        if (unavailable != null) {
            return success(unavailable);
        }
        return success(Map.of("available", true));
    }

    /**
     * 获取已发布智能体基本信息（含 stage，供发布页强反馈机制使用）。
     * 不可用时返回 code=200 + {available:false, reason}，不返回名称/描述等敏感信息。
     */
    @Operation(summary = "获取智能体基本信息")
    @GetMapping("/agent-info")
    public AjaxResult getAgentInfo(@RequestParam String uniqueKey) {
        AiAgent agent = findAgentByUniqueKey(uniqueKey);
        Map<String, Object> unavailable = agentUnavailable(agent);
        if (unavailable != null) {
            return success(unavailable);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("available", true);
        data.put("id", agent.getId());
        data.put("uniqueKey", agent.getUniqueKey());
        data.put("name", agent.getName() != null ? agent.getName() : "");
        data.put("description", agent.getDescription() != null ? agent.getDescription() : "");
        data.put("logo", agent.getLogo() != null ? agent.getLogo() : "");
        data.put("stage", agent.getStage() != null ? agent.getStage() : "official");
        data.put("kbVisible", Boolean.TRUE.equals(agent.getKbVisible()));
        data.put("kbDefaultEnabled", Boolean.TRUE.equals(agent.getKbDefaultEnabled()));
        data.put("sentenceCiteEnabled", Boolean.TRUE.equals(agent.getSentenceCiteEnabled()));
        data.put("publishButtonText", agent.getPublishButtonText() != null ? agent.getPublishButtonText() : "");
        data.put("publishButtonUrl", agent.getPublishButtonUrl() != null ? agent.getPublishButtonUrl() : "");
        data.put("publishButtonVisible", Boolean.TRUE.equals(agent.getPublishButtonVisible()));
        data.put("agentType", agent.getAgentType() != null ? agent.getAgentType() : "NORMAL");
        data.put("scopeMode", agent.getScopeMode() != null ? agent.getScopeMode() : "FIXED");

        if (com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            com.wanji.know.domain.AiGeneralAgentConfig config = generalAgentConfigService.getConfig();
            data.put("webSearchVisible", Boolean.TRUE.equals(config.getWebSearchEnabled()));
            data.put("webSearchDefault", Boolean.TRUE.equals(config.getWebSearchDefault()));
            data.put("maxKbIds", config.getMaxKbIds());
            // 工作模式入口：配置启用且工作模式开关打开
            data.put("workModeEnabled", generalAgentConfigService.isWorkModeEnabled());
            // 定时入口：调度通用开关 + 通用启用 + 工作模式 + 用户权限；匿名访问按无权限处理
            boolean scheduleEnabled = false;
            try {
                scheduleEnabled = generalAgentConfigService.isScheduleEnabled()
                        && SecurityUtils.hasPermi("know:general:work");
            } catch (Exception ignored) {
                // 未登录
            }
            data.put("scheduleEnabled", scheduleEnabled);
        }
        return success(data);
    }

    /**
     * 智能体可用性：null 表示可用；否则返回 {available:false, reason}。
     * reason: NOT_FOUND / NOT_PUBLISHED / NO_PERMISSION / UNAVAILABLE。
     */
    private Map<String, Object> agentUnavailable(AiAgent agent) {
        if (agent == null) {
            return unavailable("NOT_FOUND");
        }
        if (com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            // 通用智能体 Web 试点期允许 status=close，但必须 enabled=1
            try {
                generalAgentRequestGuard.requireWebAvailable();
            } catch (Exception e) {
                return unavailable("UNAVAILABLE");
            }
            return null;
        }
        if (!AGENT_STATUS_OPEN.equals(agent.getStatus())) {
            return unavailable("NOT_PUBLISHED");
        }
        if (requireLoggedInUserInAgentDept(agent) != null) {
            return unavailable("NO_PERMISSION");
        }
        return null;
    }

    private static Map<String, Object> unavailable(String reason) {
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("available", false);
        data.put("reason", reason);
        return data;
    }

    /**
     * 当前登录用户部门ID；未登录/登录态异常时返回 null（公开页面场景返回空数据，不走权限拦截）。
     */
    private Long currentDeptId() {
        try {
            return SecurityUtils.getDeptId();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 获取本部门知识库树（含子部门，含 id/parentId/level）
     */
    @Operation(summary = "获取本部门知识库树")
    @GetMapping("/my-knowledge-tree")
    public AjaxResult myKnowledgeTree() {
        Long deptId = currentDeptId();
        if (deptId == null) {
            return success(List.of());
        }
        List<Long> deptIds = deptService.getDeptAndChildrenIds(deptId);
        if (deptIds == null || deptIds.isEmpty()) {
            return success(List.of());
        }
        List<AiKnowledge> list = aiKnowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>()
                        .in(AiKnowledge::getDeptId, deptIds)
                        .eq(AiKnowledge::getDeleted, 0)
                        .orderByAsc(AiKnowledge::getParentId)
                        .orderByDesc(AiKnowledge::getUpdateTime));
        List<TreeKnowledgeResponse> nodes = list.stream().map(TreeKnowledgeResponse::new).toList();
        List<TreeKnowledgeResponse> tree = TreeUtils.makeTree(nodes,
                TreeKnowledgeResponse::getParentId, TreeKnowledgeResponse::getId,
                x -> x.getParentId() == null, TreeKnowledgeResponse::setChildren);
        return success(tree);
    }

    /**
     * 获取本部门智能体列表（含子部门，返回 id/name/uniqueKey/status/stage/description）
     */
    @Operation(summary = "获取本部门智能体列表")
    @GetMapping("/my-agents")
    public AjaxResult myAgents() {
        Long deptId = currentDeptId();
        if (deptId == null) {
            return success(List.of());
        }
        List<Long> deptIds = deptService.getDeptAndChildrenIds(deptId);
        if (deptIds == null || deptIds.isEmpty()) {
            return success(List.of());
        }
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>()
                        .in(AiAgent::getDeptId, deptIds)
                        .orderByDesc(AiAgent::getUpdateTime));
        List<Map<String, Object>> result = agents.stream().map(a -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", a.getId());
            m.put("name", a.getName());
            m.put("uniqueKey", a.getUniqueKey());
            m.put("status", a.getStatus());
            m.put("stage", a.getStage());
            m.put("description", a.getDescription());
            return m;
        }).toList();
        return success(result);
    }

    /**
     * 智能体发布详情（页面+API 接入说明数据）
     */
    @Operation(summary = "智能体发布详情")
    @GetMapping("/publish-detail")
    public AjaxResult getPublishDetail(@RequestParam String uniqueKey) {
        AiAgent agent = findAgentByUniqueKey(uniqueKey);
        // 通用智能体：未发布返回真实 403；发布详情同时要求 enabled=1
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            if (!"open".equals(agent.getStatus())) {
                throw new GeneralAgentException("通用智能体未发布", 403);
            }
            generalAgentRequestGuard.requirePublicAvailable();
        }
        AjaxResult err = requireAgentPublishedByUniqueKey(uniqueKey, false);
        if (err != null) {
            return err;
        }
        if (agent == null) {
            return error("智能体不存在！");
        }
        AgentPublicDetailResponse detail = new AgentPublicDetailResponse();
        detail.setAgentId(agent.getId());
        detail.setUniqueKey(agent.getUniqueKey());
        detail.setName(agent.getName());
        detail.setDescription(agent.getDescription());
        detail.setPublishedAt(agent.getUpdateTime());
        String encodedKey = java.net.URLEncoder.encode(agent.getUniqueKey(), java.nio.charset.StandardCharsets.UTF_8);
        detail.setPagePath("/public/chat?uniqueKey=" + encodedKey + "&id=" + agent.getId());
        detail.setDetailPath("/publish/agent/" + agent.getUniqueKey() + "/detail");
        detail.setApiBasePath("/public/chat");
        detail.setLoginPath("/ai/getToken");
        detail.setKbSupplementPath("/public/chat/kb-supplement");
        detail.setDocumentsPath("/know/documents");
        detail.setChatSendPath("/public/chat/send");
        detail.setChatStreamPath("/public/chat/stream");
        detail.setFeedbackPath("/public/chat/feedback");
        detail.setFeedbackCancelPath("/public/chat/feedback/cancel");
        detail.setCrmVisitPath("/public/chat/crm/visit");
        detail.setMessagesPath("/public/chat/messages/{sessionId}");
        // 通用智能体本期不展示知识库写入口，避免发布页引导用户调用被拒绝的接口
        if (com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            detail.setKbSupplementPath(null);
            detail.setDocumentsPath(null);
            detail.setCrmVisitPath(null);
        }
        return success(detail);
    }

    /**
     * 非流式问答（CRM / 外部系统接入）
     */
    @Operation(summary = "非流式发送消息")
    @PostMapping("/send")
    public AjaxResult sendMessage(@Valid @RequestBody ChatRequest request) {
        AiAgent agent = findAgentByUniqueKey(request.getUniqueKey());
        // 通用智能体试点期 status=close：API 不可用，返回真实 403，而不是平台默认的 200 + code 500
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())
                && !"open".equals(agent.getStatus())) {
            throw new GeneralAgentException("通用智能体未发布", 403);
        }
        AjaxResult err = requireAgentPublishedByUniqueKey(request.getUniqueKey());
        if (err != null) {
            return err;
        }
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            // 通用智能体：强制登录，身份只取 Token，禁止 CRM 身份覆盖
            try {
                generalAgentRequestGuard.requirePublicAvailable();
                com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
                if (request.getSessionId() != null) {
                    generalAgentRequestGuard.requireOwnedSession(request.getSessionId(), principal);
                }
                if (!Boolean.TRUE.equals(generalAgentConfigService.getConfig().getWebSearchEnabled())) {
                    request.setEnableWebSearch(false);
                }
                request.setExternalUserKey(principal.getUsername());
                request.setUsername(null);
                request.setTicketNo(null);
                request.setChatSource(com.wanji.know.constant.ChatSource.API.getCode());
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
        } else {
            publicChatCrmSupport.applyIdentity(request);
        }
        String chatUserKey = resolveChatUserKey(request);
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
     * CRM 工单单次访问：按 uniqueKey + ticketNo 反查会话与消息
     */
    @Operation(summary = "CRM工单反查会话")
    @GetMapping("/crm/visit")
    public AjaxResult crmVisit(@RequestParam String uniqueKey,
            @RequestParam String ticketNo,
            @RequestParam(required = false) String username) {
        if (isGeneralAgent(uniqueKey)) {
            throw new GeneralAgentException("通用智能体不支持CRM工单接入", 403);
        }
        AjaxResult err = requireAgentPublishedByUniqueKey(uniqueKey, false);
        if (err != null) {
            return err;
        }
        AiAgent agent = aiAgentMapper.selectOne(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey).last("LIMIT 1"));
        if (agent == null) {
            return error("智能体不存在！");
        }
        String userKey = crmIdentityResolver.resolveUserKey(username, ticketNo);
        AiChatSession session = aiChatService.getLatestSessionByAgentAndUserKey(agent.getId(), userKey);
        Map<String, Object> data = new HashMap<>();
        data.put("userKey", userKey);
        data.put("source", "ticket");
        if (session == null) {
            data.put("sessionId", null);
            data.put("messages", List.of());
            return success(data);
        }
        data.put("sessionId", session.getId());
        data.put("source", session.getSource() != null ? session.getSource() : "ticket");
        data.put("messages", aiChatService.getMessages(session.getId()));
        return success(data);
    }

    /**
     * 显式中断流式响应（已废弃：前端改为 AbortController 断开 SSE，由 onCompletion + doOnCancel 入库）。
     */
    @Deprecated
    @Operation(summary = "中断流式回答（已废弃，请客户端断开 SSE）")
    @PostMapping("/abort")
    public AjaxResult abortStream(@RequestParam Long sessionId) {
        AjaxResult err = requireAgentPublishedBySessionId(sessionId);
        if (err != null) return err;
        StreamContextHolder.StreamContext ctx = StreamContextHolder.CONTEXTS.remove(sessionId);
        if (ctx == null) {
            return success();
        }
        Disposable sub = ctx.subscriptionRef.getAndSet(null);
        if (sub != null) {
            sub.dispose();
            log.info("公开页收到显式中断请求，已取消流式响应 sessionId={}", sessionId);
        }
        Long msgId = ctx.messageIdRef.get();
        String contentToSave = ctx.contentAccum.toString();
        if (msgId != null && !contentToSave.isEmpty()) {
            try {
                aiChatMessageMapper.updateContentById(msgId, contentToSave);
                log.info("已保存中断时的消息内容 messageId={} length={}", msgId, contentToSave.length());
            } catch (Exception ex) {
                log.warn("保存中断消息内容失败 messageId={}", msgId, ex);
            }
        }
        return success();
    }

    /**
     * 流式发送消息（SSE）- 统一任务管线
     */
    @Operation(summary = "流式发送消息")
    @PostMapping(value = "/stream",
            produces = {MediaType.TEXT_EVENT_STREAM_VALUE, MediaType.APPLICATION_JSON_VALUE})
    public Object streamMessage(@Valid @RequestBody TaskChatRequest request, HttpServletResponse response) {
        // 通用智能体：对话模式走单轮通用管线（含启停用、身份、归属、动态知识库范围校验）
        if (isGeneralAgent(request.getUniqueKey())) {
            return streamGeneralChat(request, response);
        }
        AjaxResult err = requireAgentPublishedByUniqueKey(request.getUniqueKey());
        if (err != null) return jsonError(HttpStatus.FORBIDDEN.value(), err);
        disableSseResponseBuffering(response);
        publicChatCrmSupport.applyIdentity(request);
        // 公开页身份归一：会话 userKey 与本次请求保持一致，任务服务据此校验会话归属
        request.setExternalUserKey(resolveChatUserKey(request));

        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        String username = SecurityUtils.getUsername();
        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(resolveChatUserKey(request),
                taskChatService.streamTaskChat(request, username)
                        .onErrorResume(e -> {
                            log.error("公开页任务模式流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        })
                        .doOnComplete(() -> log.info("公开页任务模式流式响应完成")));

        AtomicReference<Disposable> subRef = new AtomicReference<>();
        Disposable subscription = flux
                .subscribeOn(Schedulers.boundedElastic())
                .limitRate(1)
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("公开页客户端已断开任务模式流");
                                Disposable sub = subRef.get();
                                if (sub != null && !sub.isDisposed()) {
                                    sub.dispose();
                                }
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        subRef.set(subscription);
        return emitter;
    }

    /**
     * 通用智能体公开流式对话入口（发布页 / 三方 API）。
     *
     * <p>所有守卫与范围校验都在创建 SseEmitter 之前完成，失败返回真实 HTTP 状态 + JSON body；
     * 身份只取 Token，禁止请求体伪造，逐轮审计来源固定为 {@code api}。</p>
     */
    private Object streamGeneralChat(TaskChatRequest request, HttpServletResponse response) {
        GeneralChatPrincipal principal;
        try {
            // 三方 API 要求 enabled=1 且 status=open
            generalAgentRequestGuard.requirePublicAvailable();
            // 强制 Bearer Token（或 API Key）登录，身份只取认证上下文
            principal = generalAgentRequestGuard.requirePrincipal();
            if (request.getSessionId() != null) {
                generalAgentRequestGuard.requireOwnedSession(request.getSessionId(), principal);
            }
            if (!Boolean.TRUE.equals(generalAgentConfigService.getConfig().getWebSearchEnabled())) {
                request.setEnableWebSearch(false);
            }
            // 身份覆盖：请求体中的 externalUserKey/username/ticketNo 不得冒用他人
            request.setExternalUserKey(principal.getUsername());
            request.setUsername(null);
            request.setTicketNo(null);
            request.setChatSource(com.wanji.know.constant.ChatSource.API.getCode());
            // 知识库三态预校验：null=全部可访问；[]=本轮不检索；显式数组=校验后归一
            if (request.isKnowledgeRetrievalEnabled()) {
                boolean defaultAll = request.getSelectedKnowledgeIds() == null;
                List<Long> selected = accessibleKnowledgeResolver.validateAndNormalize(
                        principal.getUserId(), request.getSelectedKnowledgeIds());
                if (selected == null || selected.isEmpty()) {
                    return jsonError(defaultAll ? HttpStatus.FORBIDDEN.value() : HttpStatus.BAD_REQUEST.value(),
                            defaultAll ? "暂无可检索的知识库，请联系管理员"
                                    : "请至少选择一个知识库，或关闭知识库检索");
                }
                request.setSelectedKnowledgeIds(selected);
            }
        } catch (GeneralAgentException e) {
            return jsonError(e.getHttpStatus(), e.getMessage());
        } catch (ServiceException e) {
            return jsonError(e.getCode() == null ? HttpStatus.FORBIDDEN.value() : e.getCode(), e.getMessage());
        }

        disableSseResponseBuffering(response);
        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);
        AtomicReference<Disposable> subRef = new AtomicReference<>();

        // 通用智能体禁用流缓存，直接走单轮流式管线；并发限制按 Token 用户名计数
        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(principal.getUsername(),
                aiChatService.streamChatWithMetadata(request, true, null)
                        .onErrorResume(e -> {
                            log.error("公开页通用智能体流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        })
                        .doOnComplete(() -> log.info("公开页通用智能体流式响应完成")));

        Disposable subscription = flux
                .subscribeOn(Schedulers.boundedElastic())
                .limitRate(1)
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("公开页客户端已断开通用智能体流");
                                disposeQuietly(subRef);
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        subRef.set(subscription);
        emitter.onCompletion(() -> disposeQuietly(subRef));
        emitter.onTimeout(() -> disposeQuietly(subRef));
        return emitter;
    }

    /** SSE 端点的前置校验失败：显式 JSON Content-Type，避免 produces=text/event-stream 导致无法序列化。 */
    private static ResponseEntity<AjaxResult> jsonError(int status, String message) {
        return jsonError(status, AjaxResult.error(status, message));
    }

    private static ResponseEntity<AjaxResult> jsonError(int status, AjaxResult body) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    private static void disposeQuietly(AtomicReference<Disposable> subRef) {
        Disposable sub = subRef.get();
        if (sub != null && !sub.isDisposed()) {
            sub.dispose();
        }
    }

    /**
     * 流程模型（API工作流）流式端点 —— 公开端，纯标准 OpenAI、独立分支、不检索知识库、纯文本。
     */
    @Operation(summary = "流程模型流式回答（公开端 API工作流）")
    @PostMapping(value = "/flow-stream",
            produces = {MediaType.TEXT_EVENT_STREAM_VALUE, MediaType.APPLICATION_JSON_VALUE})
    public Object flowStream(@Valid @RequestBody FlowChatRequest request) {
        if (isGeneralAgent(request.getUniqueKey())) {
            return jsonError(HttpStatus.FORBIDDEN.value(), "当前入口不支持任务/技能模式");
        }
        AjaxResult err = requireAgentPublishedByUniqueKey(request.getUniqueKey());
        if (err != null) return jsonError(HttpStatus.FORBIDDEN.value(), err);

        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        String username = SecurityUtils.getUsername();
        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(resolveChatUserKey(request.getExternalUserKey()),
                flowModelService.streamFlowChat(request, username)
                        .onErrorResume(e -> {
                            log.error("公开页流程模型流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        })
                        .doOnComplete(() -> log.info("公开页流程模型流式响应完成")));

        flux.subscribeOn(Schedulers.boundedElastic())
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开公开页流程模型流");
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        return emitter;
    }

    /**
     * 智能体聊天页「技能 + 知识库 RAG」串联流式（公开端）。
     * 公开端用 publishKey 识别已发布技能；开启知识库且检索命中时把 RAG 片段拼进技能模型 user 文本。
     */
    @Operation(summary = "技能串联 RAG 流式回答（公开端 技能 + 知识库）")
    @PostMapping(value = "/skill-stream",
            produces = {MediaType.TEXT_EVENT_STREAM_VALUE, MediaType.APPLICATION_JSON_VALUE})
    public Object skillStream(@Valid @RequestBody AgentSkillRagBridgeRequest request) {
        if (isGeneralAgent(request.getUniqueKey())) {
            return jsonError(HttpStatus.FORBIDDEN.value(), "当前入口不支持任务/技能模式");
        }
        AjaxResult err = requireAgentPublishedByUniqueKey(request.getUniqueKey());
        if (err != null) return jsonError(HttpStatus.FORBIDDEN.value(), err);

        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        String username = SecurityUtils.getUsername();
        // 联网检索额度：在请求线程提前取 userId/deptId（Flux 异步线程无 SecurityContext）
        Long webSearchUserId = null;
        Long webSearchDeptId = null;
        try {
            if (SecurityUtils.getLoginUser() != null) {
                webSearchUserId = SecurityUtils.getUserId();
                webSearchDeptId = SecurityUtils.getDeptId();
            }
        } catch (Exception ignore) {
            // 公开端游客未登录：保持 null，后端对 userId==null 跳过额度校验并按 -1 记录
        }
        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(resolveChatUserKey(request.getExternalUserKey()),
                skillStreamService.streamAgentSkillRag(
                                request, username, webSearchUserId, webSearchDeptId)
                        .onErrorResume(e -> {
                            log.error("公开页技能串联流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        })
                        .doOnComplete(() -> log.info("公开页技能串联流式响应完成")));

        flux.subscribeOn(Schedulers.boundedElastic())
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开公开页技能串联流");
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        return emitter;
    }

    /** Tomcat 默认 8KB 响应缓冲会把小 SSE 攒满再刷出，浏览器里就是很规律的「卡一会、喷一会」。 */
    private static void disableSseResponseBuffering(HttpServletResponse response) {
        if (response == null) {
            return;
        }
        response.setHeader("Cache-Control", "no-cache, no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Connection", "keep-alive");
        try {
            response.setBufferSize(1);
        } catch (IllegalStateException ignored) {
            // 响应已提交时不可再改 buffer
        }
    }

    private void onSseClientDisconnect(Long sessionId, StreamContextHolder.StreamContext ctx, String scene) {
        Long msgId = ctx.messageIdRef.get();
        String contentToSave = ctx.contentAccum.toString();
        if (msgId != null && !contentToSave.isEmpty()) {
            try {
                aiChatMessageMapper.updateContentById(msgId, contentToSave);
                log.info("公开页客户端断开已保存部分流式内容 scene={} sessionId={} messageId={} length={}",
                        scene, sessionId, msgId, contentToSave.length());
            } catch (Exception ex) {
                log.warn("保存中断消息内容失败 scene={} messageId={}", scene, msgId, ex);
            }
        }
        StreamContextHolder.CONTEXTS.remove(sessionId);
        Disposable sub = ctx.subscriptionRef.getAndSet(null);
        if (sub != null) {
            sub.dispose();
        }
    }

    /** 解析 userKey：发布页已登录则用当前用户名，否则用请求参数 */
    private String resolveUserKey(String userKeyFromRequest) {
        try {
            String u = SecurityUtils.getUsername();
            if (StrUtil.isNotBlank(u)) return u;
        } catch (Exception ignored) { }
        return StrUtil.isNotBlank(userKeyFromRequest) ? userKeyFromRequest : "guest_default";
    }

    /**
     * 解析并发限制的用户标识：外部渠道用户 > 请求用户 > 工单号 > 登录用户 > 游客 IP。
     */
    private String resolveChatUserKey(ChatRequest request) {
        if (request != null) {
            if (StrUtil.isNotBlank(request.getExternalUserKey())) {
                return request.getExternalUserKey().trim();
            }
            if (StrUtil.isNotBlank(request.getUsername())) {
                return request.getUsername().trim();
            }
            if (StrUtil.isNotBlank(request.getTicketNo())) {
                return "ticket:" + request.getTicketNo().trim();
            }
        }
        return currentChatUserKey();
    }

    /** 公开页匿名用户标识优先，否则用登录用户。 */
    private String resolveChatUserKey(String externalUserKey) {
        return StrUtil.isNotBlank(externalUserKey) ? externalUserKey.trim() : currentChatUserKey();
    }

    /**
     * 附件上传人标识：优先与聊天请求一致的 externalUserKey/username/ticketNo，匿名回退当前登录态/IP。
     * 与服务端附件认领使用同一个会话 userKey，避免跨会话上传。
     */
    private String resolveAttachmentUploader(Map<String, Object> params) {
        String external = stringParam(params.get("externalUserKey"));
        if (StrUtil.isBlank(external)) {
            external = stringParam(params.get("username"));
        }
        if (StrUtil.isNotBlank(external)) {
            return external;
        }
        String ticketNo = stringParam(params.get("ticketNo"));
        if (StrUtil.isNotBlank(ticketNo)) {
            return "ticket:" + ticketNo;
        }
        return currentChatUserKey();
    }

    /**
     * 公开页普通智能体会话归属校验；GENERAL 已由通用守卫处理。
     */
    private AjaxResult requirePublicSessionOwnedIfNeeded(AiChatSession session, Map<String, Object> params) {
        if (session == null) {
            return error("会话不存在！");
        }
        AiAgent agent = aiAgentMapper.selectById(session.getAgentId());
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            return null;
        }
        String expected = resolveAttachmentUploader(params == null ? Map.of() : params);
        if (StrUtil.isNotBlank(session.getUserKey())
                && !"default".equals(session.getUserKey())
                && !expected.equals(session.getUserKey())) {
            return error("会话不存在或无权访问");
        }
        return null;
    }

    private static String stringParam(Object value) {
        return value == null ? null : value.toString().trim();
    }

    private static Long parseOptionalLong(Object value) {
        if (value == null || StrUtil.isBlank(value.toString())) {
            return null;
        }
        return Long.valueOf(value.toString().trim());
    }

    /** 当前登录用户标识；游客（未登录）回退到客户端 IP。 */
    private String currentChatUserKey() {
        try {
            String username = SecurityUtils.getUsername();
            if (StrUtil.isNotBlank(username)) {
                return username;
            }
        } catch (Exception ignore) {
            // 公开端游客无登录态
        }
        try {
            return "ip:" + com.wanji.common.utils.ip.IpUtils.getIpAddr();
        } catch (Exception ignore) {
            return "anonymous";
        }
    }

    /** 构造携带错误信息的 SSE 响应体。 */
    private SseEmitter sseErrorEmitter(String code, String message) {
        SseEmitter emitter = new SseEmitter(5000L);
        try {
            emitter.send(SseEmitter.event()
                    .name("error")
                    .data("{\"code\":\"" + code + "\",\"message\":\"" + escapeJsonForSse(message) + "\"}"));
            emitter.complete();
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
        return emitter;
    }

    private static String escapeJsonForSse(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    /**
     * 创建会话（公开页：userKey 必传，用于访客区分）
     */
    @Operation(summary = "创建会话")
    @PostMapping("/session")
    public AjaxResult createSession(@RequestParam(required = false) Long agentId,
            @RequestParam(required = false) String uniqueKey,
            @RequestParam String title,
            @RequestParam(required = false) String userKey) {
        if (agentId == null && StrUtil.isNotBlank(uniqueKey)) {
            AjaxResult err = requireAgentPublishedByUniqueKey(uniqueKey);
            if (err != null) return err;
            List<AiAgent> agents = aiAgentMapper.selectList(
                    new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey));
            if (agents.isEmpty()) return error("智能体不存在！");
            agentId = agents.get(0).getId();
        } else if (agentId != null) {
            AjaxResult err = requireAgentPublishedByAgentId(agentId);
            if (err != null) return err;
        }
        if (agentId == null) {
            return error("agentId或uniqueKey必须提供一个！");
        }
        // 通用智能体：会话 userKey 强制为 Token 用户名，禁止请求体伪造
        AiAgent generalAgent = aiAgentMapper.selectById(agentId);
        if (generalAgent != null && com.wanji.know.constant.AgentType.GENERAL.equals(generalAgent.getAgentType())) {
            try {
                generalAgentRequestGuard.requirePublicAvailable();
                userKey = generalAgentRequestGuard.requirePrincipal().getUsername();
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
        }
        String userKeyToUse = StrUtil.isNotBlank(userKey) ? userKey : "guest_default";
        AiChatSession session = aiChatService.createSession(agentId, title, userKeyToUse);
        return success(session);
    }

    /**
     * 获取会话列表（公开页：按 userKey 过滤）
     */
    @Operation(summary = "获取会话列表")
    @GetMapping("/sessions")
    public AjaxResult getSessions(@RequestParam(required = false) Long agentId,
            @RequestParam(required = false) String uniqueKey,
            @RequestParam(required = false) String userKey) {
        if (agentId == null && StrUtil.isNotBlank(uniqueKey)) {
            AjaxResult err = requireAgentPublishedByUniqueKey(uniqueKey);
            if (err != null) return err;
            List<AiAgent> agents = aiAgentMapper.selectList(
                    new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey));
            if (agents.isEmpty()) return error("智能体不存在！");
            agentId = agents.get(0).getId();
        } else if (agentId != null) {
            AjaxResult err = requireAgentPublishedByAgentId(agentId);
            if (err != null) return err;
        }
        if (agentId == null) {
            return error("agentId或uniqueKey必须提供一个！");
        }
        // 通用智能体：只返回 Token 用户自己的会话，不接受请求体 userKey
        AiAgent generalAgent = aiAgentMapper.selectById(agentId);
        if (generalAgent != null && com.wanji.know.constant.AgentType.GENERAL.equals(generalAgent.getAgentType())) {
            try {
                generalAgentRequestGuard.requirePublicAvailable();
                userKey = generalAgentRequestGuard.requirePrincipal().getUsername();
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
        }
        String userKeyToUse = StrUtil.isNotBlank(userKey) ? userKey : "guest_default";
        List<AiChatSession> sessions = aiChatService.getSessions(agentId, userKeyToUse);
        return success(sessions);
    }

    /**
     * 获取会话消息列表
     */
    @Operation(summary = "获取会话消息列表")
    @GetMapping("/messages/{sessionId}")
    public AjaxResult getMessages(@PathVariable Long sessionId,
            @RequestParam(required = false) Long beforeMessageOrder,
            @RequestParam(required = false) Integer pageSize) {
        AjaxResult err = requireAgentPublishedBySessionId(sessionId);
        if (err != null) return err;
        return success(aiChatService.getMessagesPage(sessionId, beforeMessageOrder, pageSize));
    }

    /**
     * 删除会话
     */
    @Operation(summary = "删除会话")
    @DeleteMapping("/session/{sessionId}")
    public AjaxResult deleteSession(@PathVariable Long sessionId) {
        AjaxResult err = requireAgentPublishedBySessionId(sessionId);
        if (err != null) return err;
        aiChatService.deleteSession(sessionId);
        return success();
    }

    /**
     * 设置会话置顶
     */
    @Operation(summary = "设置会话置顶")
    @PutMapping("/session/{sessionId}/top")
    public AjaxResult setSessionTop(@PathVariable Long sessionId, @RequestParam Boolean top) {
        AjaxResult err = requireAgentPublishedBySessionId(sessionId);
        if (err != null) return err;
        aiChatService.setSessionTop(sessionId, top);
        return success();
    }

    /**
     * 获取会话的知识库选择（从 Redis 恢复，跨浏览器有效；公开页需传 userKey 验证归属）
     */
    @Operation(summary = "获取会话知识库选择")
    @GetMapping("/session/{sessionId}/knowledge-selection")
    public AjaxResult getKnowledgeSelection(@PathVariable Long sessionId, @RequestParam(required = false) String userKey) {
        AjaxResult err = requireWorkOrPublishedSession(sessionId);
        if (err != null) return err;
        if (StrUtil.isNotBlank(userKey)) {
            AiChatSession session = aiChatSessionMapper.selectById(sessionId);
            if (session != null && !userKey.equals(session.getUserKey())) {
                return error("无权限访问该会话！");
            }
        }
        Map<String, Object> data = sessionKnowledgeSelectionService.loadSelection(sessionId);
        if (data.isEmpty()) {
            data.put("selectedKnowledgeIds", List.<Long>of());
            data.put("enableWebSearch", false);
            data.put("enableKnowledge", true);
            data.put("hasSelection", false);
        }
        return success(data);
    }

    /**
     * 保存会话的知识库选择（存 Redis，跨浏览器持久化；公开页需传 userKey 验证归属）
     */
    @Operation(summary = "保存会话知识库选择")
    @PutMapping("/session/{sessionId}/knowledge-selection")
    public AjaxResult saveKnowledgeSelection(@PathVariable Long sessionId, @RequestBody Map<String, Object> params) {
        AjaxResult err = requireWorkOrPublishedSession(sessionId);
        if (err != null) return err;
        if (params != null && StrUtil.isNotBlank((String) params.get("userKey"))) {
            AiChatSession session = aiChatSessionMapper.selectById(sessionId);
            if (session != null && !params.get("userKey").equals(session.getUserKey())) {
                return error("无权限访问该会话！");
            }
        }
        @SuppressWarnings("unchecked")
        List<?> raw = (List<?>) params.get("selectedKnowledgeIds");
        List<Long> ids = raw != null ? raw.stream()
                .map(e -> e instanceof Number ? ((Number) e).longValue() : Long.parseLong(String.valueOf(e)))
                .toList() : List.of();
        Boolean enableWebSearch = params != null && params.containsKey("enableWebSearch")
                ? Boolean.TRUE.equals(params.get("enableWebSearch")) : null;
        Boolean enableKnowledge = params != null && params.containsKey("enableKnowledge")
                ? Boolean.TRUE.equals(params.get("enableKnowledge")) : null;
        String selectedSkillKey = null;
        if (params != null && params.containsKey("selectedSkillKey")) {
            Object rawKey = params.get("selectedSkillKey");
            selectedSkillKey = rawKey == null ? "" : String.valueOf(rawKey);
        }
        String selectionMode = params != null && params.get("selectionMode") != null
                ? String.valueOf(params.get("selectionMode"))
                : null;
        sessionKnowledgeSelectionService.saveSelection(sessionId, ids, enableWebSearch, enableKnowledge,
                selectedSkillKey, selectionMode);
        return success();
    }

    /**
     * 更新会话标题
     */
    @Operation(summary = "更新会话标题")
    @PutMapping("/session/{sessionId}")
    public AjaxResult updateSession(@PathVariable Long sessionId, @RequestBody Map<String, String> params) {
        AjaxResult err = requireAgentPublishedBySessionId(sessionId);
        if (err != null) return err;
        String title = params != null ? params.get("title") : null;
        if (StrUtil.isBlank(title)) {
            return error("会话标题不能为空！");
        }
        aiChatService.updateSession(sessionId, title);
        return success();
    }

    /**
     * 获取智能体关联的知识库列表
     */
    @Operation(summary = "获取智能体关联的知识库列表")
    @GetMapping("/knowledge-bases")
    public AjaxResult getKnowledgeBases(@RequestParam String uniqueKey) {
        if (StrUtil.isBlank(uniqueKey)) {
            return error("uniqueKey不能为空");
        }
        AiAgent agent = aiAgentMapper.selectOne(
                new LambdaQueryWrapper<AiAgent>()
                        .eq(AiAgent::getUniqueKey, uniqueKey)
                        .last("LIMIT 1"));
        if (agent == null) {
            return error("智能体不存在！");
        }
        // 通用智能体：返回当前 Token 用户可访问的二级库，禁止走 know_ids 固定绑定逻辑
        if (com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            try {
                generalAgentRequestGuard.requirePublicAvailable();
                GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
                return success(accessibleKnowledgeResolver.resolveChatKnowledgeList(principal.getUserId()));
            } catch (GeneralAgentException e) {
                return AjaxResult.error(e.getHttpStatus(), e.getMessage());
            }
        }
        AjaxResult err = checkAgentPublished(agent);
        if (err != null) return err;
        if (StrUtil.isBlank(agent.getKnowIds())) {
            return success(List.of());
        }
        String[] knowIdArray = agent.getKnowIds().split(",");
        List<Long> knowIdList = java.util.Arrays.stream(knowIdArray)
                .filter(StrUtil::isNotBlank)
                .map(Long::parseLong)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        if (knowIdList.isEmpty()) {
            return success(List.of());
        }
        List<ChatKnowledgeBaseResponse> result = com.wanji.know.util.ChatKnowledgeBaseListBuilder
                .build(aiKnowledgeMapper, knowIdList);
        result = result.stream()
                .filter(r -> r != null && Integer.valueOf(2).equals(r.getLevel()))
                .collect(java.util.stream.Collectors.toList());
        return success(result);
    }

    /**
     * 删除消息
     */
    @Operation(summary = "删除消息")
    @DeleteMapping("/message/{messageId}")
    public AjaxResult deleteMessage(@PathVariable Long messageId) {
        AjaxResult err = requireAgentPublishedByMessageId(messageId);
        if (err != null) return err;
        aiChatService.deleteMessage(messageId);
        return success();
    }

    /**
     * 提交反馈
     */
    @Operation(summary = "提交反馈")
    @PostMapping("/feedback")
    public AjaxResult submitFeedback(@RequestBody Map<String, Object> params) {
        Long messageId = Long.valueOf(params.get("messageId").toString());
        AjaxResult err = requireAgentPublishedByMessageId(messageId);
        if (err != null) return err;
        String type = params.get("type").toString();
        String content = params.containsKey("content") ? params.get("content").toString() : "";
        Integer versionOrder = params.containsKey("versionOrder") && params.get("versionOrder") != null
                ? Integer.valueOf(params.get("versionOrder").toString()) : null;
        List<String> reasonTags = parseReasonTags(params.get("reasonTags"));
        Integer score = params.containsKey("score") && params.get("score") != null
                ? Integer.valueOf(params.get("score").toString()) : null;
        aiChatService.submitFeedback(messageId, type, content, versionOrder, reasonTags, score);
        return success();
    }

    /**
     * 取消反馈（删除点赞/拉踩）- 支持 DELETE 和 POST（部分代理/网关对 DELETE 支持不佳）
     */
    @Operation(summary = "取消反馈")
    @DeleteMapping("/feedback")
    public AjaxResult cancelFeedbackDelete(@RequestParam Long messageId, @RequestParam(required = false) Integer versionOrder) {
        AjaxResult err = requireAgentPublishedByMessageId(messageId);
        if (err != null) return err;
        aiChatService.cancelFeedback(messageId, versionOrder);
        return success();
    }

    @Operation(summary = "取消反馈(POST)")
    @PostMapping("/feedback/cancel")
    public AjaxResult cancelFeedbackPost(@RequestBody Map<String, Object> params) {
        if (params == null || params.get("messageId") == null) return error("messageId不能为空");
        Long messageId = Long.valueOf(params.get("messageId").toString());
        AjaxResult err = requireAgentPublishedByMessageId(messageId);
        if (err != null) return err;
        Integer versionOrder = params.containsKey("versionOrder") && params.get("versionOrder") != null
                ? Integer.valueOf(params.get("versionOrder").toString()) : null;
        aiChatService.cancelFeedback(messageId, versionOrder);
        return success();
    }

    @Operation(summary = "提交智能体建议反馈（公开页）")
    @PostMapping("/suggestion-feedback")
    public AjaxResult submitSuggestionFeedback(@RequestBody Map<String, Object> params) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        if (params == null || params.get("agentId") == null) {
            return error("agentId不能为空");
        }
        Long agentId = Long.valueOf(params.get("agentId").toString());
        AjaxResult pubErr = requireAgentPublishedByAgentId(agentId);
        if (pubErr != null) {
            return pubErr;
        }
        String presetType = params.get("presetType") != null ? params.get("presetType").toString() : null;
        String content = params.get("content") != null ? params.get("content").toString() : null;
        agentSuggestionFeedbackService.submit(agentId, presetType, content);
        return success("提交成功");
    }

    @Operation(summary = "我的智能体建议反馈列表（公开页）")
    @GetMapping("/suggestion-feedback/list")
    public AjaxResult listMySuggestionFeedback(@RequestParam Long agentId,
                                               @RequestParam(required = false, defaultValue = "50") int limit) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        AjaxResult pubErr = requireAgentPublishedByAgentId(agentId);
        if (pubErr != null) {
            return pubErr;
        }
        return success(agentSuggestionFeedbackService.listMine(agentId, limit));
    }

    @SuppressWarnings("unchecked")
    private List<String> parseReasonTags(Object raw) {
        if (raw == null) return null;
        if (raw instanceof List) {
            List<?> list = (List<?>) raw;
            return list.stream()
                    .map(v -> v != null ? v.toString().trim() : null)
                    .filter(StrUtil::isNotBlank)
                    .collect(java.util.stream.Collectors.toList());
        }
        return null;
    }

    /**
     * 重新生成回答（SSE 流式）- 与 AiChatController 共用 streamChatWithMetadata，事件格式一致
     */
    @Operation(summary = "重新生成回答")
    @PostMapping(value = "/message/{messageId}/regenerate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter regenerateMessage(@PathVariable Long messageId, @RequestBody Map<String, Object> params,
            HttpServletResponse response) {
        Long sessionId = null;
        if (params != null && params.get("sessionId") != null) {
            Object sid = params.get("sessionId");
            if (sid instanceof Number) {
                sessionId = ((Number) sid).longValue();
            } else if (sid instanceof String) {
                try {
                    sessionId = Long.parseLong((String) sid);
                } catch (NumberFormatException e) {
                    log.warn("sessionId 格式无效: {}", sid);
                }
            } else {
                try {
                    sessionId = Long.parseLong(String.valueOf(sid));
                } catch (NumberFormatException e) {
                    log.warn("sessionId 格式无效: {}", sid);
                }
            }
        }
        Boolean enableWebSearch = params != null && params.containsKey("enableWebSearch")
                ? Boolean.TRUE.equals(params.get("enableWebSearch")) : null;
        String message = params != null && params.get("message") != null
                ? params.get("message").toString().trim() : null;
        if (StrUtil.isBlank(message)) message = null;
        if (sessionId == null) {
            SseEmitter emitter = new SseEmitter(5000L);
            try {
                emitter.send(SseEmitter.event()
                        .name("error")
                        .data("{\"code\":\"INVALID_REQUEST\",\"message\":\"sessionId不能为空\"}"));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
            return emitter;
        }
        final Long finalSessionId = sessionId;
        AjaxResult err = requireAgentPublishedBySessionId(sessionId);
        if (err != null) {
            SseEmitter emitter = new SseEmitter(5000L);
            try {
                emitter.send(SseEmitter.event()
                        .name("error")
                        .data("{\"code\":\"AGENT_NOT_PUBLISHED\",\"message\":\"" + escapeJsonForSse(MSG_AGENT_NOT_PUBLISHED) + "\"}"));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
            return emitter;
        }
        AjaxResult ownErr = requirePublicSessionOwnedIfNeeded(
                aiChatSessionMapper.selectById(sessionId), params);
        if (ownErr != null) {
            return sseErrorEmitter("NO_PERMISSION", "会话不存在或无权访问");
        }

        String chatUserKey = currentChatUserKey();
        if (!chatConcurrencyLimiter.tryAcquire(chatUserKey)) {
            return sseErrorEmitter("CHAT_BUSY", chatConcurrencyLimiter.busyMessage());
        }
        aiChatService.warmupEmbeddingModel();
        disableSseResponseBuffering(response);
        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        List<Long> kbFallback = parseLongIdList(params != null ? params.get("selectedKnowledgeIds") : null);
        Boolean enableKnowledge = params != null && params.containsKey("enableKnowledge")
                ? Boolean.TRUE.equals(params.get("enableKnowledge"))
                : null;
        Flux<Map<String, String>> flux;
        try {
            flux = aiChatService.regenerateMessage(
                    messageId, sessionId, enableWebSearch, message, kbFallback, enableKnowledge)
                    .onErrorResume(e -> {
                        log.error("公开页重新生成流式响应出错", e);
                        String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                "REGENERATE_ERROR", escapeJsonForSse(e.getMessage()));
                        return Flux.just(Map.of("eventType", "error", "data", errorData));
                    })
                    .doOnComplete(() -> log.info("公开页重新生成流式响应完成"))
                    .doFinally(signal -> chatConcurrencyLimiter.release(chatUserKey));
        } catch (RuntimeException ex) {
            chatConcurrencyLimiter.release(chatUserKey);
            throw ex;
        }

        StreamContextHolder.StreamContext ctx = new StreamContextHolder.StreamContext();
        StreamContextHolder.CONTEXTS.put(finalSessionId, ctx);
        ObjectMapper objectMapper = new ObjectMapper();

        Disposable subscription = flux
                .subscribeOn(Schedulers.boundedElastic())
                .limitRate(1)
                .subscribe(
                        event -> {
                            Disposable sub = ctx.subscriptionRef.get();
                            if (sub != null && sub.isDisposed()) return;
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            if ("start".equals(eventType) && data != null && !data.isEmpty()) {
                                try {
                                    JsonNode node = objectMapper.readTree(data);
                                    if (node.has("messageId")) ctx.messageIdRef.set(node.get("messageId").asLong());
                                } catch (Exception ignored) { }
                            }
                            if ("chunk".equals(eventType) || "think".equals(eventType) || "complete".equals(eventType)) {
                                if (data != null && !data.isEmpty()) {
                                    try {
                                        JsonNode node = objectMapper.readTree(data);
                                        if (node.has("content") && node.get("content").isTextual())
                                            ctx.contentAccum.append(node.get("content").asText());
                                    } catch (Exception ignored) { }
                                }
                            }
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开，取消公开页重新生成流式响应 sessionId={}", finalSessionId);
                                Long msgId = ctx.messageIdRef.get();
                                String contentToSave = ctx.contentAccum.toString();
                                if (msgId != null && !contentToSave.isEmpty()) {
                                    try {
                                        aiChatMessageMapper.updateContentById(msgId, contentToSave);
                                        log.info("已保存中断时的消息内容 messageId={} length={}", msgId, contentToSave.length());
                                    } catch (Exception ex) {
                                        log.warn("保存中断消息内容失败 messageId={}", msgId, ex);
                                    }
                                }
                                StreamContextHolder.CONTEXTS.remove(finalSessionId);
                                if (sub != null) sub.dispose();
                                return;
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        ctx.subscriptionRef.set(subscription);

        emitter.onCompletion(() -> onSseClientDisconnect(finalSessionId, ctx, "public-regenerate-completion"));
        emitter.onTimeout(() -> onSseClientDisconnect(finalSessionId, ctx, "public-regenerate-timeout"));
        emitter.onError(e -> onSseClientDisconnect(finalSessionId, ctx, "public-regenerate-error"));
        return emitter;
    }

    /**
     * 查询会话有效对话模型能力：公开页用于历史 skipped 图片提示。
     */
    @Operation(summary = "查询会话有效对话模型能力")
    @GetMapping("/session/{sessionId}/capability")
    public AjaxResult sessionCapability(@PathVariable Long sessionId) {
        AjaxResult err = requireWorkOrPublishedSession(sessionId);
        if (err != null) {
            return err;
        }
        try {
            ChatModelCapability capability = capabilityResolver.resolveForSession(sessionId, null);
            java.util.Map<String, Object> data = new java.util.HashMap<>();
            data.put("modelId", capability.modelId());
            data.put("multimodal", capability.multimodal());
            data.put("image2TextEnabled", capability.image2TextEnabled());
            return success(data);
        } catch (Exception e) {
            return error(e.getMessage());
        }
    }

    /**
     * 创建附件记录
     */
    @Operation(summary = "创建附件记录")
    @PostMapping("/attachments")
    public AjaxResult createAttachment(@RequestBody Map<String, Object> params) {
        Long sessionId = Long.valueOf(params.get("sessionId").toString());
        AjaxResult err = requireWorkOrPublishedSession(sessionId);
        if (err != null) return err;
        String fileName = params.get("fileName").toString();
        String originalFileName = params.get("originalFileName").toString();
        String fileType = params.get("fileType").toString();
        Long fileSize = Long.valueOf(params.get("fileSize").toString());
        boolean skipOcr = Boolean.TRUE.equals(params.get("skipOcr"));
        Long aiModelId;
        try {
            aiModelId = parseOptionalLong(params.get("aiModelId"));
        } catch (NumberFormatException e) {
            return error("aiModelId格式无效");
        }
        com.wanji.know.dto.response.AttachmentUploadResponse response = aiChatAttachmentService
                .createAttachment(sessionId, fileName, originalFileName, fileType, fileSize,
                        skipOcr, aiModelId, resolveAttachmentUploader(params));
        return success(response);
    }

    /**
     * 获取附件详情
     */
    @Operation(summary = "获取附件详情")
    @GetMapping("/attachments/{attachmentId}")
    public AjaxResult getAttachment(@PathVariable Long attachmentId) {
        var att = aiChatAttachmentService.getAttachment(attachmentId);
        if (att == null) return error("附件不存在！");
        AjaxResult err = requireWorkOrPublishedSession(att.getSessionId());
        if (err != null) return err;
        return success(att);
    }

    /**
     * 获取会话的所有附件
     */
    @Operation(summary = "获取会话的所有附件")
    @GetMapping("/attachments/session/{sessionId}")
    public AjaxResult getAttachmentsBySession(@PathVariable Long sessionId) {
        AjaxResult err = requireWorkOrPublishedSession(sessionId);
        if (err != null) return err;
        return success(aiChatAttachmentService.getAttachmentsBySessionId(sessionId));
    }

    /**
     * 删除附件
     */
    @Operation(summary = "删除附件")
    @DeleteMapping("/attachments/{attachmentId}")
    public AjaxResult deleteAttachment(@PathVariable Long attachmentId) {
        var attachment = aiChatAttachmentService.getAttachment(attachmentId);
        if (attachment != null) {
            AjaxResult err = requireWorkOrPublishedSession(attachment.getSessionId());
            if (err != null) {
                return err;
            }
        }
        aiChatAttachmentService.deleteAttachment(attachmentId);
        return success();
    }

    private AjaxResult requireLoggedInUser() {
        try {
            if (StrUtil.isBlank(SecurityUtils.getUsername())) {
                return error("请先登录后再补充录入知识库");
            }
        } catch (Exception e) {
            return error("请先登录后再补充录入知识库");
        }
        return null;
    }

    @Operation(summary = "提交问答补充录入（需登录）")
    @PostMapping("/kb-supplement")
    public AjaxResult submitKbSupplement(@Valid @RequestBody ChatKbSupplementSubmitRequest req) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        // 通用智能体本期不开放知识库写入口，服务端直接拒绝，不能只靠前端隐藏
        AiAgent supplementAgent = aiAgentMapper.selectById(req.getAgentId());
        if (supplementAgent != null
                && com.wanji.know.constant.AgentType.GENERAL.equals(supplementAgent.getAgentType())) {
            throw new GeneralAgentException("通用智能体不支持补充录入", 403);
        }
        AjaxResult err = requireAgentPublishedByAgentId(req.getAgentId());
        if (err != null) {
            return err;
        }
        if (isManualKbSupplementMessageId(req.getMessageId())) {
            err = requireAgentPublishedBySessionId(req.getSessionId());
            if (err != null) {
                return err;
            }
        }
        return success(chatKbSupplementService.submit(req, SecurityUtils.getUsername()));
    }

    @Operation(summary = "查询当前用户对某条消息的补充记录")
    @GetMapping("/kb-supplement/by-message")
    public AjaxResult getKbSupplementByMessage(
            @RequestParam Long messageId,
            @RequestParam(required = false, defaultValue = "0") Integer versionOrder,
            @RequestParam(required = false) Long sessionId) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        AjaxResult err;
        if (isManualKbSupplementMessageId(messageId)) {
            if (sessionId != null) {
                err = requireAgentPublishedBySessionId(sessionId);
            } else {
                // 新建手动录入：仅校验登录，由提交接口再校验 sessionId
                err = null;
            }
        } else {
            err = requireAgentPublishedByMessageId(messageId);
        }
        if (err != null) {
            return err;
        }
        return success(chatKbSupplementService.getForMessage(messageId, versionOrder, sessionId, SecurityUtils.getUsername()));
    }

    @Operation(summary = "批量查询补充状态")
    @GetMapping("/kb-supplement/batch")
    public AjaxResult batchKbSupplement(@RequestParam String messageIds) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        List<Long> ids = java.util.Arrays.stream(messageIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .collect(java.util.stream.Collectors.toList());
        return success(chatKbSupplementService.mapByMessageIds(ids, SecurityUtils.getUsername()));
    }

    @Operation(summary = "撤回补充录入")
    @PutMapping("/kb-supplement/{id}/withdraw")
    public AjaxResult withdrawKbSupplement(@PathVariable Long id) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        return success(chatKbSupplementService.withdraw(id, SecurityUtils.getUsername()));
    }

    @Operation(summary = "补充录入统计（当前用户）")
    @GetMapping("/kb-supplement/stats")
    public AjaxResult kbSupplementStats(
            @RequestParam Long agentId,
            @RequestParam(required = false) Long sessionId) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        AjaxResult err = requireAgentPublishedByAgentId(agentId);
        if (err != null) {
            return err;
        }
        return success(chatKbSupplementService.getStats(agentId, sessionId, SecurityUtils.getUsername()));
    }

    @Operation(summary = "补充录入统计（按会话分组，当前用户）")
    @GetMapping("/kb-supplement/stats/grouped")
    public AjaxResult kbSupplementStatsGrouped(@RequestParam Long agentId) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        AjaxResult err = requireAgentPublishedByAgentId(agentId);
        if (err != null) {
            return err;
        }
        return success(chatKbSupplementService.getStatsGrouped(agentId, SecurityUtils.getUsername()));
    }

    private static List<Long> parseLongIdList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Long> ids = new java.util.ArrayList<>();
        for (Object e : list) {
            if (e instanceof Number n) {
                ids.add(n.longValue());
            } else if (e != null) {
                try {
                    ids.add(Long.parseLong(e.toString()));
                } catch (NumberFormatException ignored) {
                    // skip invalid id
                }
            }
        }
        return ids;
    }

    @Operation(summary = "语音转文字（飞书 H5 录音上传）")
    @PostMapping(value = "/speech/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AjaxResult transcribeSpeech(@RequestParam("file") MultipartFile file) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        if (file == null || file.isEmpty()) {
            return error("请上传音频文件");
        }
        try {
            String text = chatSpeechTranscribeService.transcribe(file.getBytes(),
                    file.getOriginalFilename());
            return success(Map.of("text", text));
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (IllegalStateException e) {
            log.warn("语音转写失败: {}", e.getMessage());
            return error(StrUtil.blankToDefault(e.getMessage(), "语音识别失败，请稍后重试"));
        } catch (Exception e) {
            log.warn("语音转写失败: {}", e.getMessage(), e);
            return error("语音识别失败，请稍后重试");
        }
    }

    @Operation(summary = "创建流式语音识别会话（公开页）")
    @PostMapping("/speech/stream/session")
    public AjaxResult createSpeechStreamSession() {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            com.wanji.know.service.speech.SpeechStreamSession session = speechStreamSessionManager.createSession();
            return success(Map.of("sessionId", session.getSessionId()));
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (Exception e) {
            log.warn("创建语音流会话失败: {}", e.getMessage(), e);
            return error("无法启动流式语音识别");
        }
    }

    @Operation(summary = "订阅流式语音识别 SSE（公开页）")
    @GetMapping(value = "/speech/stream/{sessionId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter speechStreamEvents(@PathVariable String sessionId, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        return speechStreamSessionManager.subscribe(sessionId);
    }

    @Operation(summary = "上传 PCM 音频分片（公开页）")
    @PostMapping(value = "/speech/stream/{sessionId}/chunk", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public AjaxResult speechStreamChunk(@PathVariable String sessionId, @RequestBody byte[] body) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        if (body == null || body.length == 0) {
            return success();
        }
        try {
            speechStreamSessionManager.sendChunk(sessionId, body);
            return success();
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (Exception e) {
            log.warn("语音流分片失败: {}", e.getMessage());
            return error("语音分片上传失败");
        }
    }

    @Operation(summary = "取消流式语音识别（公开页）")
    @PostMapping("/speech/stream/{sessionId}/cancel")
    public AjaxResult speechStreamCancel(@PathVariable String sessionId) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        speechStreamSessionManager.cancelSession(sessionId);
        return success();
    }

    @Operation(summary = "结束流式语音识别（公开页）")
    @PostMapping("/speech/stream/{sessionId}/finish")
    public AjaxResult speechStreamFinish(@PathVariable String sessionId) {
        AjaxResult loginErr = requireLoggedInUser();
        if (loginErr != null) {
            return loginErr;
        }
        try {
            speechStreamSessionManager.finish(sessionId);
            return success();
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (Exception e) {
            log.warn("结束语音流失败: {}", e.getMessage());
            return error("结束语音识别失败");
        }
    }
}
