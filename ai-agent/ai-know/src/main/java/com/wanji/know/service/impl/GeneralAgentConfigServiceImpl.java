package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.constant.HttpStatus;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchRunRegistry;
import com.wanji.know.constant.AgentScopeMode;
import com.wanji.know.constant.AgentStatus;
import com.wanji.know.constant.AgentType;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.constant.GeneralAgentConstants;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.domain.AiModel;
import com.wanji.know.dto.general.GeneralAgentConfigSnapshot;
import com.wanji.know.dto.request.GeneralAgentConfigRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiGeneralAgentConfigMapper;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

/**
 * 通用智能体配置服务实现。
 *
 * <p>配置读取不缓存；更新后下一次请求立即生效。配置缺失或类型不符时失败关闭，
 * 禁止静默按普通智能体继续。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GeneralAgentConfigServiceImpl implements IGeneralAgentConfigService {

    /** max_kb_ids 的平台硬上限，避免管理员误填过大值 */
    private static final int MAX_KB_IDS_LIMIT = 500;

    private final AiAgentMapper aiAgentMapper;

    private final AiGeneralAgentConfigMapper aiGeneralAgentConfigMapper;

    private final AiModelMapper aiModelMapper;

    private final AiChatSessionMapper aiChatSessionMapper;

    private final WorkbenchRunRegistry workbenchRunRegistry;

    /** 可访问库硬上限：仅保护 requestedIds == null 的全部模式 */
    @Value("${ai.chat.general.max-accessible-kb-hard-limit:200}")
    private int accessibleKbHardLimit;

    @Override
    public AiAgent getGeneralAgent() {
        List<AiAgent> agents = aiAgentMapper.selectList(new LambdaQueryWrapper<AiAgent>()
                .eq(AiAgent::getUniqueKey, GeneralAgentConstants.GENERAL_UNIQUE_KEY));
        if (agents.isEmpty()) {
            throw new GeneralAgentException("通用智能体不存在，请先执行初始化脚本", HttpStatus.ERROR);
        }
        if (agents.size() > 1) {
            throw new GeneralAgentException("通用智能体记录重复，请人工处理", HttpStatus.ERROR);
        }
        AiAgent agent = agents.get(0);
        if (!AgentType.GENERAL.equals(agent.getAgentType())
                || !AgentScopeMode.DYNAMIC.equals(agent.getScopeMode())
                || agent.getDeptId() != null) {
            throw new GeneralAgentException("通用智能体类型或范围配置异常，请人工处理", HttpStatus.ERROR);
        }
        return agent;
    }

    @Override
    public AiGeneralAgentConfig getConfig() {
        AiAgent agent = getGeneralAgent();
        List<AiGeneralAgentConfig> configs = aiGeneralAgentConfigMapper.selectList(
                new LambdaQueryWrapper<AiGeneralAgentConfig>().eq(AiGeneralAgentConfig::getAgentId, agent.getId()));
        if (configs.isEmpty()) {
            throw new GeneralAgentException("通用智能体配置不存在，请先执行初始化脚本", HttpStatus.ERROR);
        }
        if (configs.size() > 1) {
            throw new GeneralAgentException("通用智能体配置重复，请人工处理", HttpStatus.ERROR);
        }
        return configs.get(0);
    }

    @Override
    public boolean isEnabled() {
        return Boolean.TRUE.equals(getConfig().getEnabled());
    }

    @Override
    public boolean isApiAvailable() {
        if (!isEnabled()) {
            return false;
        }
        return AgentStatus.OPEN.getStatus().equals(getGeneralAgent().getStatus());
    }

    @Override
    public boolean isWorkModeEnabled() {
        AiGeneralAgentConfig config = getConfig();
        return Boolean.TRUE.equals(config.getEnabled()) && Boolean.TRUE.equals(config.getWorkModeEnabled());
    }

    @Override
    public boolean isScheduleEnabled() {
        AiGeneralAgentConfig config = getConfig();
        return Boolean.TRUE.equals(config.getEnabled())
                && Boolean.TRUE.equals(config.getWorkModeEnabled())
                && Boolean.TRUE.equals(config.getScheduleEnabled());
    }

    @Override
    public int getAccessibleKbHardLimit() {
        return Math.max(1, accessibleKbHardLimit);
    }

    @Override
    public GeneralAgentConfigSnapshot createSnapshot() {
        AiGeneralAgentConfig config = getConfig();
        return new GeneralAgentConfigSnapshot(config.getDefaultModelId(), config.getSystemPrompt());
    }

    @Override
    public GeneralAgentConfigSnapshot getSnapshot(Long sessionId) {
        if (sessionId == null) {
            return createSnapshot();
        }
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null || StrUtil.isBlank(session.getGeneralConfigSnapshotJson())) {
            return createSnapshot();
        }
        try {
            GeneralAgentConfigSnapshot snapshot = JSONUtil.toBean(
                    session.getGeneralConfigSnapshotJson(), GeneralAgentConfigSnapshot.class);
            if (snapshot == null) {
                return createSnapshot();
            }
            return snapshot;
        } catch (Exception e) {
            log.warn("解析通用智能体会话配置快照失败 sessionId={}，回退当前配置: {}", sessionId, e.getMessage());
            return createSnapshot();
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateConfig(GeneralAgentConfigRequest request) {
        if (request == null) {
            throw new GeneralAgentException("配置不能为空", HttpStatus.BAD_REQUEST);
        }
        AiAgent agent = getGeneralAgent();
        AiGeneralAgentConfig config = getConfig();
        boolean workModeWasActive = Boolean.TRUE.equals(config.getEnabled())
                && Boolean.TRUE.equals(config.getWorkModeEnabled());

        // 参数长度在服务层校验，保证错误码为 400，而不是 Bean Validation 的默认异常码
        if (request.getName() != null && request.getName().trim().length() > 50) {
            throw new GeneralAgentException("智能体名称长度不能超过50个字符", HttpStatus.BAD_REQUEST);
        }
        if (request.getDescription() != null && request.getDescription().length() > 100) {
            throw new GeneralAgentException("描述长度不能超过100个字符", HttpStatus.BAD_REQUEST);
        }
        if (request.getStatus() != null
                && !"open".equals(request.getStatus().trim())
                && !"close".equals(request.getStatus().trim())) {
            throw new GeneralAgentException("发布状态只能是 open 或 close", HttpStatus.BAD_REQUEST);
        }

        if (request.getMaxKbIds() != null) {
            if (request.getMaxKbIds() <= 0 || request.getMaxKbIds() > MAX_KB_IDS_LIMIT) {
                throw new GeneralAgentException("单次最多选择知识库数必须在 1 到 " + MAX_KB_IDS_LIMIT + " 之间",
                        HttpStatus.BAD_REQUEST);
            }
            config.setMaxKbIds(request.getMaxKbIds());
        }
        if (request.getDefaultModelId() != null) {
            requireEnabledChatModel(request.getDefaultModelId());
            config.setDefaultModelId(request.getDefaultModelId());
        }
        if (request.getEnabled() != null) {
            config.setEnabled(request.getEnabled());
        }
        if (request.getSystemPrompt() != null) {
            config.setSystemPrompt(request.getSystemPrompt());
        }
        if (request.getIncludeShared() != null) {
            config.setIncludeShared(request.getIncludeShared());
        }
        if (request.getWebSearchEnabled() != null) {
            config.setWebSearchEnabled(request.getWebSearchEnabled());
        }
        if (request.getWebSearchDefault() != null) {
            config.setWebSearchDefault(request.getWebSearchDefault());
        }
        // 关闭联网能力时，默认状态必须同步关闭，避免前端出现“默认开但不可用”
        if (!Boolean.TRUE.equals(config.getWebSearchEnabled())) {
            config.setWebSearchDefault(false);
        }
        if (request.getWorkModeEnabled() != null) {
            config.setWorkModeEnabled(request.getWorkModeEnabled());
        }
        if (request.getScheduleEnabled() != null) {
            config.setScheduleEnabled(request.getScheduleEnabled());
        }
        if (request.getWorkModeToolPolicy() != null) {
            String policy = request.getWorkModeToolPolicy().trim();
            if (!"REMOTE_SANDBOX".equals(policy) && !"DISABLED".equals(policy)) {
                throw new GeneralAgentException("工作模式工具策略只能是 REMOTE_SANDBOX 或 DISABLED",
                        HttpStatus.BAD_REQUEST);
            }
            config.setWorkModeToolPolicy(policy);
        }
        if (request.getWorkModeRequireRemoteExecutor() != null) {
            if (!Boolean.TRUE.equals(request.getWorkModeRequireRemoteExecutor())) {
                throw new GeneralAgentException("工作模式必须强制远程执行器", HttpStatus.BAD_REQUEST);
            }
            config.setWorkModeRequireRemoteExecutor(true);
        }
        if (request.getWorkModeMaxConcurrentRuns() != null) {
            if (request.getWorkModeMaxConcurrentRuns() <= 0) {
                throw new GeneralAgentException("工作模式单用户并发上限必须大于0", HttpStatus.BAD_REQUEST);
            }
            config.setWorkModeMaxConcurrentRuns(request.getWorkModeMaxConcurrentRuns());
        }
        if (request.getWorkModeGlobalMaxConcurrentRuns() != null) {
            if (request.getWorkModeGlobalMaxConcurrentRuns() <= 0) {
                throw new GeneralAgentException("工作模式全局并发上限必须大于0", HttpStatus.BAD_REQUEST);
            }
            config.setWorkModeGlobalMaxConcurrentRuns(request.getWorkModeGlobalMaxConcurrentRuns());
        }
        if (request.getWorkModeMaxSessionDiskBytes() != null) {
            if (request.getWorkModeMaxSessionDiskBytes() <= 0) {
                throw new GeneralAgentException("工作模式单会话磁盘配额必须大于0", HttpStatus.BAD_REQUEST);
            }
            config.setWorkModeMaxSessionDiskBytes(request.getWorkModeMaxSessionDiskBytes());
        }
        if (request.getWorkModeMaxUserDiskBytes() != null) {
            if (request.getWorkModeMaxUserDiskBytes() <= 0) {
                throw new GeneralAgentException("工作模式单用户磁盘配额必须大于0", HttpStatus.BAD_REQUEST);
            }
            config.setWorkModeMaxUserDiskBytes(request.getWorkModeMaxUserDiskBytes());
        }

        // 通用定时依赖工作模式；停用或关闭工作模式时必须同步关闭定时
        if (!Boolean.TRUE.equals(config.getEnabled())
                || !Boolean.TRUE.equals(config.getWorkModeEnabled())) {
            config.setScheduleEnabled(false);
        }

        String operator = currentOperator();
        Date now = DateUtils.getNowDate();
        config.setUpdateBy(operator);
        config.setUpdateTime(now);
        aiGeneralAgentConfigMapper.updateById(config);

        AiAgent agentUpdate = new AiAgent();
        agentUpdate.setId(agent.getId());
        if (StrUtil.isNotBlank(request.getName())) {
            agentUpdate.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            agentUpdate.setDescription(request.getDescription());
        }
        if (request.getStatus() != null) {
            agentUpdate.setStatus(request.getStatus().trim());
        }
        agentUpdate.setUpdateBy(operator);
        agentUpdate.setUpdateTime(now);
        aiAgentMapper.updateById(agentUpdate);

        // 关闭工作模式或停用通用智能体时，取消 GENERAL 在途运行
        if (workModeWasActive
                && (!Boolean.TRUE.equals(config.getEnabled()) || !Boolean.TRUE.equals(config.getWorkModeEnabled()))) {
            cancelGeneralWorkRuns(agent.getId());
        }
    }

    private void cancelGeneralWorkRuns(Long agentId) {
        List<AiChatSession> sessions = aiChatSessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
                .eq(AiChatSession::getAgentId, agentId)
                .eq(AiChatSession::getSource, ChatSource.WORKBENCH.getCode())
                .and(w -> w.isNull(AiChatSession::getDeleted).or().eq(AiChatSession::getDeleted, 0L)));
        java.util.Set<Long> sessionIds = new java.util.HashSet<>();
        for (AiChatSession session : sessions) {
            sessionIds.add(session.getId());
        }
        int cancelled = workbenchRunRegistry.cancelBySessions(sessionIds, "通用工作模式关闭");
        if (cancelled > 0) {
            log.info("关闭通用工作模式，已取消 {} 个在途运行", cancelled);
        }
    }

    /** 默认模型必须是存在、启用且为 chat 类型的模型 */
    private void requireEnabledChatModel(Long modelId) {
        AiModel model = aiModelMapper.selectById(modelId);
        if (model == null
                || !"chat".equalsIgnoreCase(StrUtil.blankToDefault(model.getModelType(), ""))
                || !"1".equals(model.getStatus())) {
            throw new GeneralAgentException("默认模型不存在、未启用或不是对话模型", HttpStatus.BAD_REQUEST);
        }
    }

    /** 审计字段：取不到登录态时回退 system，避免配置更新因审计字段失败 */
    private String currentOperator() {
        try {
            String username = SecurityUtils.getUsername();
            return StrUtil.isBlank(username) ? "system" : username;
        } catch (Exception e) {
            return "system";
        }
    }
}
