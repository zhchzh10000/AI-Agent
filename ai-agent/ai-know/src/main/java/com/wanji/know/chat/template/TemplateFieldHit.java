package com.wanji.know.chat.template;

import com.wanji.know.dto.response.KbDocumentResponse;
import lombok.Builder;
import lombok.Value;

/**
 * 模板字段检索命中结果：供 SSE retrieval_done 回传前端渲染字段命中清单。
 */
@Value
@Builder
public class TemplateFieldHit {
    /** 字段可读名称 */
    String label;
    /** 是否命中知识库资料 */
    boolean hit;
    /** 命中的来源文档标题（未命中为空） */
    String sourceDocTitle;
    /** 命中的相关段落片段（截断，供前端预览/模型参照） */
    String snippet;
    /** 原始字段定义 */
    TemplateField field;

    public static TemplateFieldHit miss(TemplateField field) {
        return TemplateFieldHit.builder()
                .label(field.getLabel())
                .hit(false)
                .field(field)
                .build();
    }

    public static TemplateFieldHit hit(TemplateField field, KbDocumentResponse doc, String snippet) {
        return TemplateFieldHit.builder()
                .label(field.getLabel())
                .hit(true)
                .sourceDocTitle(doc != null ? doc.getTitle() : null)
                .snippet(snippet)
                .field(field)
                .build();
    }
}
