package com.wanji.know.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 知识库文档列表查询上下文（须在 startPage 之前解析，避免 PageHelper 被前置查询消费）
 */
@Data
@AllArgsConstructor
public class KnowledgeDocumentListContext {

    /** 他部门共享只读：仅展示可用文档 */
    private boolean sharedReadonly;

    /** 为 true 时仅展示可用 + 本人提交的文档 */
    private boolean restrictToOwnAndEnabled;
}
