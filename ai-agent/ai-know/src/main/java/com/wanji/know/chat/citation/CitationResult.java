package com.wanji.know.chat.citation;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 句末溯源解析结果。
 */
@Value
@Builder
public class CitationResult {

    /** 清洗后正文（去掉全部 [N] 标注，保留句子、标点、code 与 thinking 块）。 */
    String cleanContent;

    /**
     * 句级引用列表；无合法标注时为空（降级为现状）。
     * <p>注意：其 offset 以「最终回答正文」为基准（{@link #cleanContent} 剥掉 thinking 块后 trim），
     * 而非 {@link #cleanContent} 本身。</p>
     */
    List<SentenceRef> sentenceRefs;
}
