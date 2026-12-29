package com.wanji.know.chat;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 附件处理结果摘要：供 SSE {@code attachment_summary} 事件回显前端，让用户看到
 * 「附件共多少字 / 实际送入模型多少 / 是否被切片截断 / 整个 prompt 多大」。
 * <p>
 * 不落库——仅在当轮流式期间推前端，历史消息不回显（摘要价值集中在当前轮的等待透明化）。
 */
@Value
@Builder
public class AttachmentProcessingSummary {

    /** 附件数 */
    int count;

    /** 原始附件总字数（切片/截断前） */
    int originalTotalChars;

    /** 实际送入模型的附件字数（切片/截断后） */
    int effectiveTotalChars;

    /** 整个 prompt 字数 = systemBase + retrievalContextBlock（与 done 日志口径一致） */
    int promptChars;

    /** 是否触发「按问题抽取相关片段」降级（attachmentSnippetSelector.selectForPrompt） */
    boolean snipped;

    /** 是否因预算截断（部分保留） */
    boolean truncated;

    /** 每个文件明细 */
    List<FileStat> files;

    @Value
    @Builder
    public static class FileStat {
        /** 文件名 */
        String name;
        /** 原始字数（切片前） */
        int originalChars;
        /** 实际送入字数（切片/截断后） */
        int effectiveChars;
        /** 该文件是否被切片降级 */
        boolean snipped;
    }
}
