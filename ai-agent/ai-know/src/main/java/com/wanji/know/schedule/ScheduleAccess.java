package com.wanji.know.schedule;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.agent.workbench.WorkbenchSkillService;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.response.AiModelChatSummaryVo;
import com.wanji.know.dto.response.ChatKnowledgeBaseResponse;
import com.wanji.know.dto.response.ScheduleOptionsResponse;
import com.wanji.know.dto.workbench.WorkbenchSkillView;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IAiModelService;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.service.support.AccessibleKnowledgeResolver;
import com.wanji.know.util.AgentKnowledgeIdResolver;
import com.wanji.know.util.ChatKnowledgeBaseListBuilder;
import com.wanji.system.service.ISysDeptService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 定时任务访问与选项校验。
 *
 * <p>权限口径与聊天页一致：智能体已发布或本人创建、部门树可见、非通用智能体；
 * 后台执行时同样调用本类，因此部门校验采用 fail-closed（异常即拒绝）。</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScheduleAccess {

    private static final String AGENT_STATUS_OPEN = "open";

    private final AiAgentMapper aiAgentMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final IAiModelService aiModelService;
    private final ISysDeptService deptService;
    private final ScheduleProperties props;
    private final WorkbenchProperties workbenchProperties;
    private final WorkbenchSkillService workbenchSkillService;
    private final IGeneralAgentConfigService generalAgentConfigService;
    private final AccessibleKnowledgeResolver accessibleKnowledgeResolver;

    /**
     * 表单选项：当前用户可见智能体 + 已启用对话模型。
     */
    public ScheduleOptionsResponse options() {
        String username = SecurityUtils.getUsername();

        List<AiAgent> candidates = aiAgentMapper.selectList(new LambdaQueryWrapper<AiAgent>()
                .and(w -> w.isNull(AiAgent::getAgentType).or().ne(AiAgent::getAgentType, AgentType.GENERAL))
                .isNotNull(AiAgent::getUniqueKey)
                .ne(AiAgent::getUniqueKey, "")
                .and(w -> w.eq(AiAgent::getStatus, AGENT_STATUS_OPEN)
                        .or()
                        .eq(AiAgent::getCreateBy, StrUtil.nullToEmpty(username)))
                .orderByDesc(AiAgent::getUpdateTime));

        List<AiAgent> visible = candidates.stream()
                .filter(this::isAgentDeptAllowed)
                .toList();

        ScheduleOptionsResponse response = new ScheduleOptionsResponse();
        response.setMaxTotal(props.getMaxTasksPerUser());
        response.setMaxEnabled(props.getMaxEnabledPerUser());
        response.setMaxWorkEnabled(props.getMaxWorkEnabledPerUser());
        response.setModels(loadModelOptions());
        fillWorkbenchOptions(response, username);
        fillGeneralOptions(response, username);

        if (visible.isEmpty()) {
            return response;
        }

        // 一次性解析所有智能体的叶子库 ID，再批量取名称，避免逐智能体 N+1
        Map<Long, List<Long>> agentLeafIds = new HashMap<>();
        Set<Long> allLeafIds = new HashSet<>();
        for (AiAgent agent : visible) {
            List<Long> leafIds = AgentKnowledgeIdResolver.resolveRetrievalLeafIds(aiKnowledgeMapper, agent);
            agentLeafIds.put(agent.getId(), leafIds);
            allLeafIds.addAll(leafIds);
        }
        Map<Long, String> libraryNames = new HashMap<>();
        if (!allLeafIds.isEmpty()) {
            List<ChatKnowledgeBaseResponse> libraries = ChatKnowledgeBaseListBuilder.build(
                    aiKnowledgeMapper, new ArrayList<>(allLeafIds));
            for (ChatKnowledgeBaseResponse library : libraries) {
                if (library != null && library.getId() != null
                        && Integer.valueOf(2).equals(library.getLevel())) {
                    libraryNames.put(library.getId(), library.getName());
                }
            }
        }

        for (AiAgent agent : visible) {
            ScheduleOptionsResponse.AgentOption option = new ScheduleOptionsResponse.AgentOption();
            option.setId(agent.getId());
            option.setName(agent.getName());
            option.setUniqueKey(agent.getUniqueKey());
            option.setStage(agent.getStage());
            for (Long leafId : agentLeafIds.getOrDefault(agent.getId(), List.of())) {
                String name = libraryNames.get(leafId);
                if (name == null) {
                    continue;
                }
                ScheduleOptionsResponse.LibraryOption library = new ScheduleOptionsResponse.LibraryOption();
                library.setId(leafId);
                library.setName(name);
                option.getLibraries().add(library);
            }
            response.getAgents().add(option);
        }
        return response;
    }

    /**
     * 填充工作模式能力标志：开关同时开启且用户具备工作台权限时可用。
     */
    private void fillWorkbenchOptions(ScheduleOptionsResponse response, String username) {
        boolean enabled = props.isWorkEnabled() && workbenchProperties.isEnabled();
        boolean canUse = enabled && hasWorkbenchPermission();
        response.setWorkbenchEnabled(enabled);
        response.setCanUseWorkbench(canUse);
        if (!canUse) {
            return;
        }
        try {
            long count = workbenchSkillService.listSkills(username).stream()
                    .filter(WorkbenchSkillView::isEnabled)
                    .count();
            response.setEnabledWorkSkillCount((int) count);
        } catch (Exception e) {
            log.warn("[Schedule] 工作技能数量统计失败 user={} err={}", username, e.getMessage());
        }
    }

    private boolean hasWorkbenchPermission() {
        return hasPermission("know:workbench:use");
    }

    private boolean hasPermission(String permission) {
        LoginUser loginUser;
        try {
            loginUser = SecurityUtils.getLoginUser();
        } catch (ServiceException e) {
            return false;
        }
        if (loginUser == null || loginUser.getPermissions() == null) {
            return false;
        }
        return SecurityUtils.hasPermi(loginUser.getPermissions(), permission);
    }

    /**
     * 填充通用智能体选项：仅工作模式、全部可访问知识库。
     */
    private void fillGeneralOptions(ScheduleOptionsResponse response, String username) {
        boolean scheduleEnabled = false;
        try {
            scheduleEnabled = generalAgentConfigService.isScheduleEnabled();
        } catch (Exception e) {
            log.warn("[Schedule] 通用定时开关读取失败: {}", e.getMessage());
        }
        response.setGeneralScheduleEnabled(scheduleEnabled);
        if (!scheduleEnabled) {
            return;
        }

        AiAgent generalAgent;
        try {
            generalAgent = generalAgentConfigService.getGeneralAgent();
        } catch (Exception e) {
            log.warn("[Schedule] 通用智能体加载失败: {}", e.getMessage());
            return;
        }

        ScheduleOptionsResponse.GeneralAgentOption option =
                new ScheduleOptionsResponse.GeneralAgentOption();
        option.setId(generalAgent.getId());
        option.setName(generalAgent.getName());
        option.setUniqueKey(generalAgent.getUniqueKey());

        boolean enabled = generalAgentConfigService.isEnabled();
        boolean workAvailable = enabled
                && generalAgentConfigService.isWorkModeEnabled()
                && workbenchProperties.isEnabled();
        option.setEnabled(enabled);
        option.setWorkAvailable(workAvailable);
        option.setCanUseGeneralWork(workAvailable && hasPermission("know:general:work"));

        int accessibleCount = 0;
        try {
            Long userId = SecurityUtils.getUserId();
            if (userId != null) {
                accessibleCount = accessibleKnowledgeResolver.resolveLeafIds(userId).size();
            }
        } catch (Exception e) {
            log.warn("[Schedule] 通用知识库数量统计失败 user={} err={}", username, e.getMessage());
        }
        int hardLimit = generalAgentConfigService.getAccessibleKbHardLimit();
        option.setAccessibleKbCount(accessibleCount);
        option.setAccessibleKbHardLimit(hardLimit);
        option.setKnowledgeScopeOk(accessibleCount <= hardLimit);

        if (option.isCanUseGeneralWork()) {
            try {
                option.setEnabledWorkSkillCount(
                        workbenchSkillService.resolveGeneralWorkSkills(username, null).size());
            } catch (Exception e) {
                log.warn("[Schedule] 通用工作技能数量统计失败 user={} err={}", username, e.getMessage());
            }
        }
        response.setGeneralAgent(option);
    }

    /**
     * 校验智能体可用于定时任务，并返回实体。
     */
    public AiAgent requireUsableAgent(Long agentId) {
        return requireUsableAgent(agentId, currentActor());
    }

    /**
     * 校验智能体可用于定时任务（显式身份，供工作台异步线程使用）。
     */
    public AiAgent requireUsableAgent(Long agentId, ScheduleActor actor) {
        if (actor == null) {
            throw new ServiceException("缺少登录身份，无法执行该操作");
        }
        if (agentId == null) {
            throw new ServiceException("请选择智能体");
        }
        AiAgent agent = aiAgentMapper.selectById(agentId);
        if (agent == null) {
            throw new ServiceException("智能体不存在");
        }
        if (StrUtil.isBlank(agent.getUniqueKey())) {
            throw new ServiceException("智能体未配置唯一标识");
        }
        if (AgentType.GENERAL.equals(agent.getAgentType())) {
            if (!generalAgentConfigService.isScheduleEnabled()) {
                throw new ServiceException("通用智能体定时任务未开放");
            }
            AiAgent generalAgent;
            try {
                generalAgent = generalAgentConfigService.getGeneralAgent();
            } catch (Exception e) {
                throw new ServiceException("通用智能体不可用：" + e.getMessage());
            }
            if (!agentId.equals(generalAgent.getId())) {
                throw new ServiceException("通用智能体不存在");
            }
            if (!generalAgentConfigService.isEnabled()) {
                throw new ServiceException("通用智能体已停用");
            }
            return agent;
        }
        String username = StrUtil.nullToEmpty(actor.username());
        if (!AGENT_STATUS_OPEN.equals(agent.getStatus())
                && !username.equals(StrUtil.nullToEmpty(agent.getCreateBy()))) {
            throw new ServiceException("智能体未发布，不能创建定时任务");
        }
        if (!isAgentDeptAllowed(agent, actor)) {
            throw new ServiceException("没有权限：仅智能体所属部门可访问");
        }
        return agent;
    }

    /**
     * 校验指定模型可用；未指定时要求系统至少有一个已启用对话模型。
     */
    public void requireEnabledModel(Long modelId) {
        List<AiModelChatSummaryVo> models = aiModelService.listEnabledChatSummaries();
        if (models == null || models.isEmpty()) {
            throw new ServiceException("未配置可用的对话模型");
        }
        if (modelId != null && models.stream().noneMatch(model -> modelId.equals(model.getId()))) {
            throw new ServiceException("所选模型未启用或不存在");
        }
    }

    /**
     * 智能体维度的模型校验：通用智能体使用会话快照模型，不接受任务级模型。
     */
    public void requireEnabledModelForAgent(Long modelId, AiAgent agent) {
        if (agent != null && AgentType.GENERAL.equals(agent.getAgentType())) {
            if (modelId != null) {
                throw new ServiceException("通用智能体的模型由会话快照决定，不能单独指定");
            }
            return;
        }
        requireEnabledModel(modelId);
    }

    /**
     * 校验执行模式：通用智能体只支持工作模式。
     */
    public void requireModeAvailable(String mode, AiAgent agent) {
        requireModeAvailable(mode, agent, currentActor());
    }

    /**
     * 校验执行模式（显式身份）。
     */
    public void requireModeAvailable(String mode, AiAgent agent, ScheduleActor actor) {
        if (actor == null) {
            throw new ServiceException("缺少登录身份，无法执行该操作");
        }
        if (agent != null && AgentType.GENERAL.equals(agent.getAgentType())) {
            if (!ScheduleMode.WORK.equals(mode)) {
                throw new ServiceException("通用智能体仅支持工作模式定时任务");
            }
            if (!props.isWorkEnabled()) {
                throw new ServiceException("工作模式定时任务未开放");
            }
            if (!workbenchProperties.isEnabled()) {
                throw new ServiceException("工作台未启用");
            }
            if (!generalAgentConfigService.isWorkModeEnabled()) {
                throw new ServiceException("通用智能体工作模式未开放");
            }
            if (!actor.hasPermission("know:general:work")) {
                throw new ServiceException("没有通用工作模式权限");
            }
            return;
        }
        if (ScheduleMode.WORK.equals(mode)) {
            if (!props.isWorkEnabled()) {
                throw new ServiceException("工作模式定时任务未开放");
            }
            if (!workbenchProperties.isEnabled()) {
                throw new ServiceException("工作台未启用");
            }
            if (!actor.hasPermission("know:workbench:use")) {
                throw new ServiceException("没有工作模式权限");
            }
        }
    }

    /**
     * 通用智能体使用全部可访问知识库；超过平台硬上限时拒绝，禁止静默截断。
     */
    public void requireGeneralKnowledgeScope(AiAgent agent) {
        requireGeneralKnowledgeScope(agent, currentActor());
    }

    /**
     * 通用知识库范围校验（显式身份）。
     */
    public void requireGeneralKnowledgeScope(AiAgent agent, ScheduleActor actor) {
        if (agent == null || !AgentType.GENERAL.equals(agent.getAgentType())) {
            return;
        }
        Long userId = actor == null ? null : actor.userId();
        if (userId == null) {
            throw new ServiceException("请先登录");
        }
        int count = accessibleKnowledgeResolver.resolveLeafIds(userId).size();
        int hardLimit = generalAgentConfigService.getAccessibleKbHardLimit();
        if (count > hardLimit) {
            throw new ServiceException("当前可访问知识库 " + count + " 个，超过平台上限 "
                    + hardLimit + " 个，无法创建使用全部知识库的定时任务；请联系管理员调整范围或上限");
        }
    }

    /**
     * 校验固定会话归属：存在、未删除、智能体一致、用户一致。
     */
    public AiChatSession requireOwnedSession(Long sessionId, Long agentId, String userKey) {
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
            throw new ServiceException("会话不存在或已删除，请复制任务重新创建");
        }
        if (agentId == null || !agentId.equals(session.getAgentId())) {
            throw new ServiceException("会话与智能体不匹配");
        }
        String sessionUserKey = StrUtil.nullToEmpty(session.getUserKey());
        if (StrUtil.isNotBlank(sessionUserKey)
                && !"default".equals(sessionUserKey)
                && !sessionUserKey.equals(StrUtil.nullToEmpty(userKey))) {
            throw new ServiceException("会话与用户不匹配");
        }
        return session;
    }

    private List<ScheduleOptionsResponse.ModelOption> loadModelOptions() {
        List<AiModelChatSummaryVo> models = aiModelService.listEnabledChatSummaries();
        if (models == null || models.isEmpty()) {
            return List.of();
        }
        List<ScheduleOptionsResponse.ModelOption> options = new ArrayList<>();
        for (AiModelChatSummaryVo model : models) {
            ScheduleOptionsResponse.ModelOption option = new ScheduleOptionsResponse.ModelOption();
            option.setId(model.getId());
            String provider = StrUtil.trimToEmpty(model.getProviderName());
            String name = StrUtil.blankToDefault(model.getModelName(), "未命名模型");
            option.setName(provider.isEmpty() ? name : provider + " · " + name);
            options.add(option);
        }
        return options;
    }

    /**
     * 部门树校验：管理员、未绑定部门的智能体放行；异常时 fail-closed。
     */
    private boolean isAgentDeptAllowed(AiAgent agent) {
        return isAgentDeptAllowed(agent, currentActor());
    }

    private boolean isAgentDeptAllowed(AiAgent agent, ScheduleActor actor) {
        try {
            if (actor != null && actor.admin()) {
                return true;
            }
            if (agent.getDeptId() == null) {
                return true;
            }
            Long userDeptId = actor == null ? null : actor.deptId();
            if (userDeptId == null) {
                return false;
            }
            List<Long> allowed = deptService.getDeptAndChildrenIds(agent.getDeptId());
            return allowed != null && allowed.contains(userDeptId);
        } catch (Exception e) {
            log.warn("[ScheduleAccess] 部门校验失败，按拒绝处理 agentId={} err={}",
                    agent.getId(), e.getMessage());
            return false;
        }
    }

    private ScheduleActor currentActor() {
        return ScheduleActor.from(SecurityUtils.getLoginUser());
    }
}
