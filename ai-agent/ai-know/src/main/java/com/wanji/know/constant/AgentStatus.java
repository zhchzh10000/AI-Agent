package com.wanji.know.constant;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 智能体状态 状态：发布（open）、未发布(close)
 *
 */
@Getter
@AllArgsConstructor
public enum AgentStatus {


    /**
     * 发布
     */
    OPEN("open"),

    /**
     * 未发布
     */
    CLOSE("close");

    private final String status;

    public static AgentStatus fromStatus(String status) {
        for (AgentStatus value : values()) {
            if (value.status.equals(status)) {
                return value;
            }
        }
        throw new IllegalArgumentException("无效的发布状态：" + status);
    }
}
