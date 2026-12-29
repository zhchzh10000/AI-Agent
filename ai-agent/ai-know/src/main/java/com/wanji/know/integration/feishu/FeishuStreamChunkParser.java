package com.wanji.know.integration.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

/**
 * 解析 {@code streamChatWithMetadata} 的 chunk / stage 事件 payload。
 */
public final class FeishuStreamChunkParser {

    private FeishuStreamChunkParser() {}

    public static String extractChunkText(String dataJson) {
        if (StrUtil.isBlank(dataJson)) {
            return "";
        }
        try {
            JSONObject o = JSONUtil.parseObj(dataJson);
            String c = o.getStr("content");
            return c != null ? c : "";
        } catch (Exception e) {
            return "";
        }
    }
}
