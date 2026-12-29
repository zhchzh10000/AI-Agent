package com.wanji.know.schedule;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.agent.workbench.WorkbenchSessionService;
import com.wanji.know.agent.workbench.WorkbenchSkillService;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiScheduledTask;
import com.wanji.know.domain.AiScheduledTaskProposal;
import com.wanji.know.dto.response.ScheduleProposalConfirmResponse;
import com.wanji.know.dto.response.ScheduleProposalListResponse;
import com.wanji.know.dto.response.ScheduleProposalResponse;
import com.wanji.know.dto.workbench.WorkbenchSkillView;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskProposalMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作模式定时任务草案应用服务。
 *
 * <p>模型只能通过 {@link #propose} 生成 pending 草案；真正创建任务只能由本人在卡片点击确认后
 * 调用 {@link #confirm}。确认、取消与清理的事务边界在 {@link ScheduleProposalStore}；
 * 固定锁顺序为 <b>草案行 → sys_user 行 → 新会话/任务插入</b>。</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScheduleProposalService {

    private final AiScheduledTaskProposalMapper proposalMapper;
    private final AiScheduledTaskMapper taskMapper;
    private final AiAgentMapper agentMapper;
    private final AiChatSessionMapper sessionMapper;
    private final ScheduleAccess access;
    private final ScheduleQuotaService quotaService;
    private final ScheduleProposalStore store;
    private final ScheduleProperties props;
    private final WorkbenchProperties workbenchProperties;
    private final WorkbenchSkillService skillService;

    /**
     * 工作台工具注入前的资格判定：开关、权限、会话归属、智能体可创建。
     * 任一不满足返回 false，不抛出异常。
     */
    public boolean canPropose(ScheduleActor actor, AiChatSession session, AiAgent agent) {
        if (actor == null || actor.userId() == null || StrUtil.isBlank(actor.username())) {
            return false;
        }
        if (session == null || agent == null) {
            return false;
        }
        if (session.getDeleted() != null && session.getDeleted() > 0) {
            return false;
        }
        if (!actor.username().equals(StrUtil.nullToEmpty(session.getUserKey()))) {
            return false;
        }
        if (!props.isWorkEnabled() || !props.isNlCreateEnabled()) {
            return false;
        }
        if (!workbenchProperties.isEnabled()) {
            return false;
        }
        if (!actor.hasPermission("know:agent:list")) {
            return false;
        }
        try {
            AiAgent usable = access.requireUsableAgent(agent.getId(), actor);
            access.requireModeAvailable(ScheduleMode.WORK, usable, actor);
            access.requireEnabledModelForAgent(null, usable);
            access.requireGeneralKnowledgeScope(usable, actor);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 生成 pending 草案。工具调用路径必须传入交互式来源标记；Runner 等非交互来源直接拒绝。
     */
    public ScheduleProposalResponse propose(ScheduleActor actor, boolean interactive,
                                            Long sessionId, Long agentId, Long messageId,
                                            ScheduleSpec input, String runId) {
        if (actor == null || actor.userId() == null || StrUtil.isBlank(actor.username())) {
            throw new ServiceException("缺少登录身份，无法生成定时任务草案");
        }
        if (!interactive) {
            throw new ServiceException("仅交互式工作会话允许生成定时任务草案");
        }
        requireNlEnabled();
        if (sessionId == null || agentId == null || messageId == null) {
            throw new ServiceException("缺少会话或消息上下文，无法生成定时任务草案");
        }
        if (input == null) {
            throw new ServiceException("任务配置不能为空");
        }

        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
            throw new ServiceException("会话不存在或已删除");
        }
        if (!WorkbenchSessionService.SOURCE.equals(session.getSource())) {
            throw new ServiceException("仅工作模式会话允许生成定时任务草案");
        }
        if (!actor.username().equals(StrUtil.nullToEmpty(session.getUserKey()))) {
            throw new ServiceException("只能在本人会话中生成定时任务草案");
        }
        if (session.getAgentId() == null || !session.getAgentId().equals(agentId)) {
            throw new ServiceException("会话与智能体不匹配");
        }

        AiAgent agent = access.requireUsableAgent(agentId, actor);
        access.requireModeAvailable(ScheduleMode.WORK, agent, actor);
        access.requireEnabledModelForAgent(null, agent);
        access.requireGeneralKnowledgeScope(agent, actor);

        // 固定字段由服务端写入，忽略模型/调用方传入值
        input.setMode(ScheduleMode.WORK);
        input.setAgentId(agentId);
        input.setModelId(null);

        // 原始入参缺少周期/时间时要求追问，禁止使用 normalize 的 daily/09:00 默认值
        if (StrUtil.isBlank(input.getFrequency())) {
            throw new ServiceException("请补充执行周期，例如每天、每周或每月");
        }
        if (StrUtil.isBlank(input.getTime())) {
            throw new ServiceException("请补充执行时间，例如 09:00");
        }
        if (StrUtil.isBlank(input.getPrompt())) {
            throw new ServiceException("任务内容不能为空");
        }
        if (StrUtil.isBlank(input.getTitle())) {
            input.setTitle(StrUtil.sub(StrUtil.trim(input.getPrompt()), 0, 64));
        }

        LocalDateTime now = now();
        ZoneId zone = zone();
        try {
            input.normalize();
            input.validate(now, zone);
        } catch (IllegalArgumentException e) {
            throw new ServiceException(e.getMessage());
        }
        LocalDateTime next = input.nextRunAfter(now, zone);
        if (next == null) {
            throw new ServiceException("单次执行时间必须晚于当前时间");
        }

        quotaService.checkWithoutLock(actor.userId(), true, true, true);

        AiScheduledTaskProposal saved;
        try {
            saved = store.createPending(actor.userId(), actor.username(), agentId,
                    sessionId, messageId, input, now);
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("[ScheduleProposal] 创建草案失败 runId={} sessionId={} err={}",
                    runId, sessionId, e.getMessage(), e);
            throw new ServiceException("生成定时任务草案失败，请稍后重试");
        }

        boolean general = AgentType.GENERAL.equals(agent.getAgentType());
        int skillCount = countEnabledWorkSkills(actor.username(), general);
        return toResponse(saved, input, agent.getName(), general,
                ScheduleTimeUtils.formatMinute(next), null, skillCount);
    }

    /**
     * 确认草案并创建任务：复用 {@code ScheduleServiceImpl.create} 全量校验与配额加锁。
     */
    public ScheduleProposalConfirmResponse confirm(Long proposalId, Long userId, String username) {
        requireNlEnabled();
        LocalDateTime now = now();
        ScheduleProposalStore.ConfirmTxResult result =
                store.confirmAndCreate(proposalId, userId, username, now);
        if (result.outcome() == ScheduleProposalStore.ConfirmOutcome.EXPIRED) {
            throw new ServiceException("草案已过期，请重新提出");
        }
        if (result.outcome() == ScheduleProposalStore.ConfirmOutcome.CANCELLED) {
            throw new ServiceException("草案已取消");
        }
        return buildConfirmResponse(proposalId, result.taskId());
    }

    /** 取消草案；终态幂等。 */
    public void cancel(Long proposalId, Long userId) {
        ScheduleProposalStore.CancelTxResult result = store.cancel(proposalId, userId, now());
        if (result.outcome() == ScheduleProposalStore.CancelOutcome.EXPIRED) {
            throw new ServiceException("草案已过期");
        }
    }

    /**
     * 按会话倒序游标分页查询当前用户草案；每页 30 条，保留完整 prompt。
     */
    public ScheduleProposalListResponse list(Long userId, String username, Long sessionId, Long beforeId) {
        if (userId == null) {
            throw new ServiceException("请先登录");
        }
        if (sessionId == null) {
            throw new ServiceException("sessionId 不能为空");
        }
        LocalDateTime now = now();
        ZoneId zone = zone();
        proposalMapper.expirePendingBySession(userId, sessionId, toDate(now));

        int pageSize = props.getProposalPageSize();
        List<AiScheduledTaskProposal> rows = proposalMapper.selectPageBySession(
                userId, sessionId, beforeId, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }
        ScheduleProposalListResponse response = new ScheduleProposalListResponse();
        response.setHasMore(hasMore);
        if (hasMore && !rows.isEmpty()) {
            response.setNextBeforeId(rows.get(rows.size() - 1).getId());
        }
        if (rows.isEmpty()) {
            return response;
        }

        // 批量加载智能体与任务，避免逐行查询
        Set<Long> agentIds = new HashSet<>();
        Set<Long> taskIds = new HashSet<>();
        for (AiScheduledTaskProposal row : rows) {
            if (row.getAgentId() != null) {
                agentIds.add(row.getAgentId());
            }
            if (ScheduleProposalState.CONFIRMED.equals(row.getState()) && row.getTaskId() != null) {
                taskIds.add(row.getTaskId());
            }
        }
        Map<Long, AiAgent> agents = new HashMap<>();
        if (!agentIds.isEmpty()) {
            List<AiAgent> list = agentMapper.selectBatchIds(agentIds);
            if (CollUtil.isNotEmpty(list)) {
                for (AiAgent agent : list) {
                    agents.put(agent.getId(), agent);
                }
            }
        }
        Map<Long, AiScheduledTask> tasks = new HashMap<>();
        if (!taskIds.isEmpty()) {
            List<AiScheduledTask> list = taskMapper.selectBatchIds(taskIds);
            if (CollUtil.isNotEmpty(list)) {
                for (AiScheduledTask task : list) {
                    tasks.put(task.getId(), task);
                }
            }
        }

        boolean hasOrdinary = false;
        boolean hasGeneral = false;
        for (AiScheduledTaskProposal row : rows) {
            AiAgent agent = agents.get(row.getAgentId());
            if (agent != null && AgentType.GENERAL.equals(agent.getAgentType())) {
                hasGeneral = true;
            } else {
                hasOrdinary = true;
            }
        }
        int ordinarySkillCount = hasOrdinary ? countEnabledWorkSkills(username, false) : 0;
        int generalSkillCount = hasGeneral ? countEnabledWorkSkills(username, true) : 0;

        for (AiScheduledTaskProposal row : rows) {
            ScheduleSpec spec;
            try {
                spec = ScheduleSpec.fromJson(row.getSpecJson());
                spec.normalize();
            } catch (Exception e) {
                log.warn("[ScheduleProposal] 草案配置损坏，跳过 id={} err={}", row.getId(), e.getMessage());
                continue;
            }
            AiAgent agent = agents.get(row.getAgentId());
            String agentName = agent == null ? null : agent.getName();
            boolean general = agent != null && AgentType.GENERAL.equals(agent.getAgentType());
            int skillCount = general ? generalSkillCount : ordinarySkillCount;

            String nextRun = null;
            String taskState = null;
            if (ScheduleProposalState.CONFIRMED.equals(row.getState())) {
                AiScheduledTask task = row.getTaskId() == null ? null : tasks.get(row.getTaskId());
                if (task == null || ScheduleTaskState.DELETED.equals(task.getState())) {
                    taskState = ScheduleTaskState.DELETED;
                } else {
                    taskState = task.getState();
                    nextRun = ScheduleTimeUtils.formatMinute(
                            ScheduleTimeUtils.toLocalDateTime(task.getNextRun(), zone));
                }
            } else if (ScheduleProposalState.PENDING.equals(row.getState())) {
                nextRun = ScheduleTimeUtils.formatMinute(spec.nextRunAfter(now, zone));
            }
            response.getList().add(toResponse(row, spec, agentName, general, nextRun, taskState, skillCount));
        }
        return response;
    }

    /** 定时清理一次，返回处理条数（过期迁移 + 到期终态删除）。 */
    public int cleanupOnce() {
        LocalDateTime now = now();
        int total = 0;
        int batchSize = props.getProposalCleanupBatchSize();
        for (int i = 0; i < props.getProposalCleanupMaxBatches(); i++) {
            int expired;
            int deleted;
            try {
                expired = store.expireOneBatch(now);
                deleted = store.deleteOneBatch(now);
            } catch (Exception e) {
                log.warn("[ScheduleProposal] 草案清理批次失败: {}", e.getMessage());
                break;
            }
            total += expired + deleted;
            if (expired < batchSize && deleted < batchSize) {
                break;
            }
        }
        if (total > 0) {
            log.info("[ScheduleProposal] 草案清理完成 count={}", total);
        }
        return total;
    }

    private void requireNlEnabled() {
        if (!props.isNlCreateEnabled()) {
            throw new ServiceException("自然语言创建定时任务未开放");
        }
    }

    private ScheduleProposalConfirmResponse buildConfirmResponse(Long proposalId, Long taskId) {
        AiScheduledTaskProposal proposal = proposalMapper.selectById(proposalId);
        AiScheduledTask task = taskMapper.selectById(taskId);
        ScheduleSpec proposalSpec = safeSpec(proposal == null ? null : proposal.getSpecJson());
        ScheduleSpec taskSpec = task == null ? null : safeSpec(task.getSpecJson());

        ScheduleProposalConfirmResponse response = new ScheduleProposalConfirmResponse();
        response.setTaskId(taskId);
        response.setSessionId(task != null ? task.getSessionId()
                : (proposal == null ? null : proposal.getSessionId()));
        response.setTitle(taskSpec != null && StrUtil.isNotBlank(taskSpec.getTitle())
                ? taskSpec.getTitle()
                : (proposalSpec == null ? "" : StrUtil.nullToEmpty(proposalSpec.getTitle())));
        if (task == null || ScheduleTaskState.DELETED.equals(task.getState())) {
            response.setTaskState(ScheduleTaskState.DELETED);
            response.setNextRun(null);
        } else {
            response.setTaskState(task.getState());
            response.setNextRun(ScheduleTimeUtils.formatMinute(
                    ScheduleTimeUtils.toLocalDateTime(task.getNextRun(), zone())));
        }
        return response;
    }

    private ScheduleProposalResponse toResponse(AiScheduledTaskProposal row, ScheduleSpec spec,
                                                String agentName, boolean general, String nextRun,
                                                String taskState, int skillCount) {
        ScheduleProposalResponse response = new ScheduleProposalResponse();
        response.setId(row.getId());
        response.setSessionId(row.getSessionId());
        response.setMessageId(row.getMessageId());
        response.setAgentId(row.getAgentId());
        response.setAgentName(agentName);
        response.setSpec(spec);
        response.setNextRun(nextRun);
        response.setTimezone(zone().getId());
        response.setState(row.getState());
        response.setTaskId(row.getTaskId());
        response.setTaskState(taskState);
        response.setExpireAt(ScheduleTimeUtils.formatSecond(
                ScheduleTimeUtils.toLocalDateTime(row.getExpireAt(), zone())));
        response.setEnabledWorkSkillCount(skillCount);
        response.setGeneralAgent(general);
        response.setPromptWarning(SchedulePromptQuality.warning(spec == null ? null : spec.getPrompt()));
        return response;
    }

    private ScheduleSpec safeSpec(String json) {
        try {
            ScheduleSpec spec = ScheduleSpec.fromJson(json);
            spec.normalize();
            return spec;
        } catch (Exception e) {
            return null;
        }
    }

    private int countEnabledWorkSkills(String username, boolean general) {
        if (StrUtil.isBlank(username)) {
            return 0;
        }
        try {
            if (general) {
                return skillService.resolveGeneralWorkSkills(username, null).size();
            }
            return (int) skillService.listSkills(username).stream()
                    .filter(WorkbenchSkillView::isEnabled)
                    .count();
        } catch (Exception e) {
            log.warn("[ScheduleProposal] 工作技能数量统计失败 user={} general={} err={}",
                    username, general, e.getMessage());
            return 0;
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(zone());
    }

    private ZoneId zone() {
        return props.zoneId();
    }

    private Date toDate(LocalDateTime time) {
        return ScheduleTimeUtils.toDate(time, zone());
    }
}
