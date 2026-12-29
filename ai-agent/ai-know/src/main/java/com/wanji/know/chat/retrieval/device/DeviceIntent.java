package com.wanji.know.chat.retrieval.device;

import java.util.Collections;
import java.util.Set;

/**
 * 本轮用户问题中的设备意图。
 *
 * @param matched    是否识别到设备
 * @param devices    命中的设备标签（如「西门子TX及SX贴片机」「GKG印刷机」）
 * @param comparison 是否多设备对比问法（此时不做 query 扩展，只做并集过滤）
 */
public record DeviceIntent(boolean matched, Set<String> devices, boolean comparison) {

    public static DeviceIntent none() {
        return new DeviceIntent(false, Collections.emptySet(), false);
    }

    public boolean hasDevice() {
        return matched && devices != null && !devices.isEmpty();
    }
}
