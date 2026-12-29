package com.wanji.know.chat;

import com.wanji.know.chat.context.ChatContextAssembler;
import com.wanji.know.chat.context.ChatSystemPromptEnhancer;
import com.wanji.know.chat.retrieval.AttachmentRetrievalQueryResult;
import com.wanji.know.chat.retrieval.ChatAttachmentRetrievalQueryBuilder;
import com.wanji.know.chat.retrieval.ChatAttachmentSnippetSelector;
import com.wanji.know.chat.retrieval.ChatKnowledgeOrchestrator;
import com.wanji.know.chat.retrieval.ChatKnowledgeSearchService;
import com.wanji.know.chat.retrieval.ChatRetrievalCache;
import com.wanji.know.chat.retrieval.device.DeviceAwareRetrievalPolicy;
import com.wanji.know.chat.retrieval.device.DeviceDocumentFilter;
import com.wanji.know.chat.retrieval.device.DeviceIntentResolver;
import com.wanji.know.chat.retrieval.device.DeviceVocabularyService;
import com.wanji.know.chat.template.TemplateFieldExtractor;
import com.wanji.know.chat.template.TemplateFieldSearchLimiter;
import com.wanji.know.chat.turn.AttachmentIntentDetector;
import com.wanji.know.chat.turn.ChatTurnPlan;
import com.wanji.know.chat.turn.ChatTurnPlanner;
import com.wanji.know.chat.turn.ChatTurnType;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IAiChatAttachmentService;
import com.wanji.know.service.impl.WebSearchHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ChatTurnPipelineService 附件检索集成测试")
class ChatTurnPipelineServiceTest {

    private static final long SESSION_ID = 100L;
    private static final List<Long> KNOW_IDS = List.of(10L);

    @Mock
    private ChatTurnPlanner turnPlanner;
    @Mock
    private ChatKnowledgeOrchestrator knowledgeOrchestrator;
    @Mock
    private ChatKnowledgeSearchService knowledgeSearchService;
    @Mock
    private ChatContextAssembler contextAssembler;
    @Mock
    private ChatRetrievalCache retrievalCache;
    @Mock
    private AiChatMessageMapper aiChatMessageMapper;
    @Mock
    private AiChatSessionMapper aiChatSessionMapper;
    @Mock
    private IAiChatAttachmentService aiChatAttachmentService;
    @Mock
    private WebSearchHelper webSearchHelper;
    @Mock
    private ChatSystemPromptEnhancer systemPromptEnhancer;
    @Mock
    private ChatAttachmentRetrievalQueryBuilder attachmentRetrievalQueryBuilder;
    @Mock
    private AttachmentIntentDetector attachmentIntentDetector;
    @Mock
    private TemplateFieldExtractor templateFieldExtractor;
    @Mock
    private TemplateFieldSearchLimiter templateFieldSearchLimiter;
    @Mock
    private ChatAttachmentSnippetSelector attachmentSnippetSelector;
    @Mock
    private DeviceAwareRetrievalPolicy deviceAwareRetrievalPolicy;
    @Mock
    private DeviceVocabularyService deviceVocabularyService;
    @Mock
    private DeviceIntentResolver deviceIntentResolver;
    @Mock
    private DeviceDocumentFilter deviceDocumentFilter;

    private ChatTurnConfig turnConfig;
    private ChatTurnPipelineService pipelineService;
    private AiAgent agent;

    @BeforeEach
    void setUp() {
        turnConfig = new ChatTurnConfig();
        turnConfig.setEnabled(true);
        pipelineService = new ChatTurnPipelineService(
                turnConfig,
                turnPlanner,
                knowledgeOrchestrator,
                knowledgeSearchService,
                contextAssembler,
                retrievalCache,
                aiChatMessageMapper,
                aiChatSessionMapper,
                aiChatAttachmentService,
                webSearchHelper,
                systemPromptEnhancer,
                attachmentRetrievalQueryBuilder,
                attachmentIntentDetector,
                templateFieldExtractor,
                templateFieldSearchLimiter,
                attachmentSnippetSelector,
                deviceAwareRetrievalPolicy,
                deviceVocabularyService,
                deviceIntentResolver,
                deviceDocumentFilter);
        agent = new AiAgent();
        agent.setName("test-agent");

        when(aiChatMessageMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(turnPlanner.loadRecentHistoryChronological(anyList(), eq(true))).thenReturn(Collections.emptyList());
        when(contextAssembler.buildAgentSystemBase(any())).thenReturn("system");
        // 合并后管线改为调用两参重载（按本轮是否开启句末溯源改写第 4 条），同步补齐存根
        when(contextAssembler.buildAgentSystemBase(any(), anyBoolean())).thenReturn("system");
        when(systemPromptEnhancer.enhance(any(), any())).thenReturn("system");
        when(contextAssembler.buildRetrievalContextBlock(any(), anyList(), anyList(), anyList(),
                any(), anyInt(), anyInt(), any())).thenReturn("");
        when(contextAssembler.assembleMessages(any(), any(), any(), anyList(), any(), any(), any(), any()))
                .thenReturn(List.of(new UserMessage("怎么处理")));
        when(attachmentIntentDetector.detect(any(), anyList(), anyBoolean(), any())).thenReturn(null);
        when(attachmentSnippetSelector.selectForPrompt(anyList(), any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void followUpWithAttachments_skipsCacheMergeAndUsesDualQueries() {
        ChatTurnPlan plan = followUpPlan("怎么处理", List.of(99L));
        when(turnPlanner.plan(any(), any())).thenReturn(plan);

        AiChatAttachment att = attachment(1L, SESSION_ID, "Alarm E12 抛料率过高");
        when(aiChatAttachmentService.getAttachmentsByIds(List.of(1L))).thenReturn(List.of(att));

        when(attachmentRetrievalQueryBuilder.build(eq("怎么处理"), eq("怎么处理"), anyList()))
                .thenReturn(AttachmentRetrievalQueryResult.builder()
                        .kbRetrievalQuery("E12 抛料 怎么处理")
                        .kbFallbackQueries(List.of("E12", "E12 抛料 怎么操作"))
                        .webSearchQuery("怎么处理")
                        .attachmentDriven(true)
                        .buildMs(1)
                        .build());

        KbDocumentResponse fresh = kbDoc(42L, "E12 专项");
        when(knowledgeOrchestrator.retrieve(
                eq(agent), eq(plan), eq(KNOW_IDS), eq("E12 抛料 怎么处理"), eq(true), anyList(), any(), any()))
                .thenReturn(List.of(fresh));

        when(webSearchHelper.search(eq("怎么处理"), eq(1L), eq(2L)))
                .thenReturn(List.of(webResult("通用网页")));

        ChatRequest request = baseRequest("怎么处理");
        request.setAttachmentIds(List.of(1L));
        request.setEnableWebSearch(true);

        ChatPipelineResult result = pipelineService.execute(agent, SESSION_ID, request, null, 1L, 2L);

        assertEquals(1, result.getSearchResults().size());
        assertEquals(42L, result.getSearchResults().get(0).getDocumentId());
        verify(retrievalCache, never()).get(SESSION_ID);
        verify(knowledgeOrchestrator).retrieve(
                eq(agent), eq(plan), eq(KNOW_IDS), eq("E12 抛料 怎么处理"), eq(true), anyList(), any(), any());
        verify(webSearchHelper).search(eq("怎么处理"), eq(1L), eq(2L));
        verify(webSearchHelper, never()).search(eq("E12 抛料 怎么处理"), anyLong(), anyLong());
    }

    @Test
    void followUpWithoutAttachments_mergesRetrievalCache() {
        ChatTurnPlan plan = followUpPlan("抛料怎么办", List.of(99L));
        when(turnPlanner.plan(any(), any())).thenReturn(plan);

        when(attachmentRetrievalQueryBuilder.build(eq("抛料怎么办"), eq("抛料怎么办"), eq(List.of())))
                .thenReturn(AttachmentRetrievalQueryResult.fallback("抛料怎么办", 0));

        KbDocumentResponse fresh = kbDoc(42L, "ES 命中");
        KbDocumentResponse cached = kbDoc(99L, "缓存文档");
        when(knowledgeOrchestrator.retrieve(eq(agent), eq(plan), eq(KNOW_IDS), eq(null), eq(false), eq(null), any(), any()))
                .thenReturn(List.of(fresh));
        when(retrievalCache.get(SESSION_ID)).thenReturn(List.of(cached));

        ChatRequest request = baseRequest("抛料怎么办");

        ChatPipelineResult result = pipelineService.execute(agent, SESSION_ID, request, null, 1L, 2L);

        assertEquals(2, result.getSearchResults().size());
        assertEquals(42L, result.getSearchResults().get(0).getDocumentId());
        assertEquals(99L, result.getSearchResults().get(1).getDocumentId());
        verify(retrievalCache).get(SESSION_ID);
        verify(knowledgeOrchestrator).retrieve(eq(agent), eq(plan), eq(KNOW_IDS), eq(null), eq(false), eq(null), any(), any());
    }

    @Test
    void executeSingleTurn_withAttachment_usesKbQueryFromBuilder() {
        Long sessionId = 200L;
        AiChatAttachment att = attachment(5L, sessionId, "Alarm E12 抛料");
        when(aiChatAttachmentService.getAttachmentsByIds(List.of(5L))).thenReturn(List.of(att));

        when(attachmentRetrievalQueryBuilder.build(eq("怎么处理"), eq("怎么处理"), anyList()))
                .thenReturn(AttachmentRetrievalQueryResult.builder()
                        .kbRetrievalQuery("E12 抛料 怎么处理")
                        .kbFallbackQueries(List.of("E12"))
                        .webSearchQuery("怎么处理")
                        .attachmentDriven(true)
                        .buildMs(1)
                        .build());

        KbDocumentResponse hit = kbDoc(7L, "单轮命中");
        when(knowledgeSearchService.search(eq(agent), eq("E12 抛料 怎么处理"), eq(KNOW_IDS), anyList(),
                eq(false)))
                .thenReturn(List.of(hit));
        when(webSearchHelper.search(eq("怎么处理"), eq(3L), eq(4L))).thenReturn(List.of());

        when(contextAssembler.buildLegacyCombinedSystemPrompt(
                any(), anyList(), anyList(), anyList(), any(), anyInt(), anyInt())).thenReturn("legacy");
        when(contextAssembler.applyContextGuard(anyList(), any())).thenAnswer(inv -> inv.getArgument(0));

        ChatRequest request = baseRequest("怎么处理");
        request.setSessionId(sessionId);
        request.setAttachmentIds(List.of(5L));
        request.setEnableWebSearch(true);

        ChatPipelineResult result = pipelineService.executeSingleTurn(agent, request, 3L, 4L);

        assertEquals(1, result.getSearchResults().size());
        assertEquals(7L, result.getSearchResults().get(0).getDocumentId());
        verify(knowledgeSearchService).search(eq(agent), eq("E12 抛料 怎么处理"), eq(KNOW_IDS), anyList(),
                eq(false));
        verify(webSearchHelper).search(eq("怎么处理"), eq(3L), eq(4L));
    }

    @Test
    void attachmentSessionMismatch_ignoredAndNoAttachmentRetrieval() {
        ChatTurnPlan plan = followUpPlan("怎么处理", List.of());
        when(turnPlanner.plan(any(), any())).thenReturn(plan);

        AiChatAttachment wrongSession = attachment(2L, 999L, "E12 抛料");
        when(aiChatAttachmentService.getAttachment(2L)).thenReturn(wrongSession);

        when(attachmentRetrievalQueryBuilder.build(eq("怎么处理"), eq("怎么处理"), eq(List.of())))
                .thenReturn(AttachmentRetrievalQueryResult.fallback("怎么处理", 0));

        when(knowledgeOrchestrator.retrieve(eq(agent), eq(plan), eq(KNOW_IDS), eq(null), eq(false), eq(null), any(), any()))
                .thenReturn(List.of(kbDoc(1L, "ok")));

        ChatRequest request = baseRequest("怎么处理");
        request.setAttachmentIds(List.of(2L));

        ChatPipelineResult result = pipelineService.execute(agent, SESSION_ID, request, null, 1L, 2L);

        assertEquals(0, result.getAttachments().size());
        verify(knowledgeOrchestrator).retrieve(eq(agent), eq(plan), eq(KNOW_IDS), eq(null), eq(false), eq(null), any(), any());
    }

    private ChatRequest baseRequest(String message) {
        ChatRequest request = new ChatRequest();
        request.setMessage(message);
        request.setEnableKnowledge(true);
        request.setSelectedKnowledgeIds(KNOW_IDS);
        return request;
    }

    private static ChatTurnPlan followUpPlan(String query, List<Long> workingDocIds) {
        return ChatTurnPlan.builder()
                .turnType(ChatTurnType.FOLLOW_UP)
                .displayMessage(query)
                .retrievalQueries(List.of(query))
                .workingDocIds(workingDocIds)
                .historyMaxTurns(4)
                .needRetrieval(true)
                .build();
    }

    private static AiChatAttachment attachment(Long id, Long sessionId, String content) {
        AiChatAttachment att = new AiChatAttachment();
        att.setId(id);
        att.setSessionId(sessionId);
        att.setFileName("file.png");
        att.setContentText(content);
        att.setParseStatus("success");
        return att;
    }

    private static KbDocumentResponse kbDoc(Long documentId, String title) {
        KbDocument doc = new KbDocument();
        doc.setContent("body");
        doc.setPageNumber(1);
        KbDocumentResponse resp = new KbDocumentResponse(doc);
        resp.setDocumentId(documentId);
        resp.setTitle(title);
        return resp;
    }

    private static WebSearchResult webResult(String title) {
        WebSearchResult w = new WebSearchResult();
        w.setTitle(title);
        w.setUrl("https://example.com");
        w.setSnippet("snippet");
        return w;
    }
}
