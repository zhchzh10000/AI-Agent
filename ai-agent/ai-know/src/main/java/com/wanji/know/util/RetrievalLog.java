package com.wanji.know.util;

import cn.hutool.core.util.StrUtil;

/**
 * 检索链路统一日志格式：前缀 + 摘要字段，避免各层重复打印完整 query / 索引列表。
 * <p>
 * 约定前缀：{@code [Pipeline]} 回合编排 · {@code [AttachmentRetrieval]} 附件 query ·
 * {@code [KB]} 业务层组装 · {@code [Hybrid]} ES 混合检索 · {@code [WorkingSet]} 追问补拉 ·
 * {@code [Web]} 联网 · {@code [Context]} 上下文预算 · {@code [TurnPlanner]}/{@code [QueryRewrite]} 规划。
 */
public final class RetrievalLog {

    private RetrievalLog() {
    }

    public static String brief(String text) {
        return brief(text, 80);
    }

    public static String brief(String text, int maxLen) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        String t = text.trim();
        // 避免对超大 OCR 全文做正则归一化（附件场景 kbQuery 可达数万字符）
        if (t.length() > maxLen * 4) {
            t = t.substring(0, maxLen * 4);
        }
        t = t.replaceAll("\\s+", " ");
        if (t.length() <= maxLen) {
            return t;
        }
        return t.substring(0, Math.max(0, maxLen - 3)) + "...";
    }

    /** 日志专用：只取头部字符，不对全文做正则（避免大 OCR 拖慢 info 日志）。 */
    public static String logPreview(String text, int maxLen) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        String t = text.trim();
        int n = Math.min(t.length(), maxLen);
        String head = t.substring(0, n).replace('\n', ' ').replace('\r', ' ');
        return t.length() > maxLen ? head + "..." : head;
    }

    public static long msSince(long startNano) {
        return (System.nanoTime() - startNano) / 1_000_000L;
    }
}
