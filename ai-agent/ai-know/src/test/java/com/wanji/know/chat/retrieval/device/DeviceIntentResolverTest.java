package com.wanji.know.chat.retrieval.device;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DeviceIntentResolver 设备意图识别")
class DeviceIntentResolverTest {

    @Mock
    private DeviceVocabularyService vocabularyService;

    @InjectMocks
    private DeviceIntentResolver resolver;

    private void vocabulary(String... devices) {
        when(vocabularyService.devicesForKnowledgeIds(any())).thenReturn(List.of(devices));
    }

    @Test
    @DisplayName("贴片机后缀命中西门子贴片机")
    void suffixMatchesMounter() {
        vocabulary("西门子TX及SX贴片机", "GKG印刷机");
        DeviceIntent intent = resolver.resolve("贴片机的mark点无法识别", List.of(1L));
        assertTrue(intent.hasDevice());
        assertEquals(1, intent.devices().size());
        assertTrue(intent.devices().contains("西门子TX及SX贴片机"));
    }

    @Test
    @DisplayName("泛化问题不启用")
    void genericQuestionNoIntent() {
        vocabulary("西门子TX及SX贴片机", "GKG印刷机");
        DeviceIntent intent = resolver.resolve("mark点无法识别", List.of(1L));
        assertFalse(intent.hasDevice());
    }

    @Test
    @DisplayName("印刷机后缀命中多个品牌")
    void suffixMatchesPrinters() {
        vocabulary("GKG印刷机", "DEK印刷机", "西门子TX及SX贴片机");
        DeviceIntent intent = resolver.resolve("印刷机Mark点照偏", List.of(1L));
        assertTrue(intent.hasDevice());
        assertEquals(2, intent.devices().size());
        assertTrue(intent.devices().contains("GKG印刷机"));
        assertTrue(intent.devices().contains("DEK印刷机"));
    }

    @Test
    @DisplayName("多设备对比问题标记 comparison")
    void comparisonQuestion() {
        vocabulary("GKG印刷机", "西门子TX及SX贴片机");
        DeviceIntent intent = resolver.resolve("贴片机和印刷机mark点有什么区别", List.of(1L));
        assertTrue(intent.hasDevice());
        assertEquals(2, intent.devices().size());
        assertTrue(intent.comparison());
    }

    @Test
    @DisplayName("SMT设备等泛化词不命中")
    void genericDeviceWordNoIntent() {
        vocabulary("西门子TX及SX贴片机", "GKG印刷机");
        DeviceIntent intent = resolver.resolve("SMT设备报警怎么处理", List.of(1L));
        assertFalse(intent.hasDevice());
    }

    @Test
    @DisplayName("品牌词命中")
    void brandMatches() {
        vocabulary("西门子TX及SX贴片机", "GKG印刷机");
        DeviceIntent intent = resolver.resolve("西门子吸嘴脏污", List.of(1L));
        assertTrue(intent.hasDevice());
        assertTrue(intent.devices().contains("西门子TX及SX贴片机"));
    }

    @Test
    @DisplayName("知识库没有设备标签时不启用")
    void noDeviceTagsNoIntent() {
        when(vocabularyService.devicesForKnowledgeIds(any())).thenReturn(List.of());
        DeviceIntent intent = resolver.resolve("贴片机mark点无法识别", List.of(1L));
        assertFalse(intent.hasDevice());
    }
}
