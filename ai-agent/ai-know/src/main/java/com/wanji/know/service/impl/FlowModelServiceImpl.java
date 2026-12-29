package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiModel;
import com.wanji.know.domain.AiSkill;
import com.wanji.know.domain.AiSkillInstance;
import com.wanji.know.dto.request.FlowChatRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.know.mapper.AiSkillInstanceMapper;
import com.wanji.know.mapper.AiSkillMapper;
import com.wanji.know.service.IFlowModelService;
import com.wanji.know.util.OpenAiCompatSupport;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 流程模型（API工作流）服务实现：纯标准 OpenAI 协议接入外部网关。
 *
 * <p>独立分支：不检索知识库、不带附件、不拼历史；仅发当前一条 user 文本，多轮由上游网关自管（若支持）。
 * 落库走独立路径（不复用 {@code streamChatWithMetadata}，避免触发 RAG 副作用），直接写 user/assistant 两条 {@link AiChatMessage}。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FlowModelServiceImpl implements IFlowModelService {

    private static final String MODEL_TYPE_FLOW = "flow";

    private final AiModelMapper aiModelMapper;
    private final AiAgentMapper aiAgentMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiSkillInstanceMapper aiSkillInstanceMapper;
    private final AiSkillMapper aiSkillMapper;

    @Override
    public Flux<Map<String, String>> streamFlowChat(FlowChatRequest req, String username) {
        if (req == null || StrUtil.isBlank(req.getMessage())) {
            return Flux.error(new ServiceException("message 不能为空"));
        }
        String userMessage = req.getMessage().trim();
        String userKey = StrUtil.isNotBlank(req.getExternalUserKey()) ? req.getExternalUserKey()
                : (StrUtil.isNotBlank(username) ? username : "default");
        // 透传给上游的 user 字段：前端显式传入优先，否则回退「用户名_会话ID」
        String flowUser = StrUtil.isNotBlank(req.getUser()) ? req.getUser()
                : buildDefaultFlowUser(username, userKey, req.getSessionId());
        String flowId = resolveFlowId(req);

        return Flux.defer(() -> {
            AiModel flowModel = resolveFlowModel(req.getModelId());
            String postUrl = OpenAiCompatSupport.resolveOpenAiChatCompletionsUrl(flowModel);
            if (StrUtil.isBlank(postUrl)) {
                return Flux.error(new ServiceException("流程模型地址未配置"));
            }
            JSONObject modelCfg = StrUtil.isNotBlank(flowModel.getConfig())
                    ? JSONUtil.parseObj(flowModel.getConfig()) : new JSONObject();
            // 默认非流式：上游按完整 chat.completion 返回；仅当 config 显式开启 stream:true 时才按 SSE 增量解析。
            boolean streamMode = modelCfg != null && modelCfg.getBool("stream", false);
            String bodyJson = OpenAiCompatSupport.buildOpenAiRequestJsonFromMessages(
                    flowModel, modelCfg, List.of(new UserMessage(userMessage)), streamMode, flowUser, flowId);

            // 会话归属：解析 uniqueKey → agent → session（无则创建）
            AiChatSession session = resolveOrCreateSession(req, userKey);
            AiChatMessage userMsg = persistUserMessage(session, userMessage, flowModel);

            long start = System.currentTimeMillis();
            StringBuilder acc = new StringBuilder();

            // start 事件（对齐 streamChatWithMetadata 事件格式）
            Map<String, String> startEvent = event("start",
                    "{\"messageId\":" + userMsg.getId() + ",\"sessionId\":" + session.getId() + "}");

            // flow_calling 阶段事件（可选进度提示）
            Map<String, String> callingEvent = event("flow_calling",
                    "{\"label\":\"正在请求 API工作流…\"}");

            Flux<Map<String, String>> upstream = streamUpstream(postUrl, flowModel, bodyJson, acc, streamMode)
                    .map(delta -> event("chunk", "{\"content\":" + JSONUtil.quote(delta) + "}"))
                    .concatWith(Flux.defer(() -> {
                        String reply = acc.toString();
                        AiChatMessage assistantMsg = persistAssistantMessage(session, reply, flowModel);
                        long elapsed = System.currentTimeMillis() - start;
                        return Flux.just(event("complete",
                                "{\"elapsedMs\":" + elapsed
                                        + ",\"messageId\":" + assistantMsg.getId()
                                        + "}"));
                    }))
                    .onErrorResume(e -> {
                        log.error("流程模型调用失败", e);
                        // 失败也落库已生成部分（若有）
                        if (acc.length() > 0) {
                            persistAssistantMessage(session, acc.toString(), flowModel);
                        }
                        String errData = "{\"code\":\"FLOW_ERROR\",\"message\":"
                                + JSONUtil.quote(StrUtil.nullToEmpty(e.getMessage())) + "}";
                        return Flux.just(event("error", errData));
                    });

            return Flux.just(startEvent, callingEvent).concatWith(upstream);
        }).subscribeOn(Schedulers.boundedElastic());
    }

    /**
     * 拉取上游响应。
     *
     * <p>{@code streamMode=true}：按 SSE 增量解析 {@code choices[0].delta.content}。
     * <p>{@code streamMode=false}（默认）：上游返回完整 {@code chat.completion}，整体读出后取
     * {@code choices[0].message.content} 作为单段正文 emit。
     */
    private Flux<String> streamUpstream(String postUrl, AiModel flowModel, String bodyJson, StringBuilder acc,
            boolean streamMode) {
        return Flux.create(sink -> {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(20))
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(postUrl))
                    .timeout(Duration.ofMinutes(30))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept", streamMode ? "text/event-stream" : "application/json")
                    .header("Authorization", "Bearer " + StrUtil.nullToEmpty(flowModel.getApiKey()))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                    .build();

            client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
                    .whenComplete((resp, err) -> {
                        if (err != null) {
                            sink.error(new ServiceException("流程模型请求失败: " + err.getMessage()));
                            return;
                        }
                        int sc = resp.statusCode();
                        if (sc < 200 || sc >= 300) {
                            sink.error(new ServiceException("流程模型上游 HTTP " + sc));
                            return;
                        }
                        try (InputStream in = resp.body()) {
                            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                            if (streamMode) {
                                String line;
                                while ((line = reader.readLine()) != null) {
                                    if (sink.isCancelled()) {
                                        return;
                                    }
                                    if (!line.startsWith("data:")) {
                                        continue;
                                    }
                                    String payload = line.substring(5).trim();
                                    if (payload.isEmpty() || "[DONE]".equals(payload)) {
                                        continue;
                                    }
                                    String delta = extractDeltaContent(payload);
                                    if (StrUtil.isNotBlank(delta)) {
                                        acc.append(delta);
                                        sink.next(delta);
                                    }
                                }
                                sink.complete();
                            } else {
                                StringBuilder raw = new StringBuilder();
                                String line;
                                while ((line = reader.readLine()) != null) {
                                    if (sink.isCancelled()) {
                                        return;
                                    }
                                    raw.append(line).append('\n');
                                }
                                String body = raw.toString();
                                String content = OpenAiCompatSupport.extractPlainAssistantContent(body);
                                if (StrUtil.isNotBlank(content)) {
                                    acc.append(content);
                                    sink.next(content);
                                }
                                sink.complete();
                            }
                        } catch (Exception e) {
                            sink.error(new ServiceException("解析流程模型流失败: " + e.getMessage()));
                        }
                    });
        });
    }

    private String extractDeltaContent(String payload) {
        try {
            JSONObject root = JSONUtil.parseObj(payload);
            var choices = root.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                return "";
            }
            JSONObject choice = choices.getJSONObject(0);
            JSONObject delta = choice.getJSONObject("delta");
            if (delta == null) {
                return "";
            }
            return StrUtil.nullToEmpty(delta.getStr("content"));
        } catch (Exception e) {
            return "";
        }
    }

    private String resolveFlowId(FlowChatRequest req) {
        if (req != null && StrUtil.isNotBlank(req.getFlowId())) {
            return req.getFlowId().trim();
        }
        if (req == null || req.getSkillInstanceId() == null) {
            return null;
        }
        AiSkillInstance inst = aiSkillInstanceMapper.selectById(req.getSkillInstanceId());
        if (inst == null || inst.getCatalogSkillId() == null) {
            return null;
        }
        AiSkill skill = aiSkillMapper.selectById(inst.getCatalogSkillId());
        return skill != null && StrUtil.isNotBlank(skill.getName()) ? skill.getName().trim() : null;
    }

    private AiModel resolveFlowModel(Long modelId) {
        // 工具型技能指定了绑定模型：优先用该模型（须为 flow 类型且启用）
        if (modelId != null) {
            AiModel specified = aiModelMapper.selectById(modelId);
            if (specified != null && "1".equals(specified.getStatus())
                    && MODEL_TYPE_FLOW.equals(specified.getModelType())) {
                return specified;
            }
            throw new ServiceException("技能绑定的流模型未配置或未开启");
        }
        List<AiModel> list = aiModelMapper.selectEnabledListByModelType(MODEL_TYPE_FLOW);
        if (CollUtil.isEmpty(list)) {
            throw new ServiceException("流程模型未配置或未开启");
        }
        return list.get(0);
    }

    private AiChatSession resolveOrCreateSession(FlowChatRequest req, String userKey) {
        if (req.getSessionId() != null) {
            AiChatSession session = aiChatSessionMapper.selectById(req.getSessionId());
            if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
                throw new ServiceException("会话不存在或已删除");
            }
            return session;
        }
        if (StrUtil.isBlank(req.getUniqueKey())) {
            throw new ServiceException("uniqueKey 不能为空");
        }
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, req.getUniqueKey()));
        if (CollUtil.isEmpty(agents)) {
            throw new ServiceException("智能体不存在");
        }
        AiAgent agent = agents.get(0);
        String title = StrUtil.isNotBlank(req.getMessage())
                ? req.getMessage().substring(0, Math.min(50, req.getMessage().length()))
                : "API工作流";
        AiChatSession session = new AiChatSession();
        session.setAgentId(agent.getId());
        session.setTitle(title);
        session.setUserKey(userKey);
        aiChatSessionMapper.insert(session);
        return session;
    }

    private AiChatMessage persistUserMessage(AiChatSession session, String message, AiModel flowModel) {
        AiChatMessage msg = new AiChatMessage();
        msg.setSessionId(session.getId());
        msg.setRole("user");
        msg.setContent(message);
        msg.setMessageOrder(getNextMessageOrder(session.getId()));
        msg.setCreateTime(new java.util.Date());
        aiChatMessageMapper.insert(msg);
        return msg;
    }

    private AiChatMessage persistAssistantMessage(AiChatSession session, String reply, AiModel flowModel) {
        AiChatMessage msg = new AiChatMessage();
        msg.setSessionId(session.getId());
        msg.setRole("assistant");
        msg.setContent(reply);
        msg.setMessageOrder(getNextMessageOrder(session.getId()));
        msg.setChatModelName(flowModel.getModelName());
        msg.setCreateTime(new java.util.Date());
        aiChatMessageMapper.insert(msg);
        return msg;
    }

    private Integer getNextMessageOrder(Long sessionId) {
        AiChatMessage last = aiChatMessageMapper.selectOne(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 1"));
        return last != null && last.getMessageOrder() != null ? last.getMessageOrder() + 1 : 1;
    }

    private static String buildDefaultFlowUser(String username, String userKey, Long sessionId) {
        String name = StrUtil.isNotBlank(username) ? username : userKey;
        if (StrUtil.isNotBlank(name) && sessionId != null) {
            return name + "_" + sessionId;
        }
        return StrUtil.isNotBlank(name) ? name : "default";
    }

    private static Map<String, String> event(String eventType, String data) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("eventType", eventType);
        m.put("data", data);
        return m;
    }
}
