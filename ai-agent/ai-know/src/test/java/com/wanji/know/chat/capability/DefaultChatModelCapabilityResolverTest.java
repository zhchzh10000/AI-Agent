package com.wanji.know.chat.capability;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiModel;
import com.wanji.know.dto.general.GeneralAgentConfigSnapshot;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IGeneralAgentConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DefaultChatModelCapabilityResolverTest {

    @Mock
    private AiModelMapper aiModelMapper;
    @Mock
    private AiChatSessionMapper aiChatSessionMapper;
    @Mock
    private AiAgentMapper aiAgentMapper;
    @Mock
    private IGeneralAgentConfigService generalAgentConfigService;
    @Mock
    private ModelManager modelManager;

    @InjectMocks
    private DefaultChatModelCapabilityResolver resolver;

    @BeforeEach
    void setUp() {
        when(modelManager.hasImage2TextModel()).thenReturn(true);
    }

    @Test
    void resolve_null_usesPlatformDefault() {
        when(aiModelMapper.selectEnabledListByModelType("chat"))
                .thenReturn(List.of(model(1L, "1", "chat", true)));

        ChatModelCapability cap = resolver.resolve(null);

        assertEquals(1L, cap.modelId());
        assertTrue(cap.multimodal());
        assertTrue(cap.image2TextEnabled());
    }

    @Test
    void resolve_explicitValid() {
        when(aiModelMapper.selectById(2L)).thenReturn(model(2L, "1", "chat", false));

        ChatModelCapability cap = resolver.resolve(2L);

        assertEquals(2L, cap.modelId());
        assertFalse(cap.multimodal());
    }

    @Test
    void resolve_explicitDisabled_throws() {
        when(aiModelMapper.selectById(3L)).thenReturn(model(3L, "0", "chat", true));

        assertThrows(ServiceException.class, () -> resolver.resolve(3L));
    }

    @Test
    void resolve_explicitNonChat_throws() {
        when(aiModelMapper.selectById(4L)).thenReturn(model(4L, "1", "skill", true));

        assertThrows(ServiceException.class, () -> resolver.resolve(4L));
    }

    @Test
    void resolve_noDefault_throws() {
        when(aiModelMapper.selectEnabledListByModelType("chat")).thenReturn(List.of());

        assertThrows(ServiceException.class, () -> resolver.resolve(null));
    }

    @Test
    void resolveForSession_generalUsesSnapshotAndIgnoresExplicit() {
        AiChatSession session = session(100L, 10L);
        when(aiChatSessionMapper.selectById(100L)).thenReturn(session);
        when(aiAgentMapper.selectById(10L)).thenReturn(agent(AgentType.GENERAL));
        when(generalAgentConfigService.getSnapshot(100L))
                .thenReturn(new GeneralAgentConfigSnapshot(5L, "system"));
        when(aiModelMapper.selectById(5L)).thenReturn(model(5L, "1", "chat", true));

        ChatModelCapability cap = resolver.resolveForSession(100L, 99L);

        assertEquals(5L, cap.modelId());
        assertTrue(cap.multimodal());
        verify(aiModelMapper, never()).selectById(99L);
    }

    @Test
    void resolveForSession_generalSnapshotInvalid_fallsBackToPlatformDefault() {
        AiChatSession session = session(101L, 10L);
        when(aiChatSessionMapper.selectById(101L)).thenReturn(session);
        when(aiAgentMapper.selectById(10L)).thenReturn(agent(AgentType.GENERAL));
        when(generalAgentConfigService.getSnapshot(101L))
                .thenReturn(new GeneralAgentConfigSnapshot(6L, "system"));
        when(aiModelMapper.selectById(6L)).thenReturn(model(6L, "0", "chat", true));
        when(aiModelMapper.selectEnabledListByModelType("chat"))
                .thenReturn(List.of(model(7L, "1", "chat", false)));

        ChatModelCapability cap = resolver.resolveForSession(101L, 99L);

        assertEquals(7L, cap.modelId());
        assertFalse(cap.multimodal());
    }

    @Test
    void resolveForSession_generalSnapshotEmpty_fallsBackToPlatformDefault() {
        AiChatSession session = session(102L, 10L);
        when(aiChatSessionMapper.selectById(102L)).thenReturn(session);
        when(aiAgentMapper.selectById(10L)).thenReturn(agent(AgentType.GENERAL));
        when(generalAgentConfigService.getSnapshot(102L))
                .thenReturn(new GeneralAgentConfigSnapshot(null, null));
        when(aiModelMapper.selectEnabledListByModelType("chat"))
                .thenReturn(List.of(model(8L, "1", "chat", true)));

        ChatModelCapability cap = resolver.resolveForSession(102L, null);

        assertEquals(8L, cap.modelId());
        assertTrue(cap.multimodal());
    }

    @Test
    void resolveForSession_normalExplicitModel() {
        AiChatSession session = session(200L, 20L);
        when(aiChatSessionMapper.selectById(200L)).thenReturn(session);
        when(aiAgentMapper.selectById(20L)).thenReturn(agent(AgentType.NORMAL));
        when(aiModelMapper.selectById(9L)).thenReturn(model(9L, "1", "chat", true));

        ChatModelCapability cap = resolver.resolveForSession(200L, 9L);

        assertEquals(9L, cap.modelId());
        assertTrue(cap.multimodal());
    }

    @Test
    void resolveForSession_normalDefaultModel() {
        when(aiModelMapper.selectEnabledListByModelType("chat"))
                .thenReturn(List.of(model(10L, "1", "chat", false)));

        ChatModelCapability cap = resolver.resolveForSession(null, null);

        assertEquals(10L, cap.modelId());
    }

    @Test
    void image2TextDisabled_reflectedInCapability() {
        when(modelManager.hasImage2TextModel()).thenReturn(false);
        when(aiModelMapper.selectEnabledListByModelType("chat"))
                .thenReturn(List.of(model(11L, "1", "chat", true)));

        ChatModelCapability cap = resolver.resolve(null);

        assertFalse(cap.image2TextEnabled());
    }

    private static AiModel model(Long id, String status, String type, boolean multimodal) {
        AiModel model = new AiModel();
        model.setId(id);
        model.setStatus(status);
        model.setModelType(type);
        model.setMultimodal(multimodal);
        return model;
    }

    private static AiChatSession session(Long id, Long agentId) {
        AiChatSession session = new AiChatSession();
        session.setId(id);
        session.setAgentId(agentId);
        return session;
    }

    private static AiAgent agent(String type) {
        AiAgent agent = new AiAgent();
        agent.setAgentType(type);
        return agent;
    }
}
