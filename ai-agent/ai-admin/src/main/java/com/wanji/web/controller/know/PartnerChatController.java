package com.wanji.web.controller.know;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.domain.AiPartnerChatMessage;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.request.PartnerChatAppendMessageRequest;
import com.wanji.know.dto.request.PartnerChatSendRequest;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IPartnerAgentStreamService;
import com.wanji.know.service.IPartnerChatService;
import com.wanji.know.service.IPartnerChatSendService;
import com.wanji.know.service.impl.PartnerAgentChatBridgeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 智能伙伴首页统一聊天（Aily 式单主线，无多会话 UI）
 */
@Tag(name = "智能伙伴聊天")
@RestController
@RequestMapping("/know/partner/chat")
@RequiredArgsConstructor
@Slf4j
public class PartnerChatController extends BaseController {

    private final IPartnerChatService partnerChatService;
    private final IPartnerChatSendService partnerChatSendService;
    private final IPartnerAgentStreamService partnerAgentStreamService;
    private final PartnerAgentChatBridgeService partnerAgentChatBridgeService;
    private final IAiChatService aiChatService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Operation(summary = "加载当前用户对话主线（含消息）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/thread")
    public AjaxResult thread() {
        return success(partnerChatService.loadMainThread(getUsername()));
    }

    @Operation(summary = "会话消息列表")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/messages/{sessionId}")
    public AjaxResult messages(@PathVariable Long sessionId) {
        List<AiPartnerChatMessage> list = partnerChatService.listMessages(sessionId, getUsername());
        return success(list);
    }

    @Operation(summary = "追加消息")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @PostMapping("/message")
    public AjaxResult appendMessage(@RequestBody PartnerChatAppendMessageRequest req) {
        if (req == null) {
            return error("参数不能为空");
        }
        Long sessionId = req.getSessionId();
        if (sessionId == null) {
            sessionId = partnerChatService.getOrCreateMainThread(getUsername()).getId();
        }
        AiPartnerChatMessage m = partnerChatService.appendMessage(
                sessionId,
                req.getRole(),
                req.getContent(),
                req.getContextInstanceId(),
                req.getContextAgentUniqueKey(),
                req.getNewTopic(),
                getUsername());
        return success(m);
    }

    @Operation(summary = "发送并生成助手回复（非流式，技能/通用）")
    @PreAuthorize("@ss.hasPermi('know:skill:use')")
    @PostMapping("/send")
    public AjaxResult send(@RequestBody PartnerChatSendRequest body) {
        if (body == null) {
            return error("参数不能为空");
        }
        if (body.getSessionId() == null) {
            body.setSessionId(partnerChatService.getOrCreateMainThread(getUsername()).getId());
        }
        if (body.getUserMessageId() == null) {
            return error("userMessageId 不能为空");
        }
        if (StrUtil.isNotBlank(body.getAgentUniqueKey())) {
            return error("Agent 模式请使用流式接口 /agent/stream");
        }
        return success(partnerChatSendService.send(body, getUsername()));
    }

    @Operation(summary = "删除单条消息")
    @PreAuthorize("@ss.hasPermi('know:skill:use')")
    @DeleteMapping("/message/{messageId}")
    public AjaxResult deleteMessage(@PathVariable Long messageId) {
        partnerChatService.deleteMessage(messageId, getUsername());
        return success();
    }

    @Operation(summary = "清空当前对话主线上下文")
    @PreAuthorize("@ss.hasPermi('know:skill:use')")
    @PostMapping("/thread/clear")
    public AjaxResult clearThread() {
        String username = getUsername();
        Long sessionId = partnerChatService.getOrCreateMainThread(username).getId();
        partnerChatService.clearThreadMessages(sessionId, username);
        partnerAgentChatBridgeService.clearAgentSessionCache(username);
        return success();
    }

    @Operation(summary = "知识库 Agent 流式发送（SSE）")
    @PreAuthorize("@ss.hasPermi('know:skill:use')")
    @PostMapping(value = "/agent/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter agentStream(@RequestBody PartnerChatSendRequest body) {
        String username = getUsername();
        if (body == null) {
            throw new IllegalArgumentException("参数不能为空");
        }
        if (body.getSessionId() == null) {
            body.setSessionId(partnerChatService.getOrCreateMainThread(username).getId());
        }
        if (body.getUserMessageId() == null) {
            throw new IllegalArgumentException("userMessageId 不能为空");
        }
        if (StrUtil.isBlank(body.getAgentUniqueKey())) {
            throw new IllegalArgumentException("agentUniqueKey 不能为空");
        }

        aiChatService.warmupEmbeddingModel();
        long startedMs = System.currentTimeMillis();
        ChatRequest chatReq = partnerAgentStreamService.buildAgentChatRequest(body, username);
        Long bridgeSessionId = chatReq.getSessionId();

        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);
        StringBuilder contentAccum = new StringBuilder();
        AtomicBoolean finalized = new AtomicBoolean(false);

        Flux<Map<String, String>> flux = partnerAgentStreamService.streamAgentChat(chatReq)
                .onErrorResume(e -> {
                    log.error("伙伴 Agent 流式响应出错", e);
                    String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                            "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                    return Flux.just(Map.of("eventType", "error", "data", errorData));
                });

        final Disposable[] subscriptionHolder = new Disposable[1];
        subscriptionHolder[0] = flux
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            accumulateStreamContent(eventType, data, contentAccum);
                            if ("complete".equals(eventType)) {
                                finalizePartnerReply(body, username, startedMs, contentAccum.toString(),
                                        bridgeSessionId, chatReq.getUniqueKey(), finalized);
                            }
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("伙伴 Agent 流客户端断开 bridgeSessionId={}", bridgeSessionId);
                                finalizePartnerReply(body, username, startedMs, contentAccum.toString(),
                                        bridgeSessionId, chatReq.getUniqueKey(), finalized);
                                Disposable sub = subscriptionHolder[0];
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
                            finalizePartnerReply(body, username, startedMs, contentAccum.toString(),
                                    bridgeSessionId, chatReq.getUniqueKey(), finalized);
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        Disposable subscription = subscriptionHolder[0];

        emitter.onCompletion(() -> {
            finalizePartnerReply(body, username, startedMs, contentAccum.toString(),
                    bridgeSessionId, chatReq.getUniqueKey(), finalized);
            if (!subscription.isDisposed()) {
                subscription.dispose();
            }
        });
        emitter.onTimeout(() -> {
            finalizePartnerReply(body, username, startedMs, contentAccum.toString(),
                    bridgeSessionId, chatReq.getUniqueKey(), finalized);
            if (!subscription.isDisposed()) {
                subscription.dispose();
            }
        });
        emitter.onError(e -> {
            finalizePartnerReply(body, username, startedMs, contentAccum.toString(),
                    bridgeSessionId, chatReq.getUniqueKey(), finalized);
            if (!subscription.isDisposed()) {
                subscription.dispose();
            }
        });
        return emitter;
    }

    private void accumulateStreamContent(String eventType, String data, StringBuilder contentAccum) {
        if (!"chunk".equals(eventType) && !"complete".equals(eventType)) {
            return;
        }
        if (data == null || data.isEmpty()) {
            return;
        }
        try {
            JsonNode node = objectMapper.readTree(data);
            if (node.has("content") && node.get("content").isTextual()) {
                if ("chunk".equals(eventType)) {
                    contentAccum.append(node.get("content").asText());
                } else if ("complete".equals(eventType)) {
                    String completeContent = node.get("content").asText();
                    if (!completeContent.isEmpty()) {
                        contentAccum.setLength(0);
                        contentAccum.append(completeContent);
                    }
                }
            }
        } catch (Exception ignored) {
            // ignore malformed chunk
        }
    }

    private void finalizePartnerReply(PartnerChatSendRequest body, String username, long startedMs,
            String content, Long bridgeSessionId, String agentUniqueKey, AtomicBoolean finalized) {
        if (finalized.get()) {
            return;
        }
        String trimmed = StrUtil.trimToEmpty(content);
        if (trimmed.isEmpty()) {
            return;
        }
        finalized.set(true);
        long elapsedMs = System.currentTimeMillis() - startedMs;
        try {
            partnerAgentStreamService.finalizePartnerAssistantMessage(body, trimmed, elapsedMs, username);
            if (bridgeSessionId != null && StrUtil.isNotBlank(agentUniqueKey)) {
                partnerAgentStreamService.rememberBridgeSession(username, agentUniqueKey.trim(), bridgeSessionId);
            }
        } catch (Exception ex) {
            log.error("伙伴 Agent 流式落库失败 sessionId={} userMsgId={}", body.getSessionId(),
                    body.getUserMessageId(), ex);
        }
    }

    private static String escapeJsonForSse(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }
}
