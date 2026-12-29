package com.wanji.know.chat.capability;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiModel;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IGeneralAgentConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 默认对话模型能力解析。
 *
 * <p>模型实例仍由 {@link ModelManager} 负责加载和刷新；本解析器只做“本次实际使用哪个模型”的
 * 选择与能力判定，不缓存能力结果，管理端修改后立即生效。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DefaultChatModelCapabilityResolver implements ChatModelCapabilityResolver {

    private static final String CHAT = "chat";

    private final AiModelMapper aiModelMapper;

    private final AiChatSessionMapper aiChatSessionMapper;

    private final AiAgentMapper aiAgentMapper;

    private final IGeneralAgentConfigService generalAgentConfigService;

    private final ModelManager modelManager;

    @Override
    public ChatModelCapability resolve(Long aiModelId) {
        AiModel model = aiModelId == null ? platformDefaultChatModel() : requireChatModel(aiModelId);
        if (model == null) {
            throw new ServiceException("当前无已开启的对话模型，请在模型管理中配置并开启");
        }
        return capability(model);
    }

    @Override
    public ChatModelCapability resolveForSession(Long sessionId, Long explicitModelId) {
        AiChatSession session = sessionId == null ? null : aiChatSessionMapper.selectById(sessionId);
        AiAgent agent = session == null || session.getAgentId() == null
                ? null : aiAgentMapper.selectById(session.getAgentId());
        if (agent != null && AgentType.GENERAL.equals(agent.getAgentType())) {
            return resolveGeneral(sessionId);
        }
        AiModel model = explicitModelId == null ? platformDefaultChatModel() : requireChatModel(explicitModelId);
        if (model == null) {
            throw new ServiceException("当前无已开启的对话模型，请在模型管理中配置并开启");
        }
        return capability(model);
    }

    /**
     * GENERAL 只读取会话快照模型；快照为空或失效时回退平台默认模型。
     * 客户端传入的 explicitModelId 不参与 GENERAL 的模型选择。
     */
    private ChatModelCapability resolveGeneral(Long sessionId) {
        Long snapshotModelId = generalAgentConfigService.getSnapshot(sessionId).getDefaultModelId();
        AiModel snapshot = snapshotModelId == null ? null : findEnabledChatModel(snapshotModelId);
        if (snapshotModelId != null && snapshot == null) {
            log.warn("GENERAL 会话快照模型不可用，回退平台默认模型 sessionId={}, snapshotModelId={}",
                    sessionId, snapshotModelId);
        }
        AiModel fallback = platformDefaultChatModel();
        AiModel effective = snapshot != null ? snapshot : fallback;
        if (effective == null) {
            throw new ServiceException("通用智能体没有可用的对话模型，请在模型管理中启用 Chat 模型");
        }
        if (snapshot == null) {
            log.info("GENERAL 使用平台默认对话模型 sessionId={}, snapshotModelId={}, actualModelId={}",
                    sessionId, snapshotModelId, effective.getId());
        }
        return capability(effective);
    }

    private AiModel platformDefaultChatModel() {
        List<AiModel> enabled = aiModelMapper.selectEnabledListByModelType(CHAT);
        return CollUtil.isEmpty(enabled) ? null : enabled.get(0);
    }

    private AiModel requireChatModel(Long aiModelId) {
        AiModel model = aiModelMapper.selectById(aiModelId);
        if (!isEnabledChat(model)) {
            throw new ServiceException("指定的对话模型不存在、未启用或不是 Chat 模型");
        }
        return model;
    }

    private AiModel findEnabledChatModel(Long aiModelId) {
        AiModel model = aiModelMapper.selectById(aiModelId);
        return isEnabledChat(model) ? model : null;
    }

    private static boolean isEnabledChat(AiModel model) {
        return model != null
                && "1".equals(StrUtil.nullToEmpty(model.getStatus()))
                && CHAT.equalsIgnoreCase(StrUtil.nullToEmpty(model.getModelType()));
    }

    private ChatModelCapability capability(AiModel model) {
        return new ChatModelCapability(
                model.getId(),
                Boolean.TRUE.equals(model.getMultimodal()),
                modelManager.hasImage2TextModel());
    }
}
