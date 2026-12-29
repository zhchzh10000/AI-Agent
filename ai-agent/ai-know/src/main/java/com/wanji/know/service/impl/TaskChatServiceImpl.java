package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.chat.image.ChatImageTurnPreparer;
import com.wanji.know.chat.image.PreparedTurn;
import com.wanji.know.chat.ChatTurnAdmissionService;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiChatTask;
import com.wanji.know.dto.request.TaskChatRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiChatTaskMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.ITaskChatService;
import com.wanji.know.task.TaskOrchestrator;
import com.wanji.know.task.TaskPlanner;
import com.wanji.know.task.TaskStep;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 任务模式聊天服务实现。
 *
 * <p>单次「工作任务模式」执行：会话归属 → 任务规划 → 逐步入库 → 交给 {@link TaskOrchestrator}
 * 流式汇总；全程在单个 SSE 请求内完成（K8s 多实例无粘性，状态落 {@code ai_chat_task}）。
 * 路由/消息落库沿用 {@link FlowModelServiceImpl} / {@link SkillStreamServiceImpl} 同款模板。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TaskChatServiceImpl implements ITaskChatService {

    private final AiAgentMapper aiAgentMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiChatTaskMapper aiChatTaskMapper;
    private final com.wanji.know.service.support.ChatMessagePersistService chatMessagePersistService;
    private final TaskPlanner taskPlanner;
    private final TaskOrchestrator taskOrchestrator;
    private final ModelManager modelManager;
    private final ChatModelCapabilityResolver capabilityResolver;
    private final ChatImageTurnPreparer chatImageTurnPreparer;
    private final ChatTurnAdmissionService chatTurnAdmissionService;

    @Override
    public Flux<Map<String, String>> streamTaskChat(TaskChatRequest req, String username) {
        if (req == null || StrUtil.isBlank(req.getMessage())) {
            return Flux.error(new ServiceException("message 不能为空"));
        }
        String userMessage = req.getMessage().trim();
        String userKey = StrUtil.isNotBlank(req.getExternalUserKey()) ? req.getExternalUserKey()
                : (StrUtil.isNotBlank(username) ? username : "default");

        // 定时轮次走专用路径：start 先于规划、阶段事件实时、分阶段超时
        if (Boolean.TRUE.equals(req.getScheduledRound())) {
            return streamScheduledTaskChat(req, userMessage, userKey);
        }

        return Flux.defer(() -> {
            AiAgent agent = resolveAgent(req.getUniqueKey());
            AiChatSession session = resolveOrCreateSession(req, userKey, agent);
            // 任务会话准入：定时轮次排除自身运行，普通聊天与定时运行双向互斥
            if (Boolean.TRUE.equals(req.getScheduledRound())
                    || ChatSource.SCHEDULE.getCode().equals(session.getSource())) {
                chatTurnAdmissionService.admit(req, session);
            }
            // 写用户消息前解析模型能力并准备当前轮图片；失败不留下脏消息
            ChatModelCapability capability = capabilityResolver.resolveForSession(
                    session.getId(), req.getAiModelId());
            req.setAiModelId(capability.modelId());
            PreparedTurn prepared = chatImageTurnPreparer.prepareNew(
                    session, req.getAttachmentIds(), capability);
            AiChatMessage userMsg = persistUserMessage(session, userMessage,
                    req.getSelectedKnowledgeIds(), req.getAttachmentIds(), userKey);

            int stepMax = req.getStepMax() != null ? req.getStepMax() : 4;
            boolean kbEnabled = !Boolean.FALSE.equals(req.getEnableKnowledge())
                    && CollUtil.isNotEmpty(req.getSelectedKnowledgeIds());
            boolean hasDocumentAttachments = !prepared.documentAttachmentIds().isEmpty();
            boolean hasCurrentTurnImages = prepared.hasImages();
            // 联网检索可用性：模型管理中无已开启的 web_search 模型时为 false。
            // 传给规划器，避免规划出必然空跑的 web_search 步骤（曾导致整轮无参考资料、句末溯源不生效）。
            boolean scheduledRound = Boolean.TRUE.equals(req.getScheduledRound());
            boolean webEnabled = !scheduledRound && modelManager.getWebSearchService() != null;
            List<TaskStep> plan = taskPlanner.plan(userMessage, req.getAiModelId(), stepMax, kbEnabled,
                    hasDocumentAttachments, hasCurrentTurnImages, webEnabled);

            AiChatTask task = createTaskRow(agent, session, userKey, plan, userMsg);
            log.info("[TaskChat] 任务发起 session={} agentId={} stepMax={} kbEnabled={} webEnabled={} steps={}",
                    session.getId(), agent.getId(), stepMax, kbEnabled, webEnabled, plan.size());

            return taskOrchestrator.run(agent, session, userMessage, req, userKey, plan, task,
                    userMsg.getId(), prepared);
        }).subscribeOn(Schedulers.boundedElastic());
    }

    /**
     * 定时轮次专用路径：先创建用户消息与 ai_chat_task，立即发 start，再规划/执行。
     *
     * <p>普通手动聊天仍走原路径，避免事件时序改造影响公共聊天页。</p>
     */
    private Flux<Map<String, String>> streamScheduledTaskChat(TaskChatRequest req,
                                                             String userMessage, String userKey) {
        return Flux.defer(() -> {
            AiAgent agent = resolveAgent(req.getUniqueKey());
            AiChatSession session = resolveOrCreateSession(req, userKey, agent);
            chatTurnAdmissionService.admit(req, session);

            ChatModelCapability capability = capabilityResolver.resolveForSession(
                    session.getId(), req.getAiModelId());
            req.setAiModelId(capability.modelId());
            PreparedTurn prepared = chatImageTurnPreparer.prepareNew(
                    session, req.getAttachmentIds(), capability);
            AiChatMessage userMsg = persistUserMessage(session, userMessage,
                    req.getSelectedKnowledgeIds(), req.getAttachmentIds(), userKey);

            // 先创建任务行（计划暂空），start 到达后 Runner 可立即绑定 chat_task_id
            AiChatTask task = createTaskRow(agent, session, userKey, List.of(), userMsg);

            int stepMax = req.getStepMax() != null ? req.getStepMax() : 4;
            boolean kbEnabled = !Boolean.FALSE.equals(req.getEnableKnowledge())
                    && CollUtil.isNotEmpty(req.getSelectedKnowledgeIds());
            boolean hasDocumentAttachments = !prepared.documentAttachmentIds().isEmpty();
            boolean hasCurrentTurnImages = prepared.hasImages();
            int plannerTimeout = req.getPlannerTimeoutSeconds() != null
                    ? req.getPlannerTimeoutSeconds() : 90;

            Map<String, String> startEvent = Map.of(
                    "eventType", "start",
                    "data", JSONUtil.toJsonStr(Map.of(
                            "taskId", task.getId(),
                            "messageId", userMsg.getId(),
                            "sessionId", session.getId())));

            return Flux.concat(
                    Flux.just(startEvent),
                    Mono.fromCallable(() -> taskPlanner.plan(userMessage, req.getAiModelId(), stepMax,
                                    kbEnabled, hasDocumentAttachments, hasCurrentTurnImages, false))
                            .subscribeOn(Schedulers.boundedElastic())
                            .timeout(Duration.ofSeconds(plannerTimeout))
                            .flatMapMany(plan -> {
                                updateTaskPlan(task.getId(), plan);
                                log.info("[TaskChat] 定时任务发起 session={} agentId={} stepMax={} kbEnabled={} steps={}",
                                        session.getId(), agent.getId(), stepMax, kbEnabled, plan.size());
                                return taskOrchestrator.runScheduled(agent, session, req, plan,
                                        task, userMsg.getId(), prepared);
                            }));
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private void updateTaskPlan(Long taskId, List<TaskStep> plan) {
        AiChatTask update = new AiChatTask();
        update.setId(taskId);
        update.setPlanJson(JSONUtil.toJsonStr(plan));
        aiChatTaskMapper.updateById(update);
    }

    private AiAgent resolveAgent(String uniqueKey) {
        if (StrUtil.isBlank(uniqueKey)) {
            throw new ServiceException("uniqueKey 不能为空");
        }
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey));
        if (CollUtil.isEmpty(agents)) {
            throw new ServiceException("智能体不存在");
        }
        return agents.get(0);
    }

    private AiChatSession resolveOrCreateSession(TaskChatRequest req, String userKey, AiAgent agent) {
        if (req.getSessionId() != null) {
            AiChatSession session = aiChatSessionMapper.selectById(req.getSessionId());
            if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)
                    || !agent.getId().equals(session.getAgentId())
                    || (StrUtil.isNotBlank(session.getUserKey())
                        && !"default".equals(session.getUserKey())
                        && !userKey.equals(session.getUserKey()))) {
                throw new ServiceException("会话不存在或无权访问");
            }
            return session;
        }
        String title = StrUtil.isNotBlank(req.getMessage())
                ? req.getMessage().substring(0, Math.min(50, req.getMessage().length()))
                : "任务模式";
        AiChatSession session = new AiChatSession();
        session.setAgentId(agent.getId());
        session.setTitle(title);
        session.setSessionKey(IdUtil.fastSimpleUUID());
        session.setUserKey(userKey);
        aiChatSessionMapper.insert(session);
        return session;
    }

    private AiChatMessage persistUserMessage(AiChatSession session, String message,
                                             List<Long> selectedKnowledgeIds, List<Long> attachmentIds,
                                             String userKey) {
        AiChatMessage msg = new AiChatMessage();
        msg.setSessionId(session.getId());
        msg.setRole("user");
        msg.setContent(message);
        msg.setMessageOrder(getNextMessageOrder(session.getId()));
        if (CollUtil.isNotEmpty(selectedKnowledgeIds)) {
            msg.setSelectedKnowledgeIds(String.join(",",
                    selectedKnowledgeIds.stream().map(String::valueOf).toList()));
        }
        msg.setCreateTime(new Date());
        // 消息插入与附件严格认领同事务；认领失败时消息一并回滚
        chatMessagePersistService.insertAndClaim(msg, attachmentIds, userKey);
        // 提问自动「置顶」：刷新该会话最后活跃时间，列表按 is_top DESC, update_time DESC 排序，
        // 让刚提问的会话跳到最前（手动置顶的仍在其上）。
        AiChatSession touch = new AiChatSession();
        touch.setId(session.getId());
        touch.setUpdateTime(new Date());
        aiChatSessionMapper.updateById(touch);
        session.setUpdateTime(touch.getUpdateTime());
        return msg;
    }

    private AiChatTask createTaskRow(AiAgent agent, AiChatSession session, String userKey,
                                     List<TaskStep> plan, AiChatMessage userMsg) {
        AiChatTask task = new AiChatTask();
        task.setAgentId(agent.getId());
        task.setSessionId(session.getId());
        task.setUserKey(userKey);
        task.setStatus("running");
        task.setPlanJson(JSONUtil.toJsonStr(plan));
        task.setStepIndex(0);
        task.setStepResultsJson("[]");
        // 便于断连重连定位最近一次执行；事件 messageId 仍走 userMsg.getId()。
        task.setMessageId(userMsg.getId());
        aiChatTaskMapper.insert(task);
        return task;
    }

    private Integer getNextMessageOrder(Long sessionId) {
        AiChatMessage last = aiChatMessageMapper.selectOne(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 1"));
        return last != null && last.getMessageOrder() != null ? last.getMessageOrder() + 1 : 1;
    }
}
