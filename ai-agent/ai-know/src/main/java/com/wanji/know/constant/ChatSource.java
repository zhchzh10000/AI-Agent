package com.wanji.know.constant;

import cn.hutool.core.util.StrUtil;

/**
 * 聊天会话/反馈来源：平台、飞书、工单（CRM）。
 */
public enum ChatSource {

    PLATFORM("platform"),
    FEISHU("feishu"),
    TICKET("ticket"),
    /** 三方 API 入口：复用发布详情页接入流程 */
    API("api"),
    /** 工作台/工作模式 */
    WORKBENCH("workbench"),
    /** 聊天定时任务固定会话 */
    SCHEDULE("schedule");

    private final String code;

    ChatSource(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static ChatSource fromCode(String code) {
        if (code == null) {
            return PLATFORM;
        }
        for (ChatSource s : values()) {
            if (s.code.equalsIgnoreCase(code)) {
                return s;
            }
        }
        return PLATFORM;
    }

    public static String resolveForRequest(String chatSource, String externalChannelType) {
        if (StrUtil.isNotBlank(chatSource)) {
            return fromCode(chatSource).getCode();
        }
        if (externalChannelType != null && "feishu".equalsIgnoreCase(externalChannelType.trim())) {
            return FEISHU.getCode();
        }
        return PLATFORM.getCode();
    }
}
