package com.wanji.know.integration.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

/**
 * 飞书 CardKit / IM 流式回复顶部「处理进度」文案（与 {@link com.wanji.know.service.impl.AiChatServiceImpl#streamChatWithMetadata} 的 stage 事件对齐）。
 */
public final class FeishuStreamProgressMarkdown {

    private final boolean webSearchEnabled;

    private boolean kbSearching;
    private boolean webSearching;
    private int kbCount = -1;
    private int webCount = -1;
    private boolean generating;
    private boolean hiddenAfterLlm;

    public FeishuStreamProgressMarkdown(boolean webSearchEnabled) {
        this.webSearchEnabled = webSearchEnabled;
    }

    public void applyStageDataJson(String dataJson) {
        if (StrUtil.isBlank(dataJson)) {
            return;
        }
        try {
            JSONObject o = JSONUtil.parseObj(dataJson);
            String step = o.getStr("step");
            if (StrUtil.isBlank(step)) {
                return;
            }
            if ("knowledge_retrieval".equals(step)) {
                kbSearching = true;
            } else if ("web_retrieval".equals(step)) {
                webSearching = true;
            } else if ("retrieval_done".equals(step)) {
                kbSearching = false;
                webSearching = false;
                Integer k = o.getInt("kbCount");
                Integer w = o.getInt("webCount");
                kbCount = k != null ? k : 0;
                webCount = w != null ? w : 0;
            } else if ("generating".equals(step)) {
                generating = true;
            }
        } catch (Exception ignored) {
            /* ignore malformed stage payloads */
        }
    }

    /** 收到首个大模型文本 chunk 后隐藏进度条，避免遮挡正文。 */
    public void hideAfterFirstLlmChunk() {
        hiddenAfterLlm = true;
    }

    /**
     * 返回块引用风格的进度 Markdown；无内容时返回空串。
     */
    public String toBannerMarkdown() {
        if (hiddenAfterLlm) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("> **处理进度**\n");
        String kbLine = kbSearching ? "知识库搜索中…" : (kbCount >= 0 ? ("已检索知识库 **" + kbCount + "** 个文件") : null);
        if (kbLine != null) {
            sb.append("> · ").append(kbLine).append("\n");
        }
        if (webSearchEnabled) {
            String webLine = webSearching ? "网络资源搜索中…"
                    : (webCount >= 0 ? ("已检索网络 **" + webCount + "** 条资源") : null);
            if (webLine != null) {
                sb.append("> · ").append(webLine).append("\n");
            }
        }
        if (generating) {
            sb.append("> · 大模型回答中…\n");
        }
        return sb.toString();
    }
}
