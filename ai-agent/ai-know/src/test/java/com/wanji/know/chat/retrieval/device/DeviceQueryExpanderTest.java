package com.wanji.know.chat.retrieval.device;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("DeviceQueryExpander 查询扩展")
class DeviceQueryExpanderTest {

    private final DeviceQueryExpander expander = new DeviceQueryExpander();

    @Test
    @DisplayName("单设备追加设备全称")
    void expandsSingleDevice() {
        String result = expander.expand("贴片机mark点无法识别",
                new DeviceIntent(true, Set.of("西门子TX及SX贴片机"), false));
        assertEquals("贴片机mark点无法识别 西门子TX及SX贴片机", result);
    }

    @Test
    @DisplayName("已包含设备全称不重复追加")
    void doesNotDuplicateDevice() {
        String query = "西门子TX及SX贴片机mark点无法识别";
        String result = expander.expand(query,
                new DeviceIntent(true, Set.of("西门子TX及SX贴片机"), false));
        assertEquals(query, result);
    }

    @Test
    @DisplayName("多设备对比不扩展")
    void doesNotExpandComparison() {
        String query = "贴片机和印刷机mark点区别";
        String result = expander.expand(query,
                new DeviceIntent(true, Set.of("西门子TX及SX贴片机", "GKG印刷机"), true));
        assertEquals(query, result);
    }

    @Test
    @DisplayName("未识别设备不扩展")
    void doesNotExpandWithoutIntent() {
        String query = "mark点无法识别";
        assertEquals(query, expander.expand(query, DeviceIntent.none()));
    }
}
