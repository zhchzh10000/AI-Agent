package com.wanji.know.agent.workbench;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.DateUtils;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiAgentArtifact;
import com.wanji.know.domain.AiAgentRun;
import com.wanji.know.domain.AiAgentRunStep;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.workbench.WorkbenchRunAuditQuery;
import com.wanji.know.mapper.AiAgentArtifactMapper;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiAgentRunMapper;
import com.wanji.know.mapper.AiAgentRunStepMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 管理端运行审计查询。
 */
@Service
@RequiredArgsConstructor
public class WorkbenchAuditQueryService {

    private static final int CONTENT_PREVIEW_MAX = 5000;

    private final AiAgentRunMapper runMapper;

    private final AiAgentRunStepMapper stepMapper;

    private final AiChatSessionMapper sessionMapper;

    private final AiChatMessageMapper messageMapper;

    private final AiAgentMapper agentMapper;

    private final AiAgentArtifactMapper artifactMapper;

    public List<AiAgentRun> list(WorkbenchRunAuditQuery query) {
        LambdaQueryWrapper<AiAgentRun> wrapper = new LambdaQueryWrapper<>();
        if (query != null) {
            if (StrUtil.isNotBlank(query.getRunId())) {
                wrapper.like(AiAgentRun::getRunId, query.getRunId().trim());
            }
            if (query.getSessionId() != null) {
                wrapper.eq(AiAgentRun::getSessionId, query.getSessionId());
            }
            if (StrUtil.isNotBlank(query.getUserKey())) {
                wrapper.eq(AiAgentRun::getUserKey, query.getUserKey().trim());
            }
            if (query.getAgentId() != null) {
                wrapper.eq(AiAgentRun::getAgentId, query.getAgentId());
            }
            if (StrUtil.isNotBlank(query.getStatus())) {
                wrapper.eq(AiAgentRun::getStatus, query.getStatus().trim());
            }
            Date begin = DateUtils.parseDate(query.getBeginTime());
            if (begin != null) {
                wrapper.ge(AiAgentRun::getCreateTime, begin);
            }
            Date end = DateUtils.parseDate(query.getEndTime() == null ? null : query.getEndTime() + " 23:59:59");
            if (end != null) {
                wrapper.le(AiAgentRun::getCreateTime, end);
            }
        }
        wrapper.orderByDesc(AiAgentRun::getId);
        List<AiAgentRun> runs = runMapper.selectList(wrapper);
        enrich(runs);
        return runs;
    }

    public AiAgentRun detail(String runId) {
        if (StrUtil.isBlank(runId)) {
            throw new ServiceException("runId 不能为空");
        }
        AiAgentRun run = runMapper.selectOne(new LambdaQueryWrapper<AiAgentRun>()
            .eq(AiAgentRun::getRunId, runId)
            .last("LIMIT 1"));
        if (run == null) {
            throw new ServiceException("运行记录不存在或已过保留期");
        }
        List<AiAgentRunStep> steps = stepMapper.selectList(new LambdaQueryWrapper<AiAgentRunStep>()
            .eq(AiAgentRunStep::getRunId, runId)
            .orderByAsc(AiAgentRunStep::getSeq));
        run.setSteps(steps);
        enrich(List.of(run));
        if (run.getMessageId() != null) {
            AiChatMessage message = messageMapper.selectById(run.getMessageId());
            if (message != null) {
                run.setAssistantContentPreview(preview(message.getContent()));
            }
        }
        return run;
    }

    /** 审计：按会话查询产物索引。 */
    public List<AiAgentArtifact> artifacts(Long sessionId) {
        if (sessionId == null) {
            return List.of();
        }
        return artifactMapper.selectList(new LambdaQueryWrapper<AiAgentArtifact>()
            .eq(AiAgentArtifact::getSessionId, sessionId)
            .orderByAsc(AiAgentArtifact::getId));
    }

    private void enrich(List<AiAgentRun> runs) {
        if (runs == null || runs.isEmpty()) {
            return;
        }
        Set<Long> sessionIds = new HashSet<>();
        Set<Long> agentIds = new HashSet<>();
        for (AiAgentRun run : runs) {
            if (run.getSessionId() != null) {
                sessionIds.add(run.getSessionId());
            }
            if (run.getAgentId() != null) {
                agentIds.add(run.getAgentId());
            }
        }
        Map<Long, String> sessionTitles = new HashMap<>();
        if (!sessionIds.isEmpty()) {
            for (AiChatSession session : sessionMapper.selectBatchIds(sessionIds)) {
                sessionTitles.put(session.getId(), session.getTitle());
            }
        }
        Map<Long, String> agentNames = new HashMap<>();
        if (!agentIds.isEmpty()) {
            for (AiAgent agent : agentMapper.selectBatchIds(agentIds)) {
                agentNames.put(agent.getId(), agent.getName());
            }
        }
        for (AiAgentRun run : runs) {
            run.setSessionTitle(sessionTitles.get(run.getSessionId()));
            run.setAgentName(agentNames.get(run.getAgentId()));
        }
    }

    private static String preview(String content) {
        if (content == null) {
            return null;
        }
        if (content.length() <= CONTENT_PREVIEW_MAX) {
            return content;
        }
        return content.substring(0, CONTENT_PREVIEW_MAX) + "...（预览已截断）";
    }
}
