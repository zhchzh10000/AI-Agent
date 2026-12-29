package com.wanji.know.chat.retrieval.device;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("DeviceVocabularyService 设备标签识别")
class DeviceVocabularyServiceTest {

    @Test
    @DisplayName("设备形态标签命中")
    void recognizesDeviceTags() {
        assertTrue(DeviceVocabularyService.isDeviceTag("西门子TX及SX贴片机"));
        assertTrue(DeviceVocabularyService.isDeviceTag("GKG印刷机"));
        assertTrue(DeviceVocabularyService.isDeviceTag("DEK印刷机"));
        assertTrue(DeviceVocabularyService.isDeviceTag("JT回流炉"));
        assertTrue(DeviceVocabularyService.isDeviceTag("德律AOI"));
    }

    @Test
    @DisplayName("泛化标签与分类标签不命中")
    void ignoresGenericTags() {
        assertFalse(DeviceVocabularyService.isDeviceTag("SMT设备"));
        assertFalse(DeviceVocabularyService.isDeviceTag("视觉相机类"));
        assertFalse(DeviceVocabularyService.isDeviceTag("人员操作类"));
        assertFalse(DeviceVocabularyService.isDeviceTag(""));
    }
}
