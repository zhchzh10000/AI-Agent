package com.wanji.know.chat.template;

import lombok.Builder;
import lombok.Value;

/**
 * 从附件模板中抽取的待填字段。
 */
@Value
@Builder
public class TemplateField {
    /** 字段标识/占位符原文，如 {项目名称} */
    String key;
    /** 字段可读名称，用于检索 query 与展示，如「项目名称」 */
    String label;
    /** 字段在模板中的上下文片段，辅助检索 */
    String context;
    /** 字段类型：placeholder / table_cell / blank_line 等 */
    String type;
}
