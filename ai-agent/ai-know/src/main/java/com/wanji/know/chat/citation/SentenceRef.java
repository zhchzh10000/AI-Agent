package com.wanji.know.chat.citation;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 一个带引用标注的句子；连续引用同一组文档的相邻句子会被合并为一条（区间形态）。
 * <p>
 * {@code startOffset}/{@code endOffset} 为<b>最终回答正文</b>中的字符起止偏移：正文 =
 * 原始 content 非贪婪剥掉全部 {@code <thinking>…</thinking>} 块后再 trim，并已去掉 {@code [N]} 标注。
 * 前端据此精确把正文切段、在句末内联渲染「原文」块，不依赖文本模糊匹配；切段前须使用同一正文口径
 * （先剥思考块、再 trim），或先按 {@code sentenceText} 反查校验。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SentenceRef {

    /** 句子文本（取自最终回答正文，不含 [N] 标注、不含 thinking）；合并时为多条相邻同源句子连同其间隔空白的连续正文 */
    private String sentenceText;

    /** 该区间在最终回答正文中的起始字符偏移（含，0-based） */
    private Integer startOffset;

    /** 该区间在最终回答正文中的结束字符偏移（含，闭区间；闭区间长度 = endOffset - startOffset + 1） */
    private Integer endOffset;

    /** 该句引用的知识库原文列表（一句可多标 [1][3]） */
    private List<CitationRef> citations;
}
