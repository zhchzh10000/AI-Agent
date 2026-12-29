package com.wanji.know.chat.retrieval.device;

import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("DeviceAwareRetrievalPolicy 生效策略")
class DeviceAwareRetrievalPolicyTest {

    private ChatTurnConfig config;
    private DeviceAwareRetrievalPolicy policy;
    private AiAgent agent;

    @BeforeEach
    void setUp() {
        config = new ChatTurnConfig();
        policy = new DeviceAwareRetrievalPolicy(config);
        agent = new AiAgent();
        agent.setId(80L);
    }

    @Test
    @DisplayName("全局关闭时不启用")
    void disabledGlobally() {
        assertFalse(policy.isEnabled(agent, List.of(1L)));
    }

    @Test
    @DisplayName("智能体不在灰度列表时不启用")
    void agentNotInWhitelist() {
        config.getDeviceAwareRetrieval().setEnabled(true);
        config.getDeviceAwareRetrieval().setAgentIds(List.of(81L));
        assertFalse(policy.isEnabled(agent, List.of(1L)));
    }

    @Test
    @DisplayName("知识库不在灰度列表时不启用")
    void knowledgeNotInWhitelist() {
        config.getDeviceAwareRetrieval().setEnabled(true);
        config.getDeviceAwareRetrieval().setKnowledgeIds(List.of(2L));
        assertFalse(policy.isEnabled(agent, List.of(1L)));
    }

    @Test
    @DisplayName("灰度命中时启用")
    void enabledForCanary() {
        config.getDeviceAwareRetrieval().setEnabled(true);
        config.getDeviceAwareRetrieval().setAgentIds(List.of(80L));
        config.getDeviceAwareRetrieval().setKnowledgeIds(List.of(1L));
        assertTrue(policy.isEnabled(agent, List.of(1L)));
    }

    @Test
    @DisplayName("没有 agent 上下文时不启用（直连检索入口）")
    void disabledWithoutAgent() {
        config.getDeviceAwareRetrieval().setEnabled(true);
        assertFalse(policy.isEnabled(null, List.of(1L)));
    }
}
