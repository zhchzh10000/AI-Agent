package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.*;
import com.wanji.common.core.domain.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 文档分块表
 */
@EqualsAndHashCode(callSuper = false)
@Schema(description = "AI 文档分块表")
@Data
@AllArgsConstructor
@NoArgsConstructor
@TableName(value = "ai_chunks")
public class AiChunks extends BaseEntity implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键ID（数据库自增ID）
     */
    @TableId(value = "id", type = IdType.AUTO)
    @Schema(description = "主键ID（数据库自增ID）")
    private Long id;

    /**
     * 所属文档ID，关联 ai_documents.id
     */
    @TableField(value = "document_id")
    @Schema(description = "所属文档ID，关联 ai_documents.id")
    private Long documentId;

    /**
     * 页码，从1开始；纯文本建议设为1
     */
    @TableField(value = "page_number")
    @Schema(description = "页码，从1开始；纯文本建议设为1")
    private Integer pageNumber;

    /**
     * 带格式的文本内容（如HTML、Markdown等）
     */
    @TableField(value = "content_formatted")
    @Schema(description = "带格式的文本内容（如HTML、Markdown等）")
    private String contentFormatted;

    /**
     * 纯文本内容（无格式，用于搜索和embedding）
     */
    @TableField(value = "content_plain")
    @Schema(description = "纯文本内容（无格式，用于搜索和embedding）")
    private String contentPlain;

    /**
     * Elasticsearch 中对应的文档ID，用于增量同步与回查
     */
    @TableField(value = "es_doc_id")
    @Schema(description = "Elasticsearch 中对应的文档ID，用于增量同步与回查")
    private String esDocId;


    /**
     * 逻辑删除字段：deleted_at（时间戳，单位：毫秒）
     * - 未删除：0
     * - 已删除：当前时间戳（如 UNIX_TIMESTAMP() * 1000）
     */
    @TableLogic(
            value = "0",
            delval = "UNIX_TIMESTAMP(NOW(3)) * 1000"
    )
    @TableField(value = "deleted")
    @Schema(description = "逻辑删除标志：0=未删除，1=已删除")
    private Long deleted;
}