package com.wanji.know.chat.citation;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单条句级引用：一句话可能依据多篇文档，故为列表。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CitationRef {

    /** 文档编号（1-based，即模型标注的 [N] 中的 N） */
    private Integer docIndex;

    /** 知识库文档 id */
    private String documentId;

    /** 知识库文档名（对应 prompt 中的【文档N】标题） */
    private String documentName;

    /** 知识库原文（经去标题前缀 + 截前 300 字） */
    private String quote;

    /** 页码 */
    private Integer pageNumber;
}
