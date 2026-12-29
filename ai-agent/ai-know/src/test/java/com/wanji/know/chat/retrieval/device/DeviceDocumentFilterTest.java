package com.wanji.know.chat.retrieval.device;

import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.dto.response.KbDocumentResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DeviceDocumentFilter 设备结果过滤")
class DeviceDocumentFilterTest {

    @Mock
    private DeviceVocabularyService vocabularyService;

    private ChatTurnConfig config;
    private DeviceDocumentFilter filter;

    @BeforeEach
    void setUp() {
        config = new ChatTurnConfig();
        config.getDeviceAwareRetrieval().setEnabled(true);
        config.getDeviceAwareRetrieval().setEmptyStrategy("empty");
        filter = new DeviceDocumentFilter(vocabularyService, config);
    }

    @Test
    @DisplayName("保留匹配设备与无标签文档，过滤其他设备")
    void keepsMatchingAndUntagged() {
        KbDocumentResponse mounter = doc(1L);
        KbDocumentResponse printer = doc(2L);
        KbDocumentResponse untagged = doc(3L);
        when(vocabularyService.deviceTagsOfDocuments(any())).thenReturn(Map.of(
                1L, Set.of("西门子TX及SX贴片机"),
                2L, Set.of("GKG印刷机"),
                3L, Set.of()));

        List<KbDocumentResponse> result = filter.filter(
                List.of(mounter, printer, untagged),
                new DeviceIntent(true, Set.of("西门子TX及SX贴片机"), false));

        assertEquals(2, result.size());
        assertEquals(1L, result.get(0).getDocumentId());
        assertEquals(3L, result.get(1).getDocumentId());
    }

    @Test
    @DisplayName("全部不匹配且 empty 策略返回空")
    void emptyStrategyReturnsEmpty() {
        when(vocabularyService.deviceTagsOfDocuments(any())).thenReturn(Map.of(
                2L, Set.of("GKG印刷机")));

        List<KbDocumentResponse> result = filter.filter(
                List.of(doc(2L)),
                new DeviceIntent(true, Set.of("西门子TX及SX贴片机"), false));

        assertEquals(0, result.size());
    }

    @Test
    @DisplayName("fallback 策略回退未过滤结果")
    void fallbackStrategyReturnsOriginal() {
        config.getDeviceAwareRetrieval().setEmptyStrategy("fallback");
        when(vocabularyService.deviceTagsOfDocuments(any())).thenReturn(Map.of(
                2L, Set.of("GKG印刷机")));

        List<KbDocumentResponse> result = filter.filter(
                List.of(doc(2L)),
                new DeviceIntent(true, Set.of("西门子TX及SX贴片机"), false));

        assertEquals(1, result.size());
        assertEquals(2L, result.get(0).getDocumentId());
    }

    @Test
    @DisplayName("未识别设备时不过滤")
    void noIntentNoFilter() {
        List<KbDocumentResponse> docs = List.of(doc(1L), doc(2L));
        List<KbDocumentResponse> result = filter.filter(docs, DeviceIntent.none());
        assertEquals(2, result.size());
    }

    private static KbDocumentResponse doc(Long documentId) {
        KbDocumentResponse response = new KbDocumentResponse();
        response.setDocumentId(documentId);
        response.setTitle("doc-" + documentId);
        return response;
    }
}
