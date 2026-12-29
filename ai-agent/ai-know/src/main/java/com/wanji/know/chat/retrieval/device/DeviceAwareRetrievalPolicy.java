package com.wanji.know.chat.retrieval.device;

import cn.hutool.core.collection.CollUtil;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiAgent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

/**
 * 设备感知检索的生效策略。
 *
 * <p>解析顺序：全局总开关 → 智能体灰度 → 知识库灰度。
 * {@code agent == null} 时一律不启用，保证知识库搜索页、检索调试等直连入口行为不变。
 */
@Component
@RequiredArgsConstructor
public class DeviceAwareRetrievalPolicy {

    private final ChatTurnConfig config;

    public boolean isEnabled(AiAgent agent, Collection<Long> knowledgeIds) {
        ChatTurnConfig.DeviceAwareRetrieval deviceConfig = config.getDeviceAwareRetrieval();
        if (deviceConfig == null || !deviceConfig.isEnabled()) {
            return false;
        }
        if (agent == null) {
            return false;
        }
        List<Long> agentIds = deviceConfig.getAgentIds();
        if (CollUtil.isNotEmpty(agentIds) && !agentIds.contains(agent.getId())) {
            return false;
        }
        List<Long> knowledgeIdFilter = deviceConfig.getKnowledgeIds();
        if (CollUtil.isNotEmpty(knowledgeIdFilter)) {
            if (CollUtil.isEmpty(knowledgeIds)) {
                return false;
            }
            boolean hit = knowledgeIdFilter.stream().anyMatch(knowledgeIds::contains);
            if (!hit) {
                return false;
            }
        }
        return true;
    }
}
