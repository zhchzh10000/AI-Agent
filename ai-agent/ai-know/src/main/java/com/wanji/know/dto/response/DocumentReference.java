package com.wanji.know.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 文档引用（用于聊天消息中的 references）
 * 知识库文档：documentId/documentName/snippet；
 * 联网检索来源：url/title、sourceType="web"
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DocumentReference implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String documentId;
    private String documentName;
    private String snippet;
    /** 联网检索来源的原文链接 */
    private String url;
    /** 联网来源使用 title 时前端可映射为 documentName */
    private String title;
    /** 来源类型：web=联网检索 */
    private String sourceType;
}
