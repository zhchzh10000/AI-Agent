package com.wanji.know.chat.retrieval;

import com.wanji.know.chat.turn.ChatTurnPlan;
import com.wanji.know.chat.turn.ChatTurnType;
import com.wanji.know.chat.retrieval.device.DeviceAwareRetrievalPolicy;
import com.wanji.know.chat.retrieval.device.DeviceDocumentFilter;
import com.wanji.know.chat.retrieval.device.DeviceIntentResolver;
import com.wanji.know.chat.retrieval.device.DeviceVocabularyService;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.response.KbDocumentResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ChatKnowledgeOrchestrator 单元测试")
class ChatKnowledgeOrchestratorTest {

    @Mock
    private ChatKnowledgeSearchService knowledgeSearchService;

    @Mock
    private ChatTurnConfig config;

    @Mock
    private DeviceAwareRetrievalPolicy deviceAwareRetrievalPolicy;

    @Mock
    private DeviceVocabularyService deviceVocabularyService;

    @Mock
    private DeviceIntentResolver deviceIntentResolver;

    @Mock
    private DeviceDocumentFilter deviceDocumentFilter;

    @InjectMocks
    private ChatKnowledgeOrchestrator orchestrator;

    @Test
    void skipWorkingSet_usesOverrideQueryAndSkipsWorkingSetFetch() {
        when(config.getMaxKbDocuments()).thenReturn(10);

        KbDocumentResponse esHit = response(42L, "E12 抛料处理");
        when(knowledgeSearchService.search(any(AiAgent.class), eq("E12 抛料 怎么处理"),
                any(), any(), any(), any())).thenReturn(List.of(esHit));

        ChatTurnPlan plan = ChatTurnPlan.builder()
                .turnType(ChatTurnType.FOLLOW_UP)
                .displayMessage("怎么处理")
                .retrievalQueries(List.of("怎么处理"))
                .workingDocIds(List.of(99L))
                .historyMaxTurns(4)
                .build();

        List<KbDocumentResponse> result = orchestrator.retrieve(
                new AiAgent(),
                plan,
                List.of(1L),
                "E12 抛料 怎么处理",
                true,
                null);

        assertEquals(1, result.size());
        assertEquals(42L, result.get(0).getDocumentId());
        verify(knowledgeSearchService).search(any(AiAgent.class), eq("E12 抛料 怎么处理"),
                eq(List.of(1L)), eq(null), any(), any());
        verify(knowledgeSearchService, never()).fetchWorkingSet(any(), any(), any(), anyInt());
    }

    @Test
    void withWorkingSet_mergesWorkingAndSearch() {
        when(config.getMaxKbDocuments()).thenReturn(10);

        KbDocumentResponse workingDoc = response(99L, "上轮文档");

        KbDocumentResponse esDoc = response(42L, "ES 命中");

        when(knowledgeSearchService.search(any(AiAgent.class), eq("抛料怎么办"),
                any(), any(), any(), any())).thenReturn(List.of(esDoc));
        when(knowledgeSearchService.fetchWorkingSet(any(), eq(List.of(1L)), eq(List.of(99L)), anyInt(), any()))
                .thenReturn(List.of(workingDoc));

        ChatTurnPlan plan = ChatTurnPlan.builder()
                .turnType(ChatTurnType.FOLLOW_UP)
                .displayMessage("抛料怎么办")
                .retrievalQueries(List.of("抛料怎么办"))
                .workingDocIds(List.of(99L))
                .historyMaxTurns(4)
                .build();

        List<KbDocumentResponse> result = orchestrator.retrieve(
                new AiAgent(), plan, List.of(1L), null, false, null);

        assertEquals(2, result.size());
        assertEquals(99L, result.get(0).getDocumentId());
        verify(knowledgeSearchService).fetchWorkingSet(any(), eq(List.of(1L)), eq(List.of(99L)),
                anyInt(), any());
    }

    private static KbDocumentResponse response(Long documentId, String title) {
        KbDocument doc = new KbDocument();
        doc.setContent("body");
        doc.setPageNumber(1);
        KbDocumentResponse resp = new KbDocumentResponse(doc);
        resp.setDocumentId(documentId);
        resp.setTitle(title);
        return resp;
    }
}
