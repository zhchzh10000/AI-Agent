package com.wanji.know.domain;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.wanji.know.constant.EsConstants;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;
import org.springframework.data.elasticsearch.annotations.KnnSimilarity;

import static com.wanji.know.constant.EsConstants.EMBEDDING_DIMS;

@Data
// 注解中的 indexName 仅作为 fallback 或 mapping 模板参考，运行时优先使用 IndexCoordinates
@Document(indexName = "kb_placeholder")
@JsonIgnoreProperties(ignoreUnknown = true)
public class KbDocument {

    /**
     * 文档 id
     */
    @Id
    private String id;

    /**
     * 文档内容（保留但不索引，仅存储）
     */
    @Field(name = "content", type = FieldType.Text, analyzer = EsConstants.IK_MAX_WORD_CUSTOM, searchAnalyzer = EsConstants.IK_SMART_CUSTOM)
    @NotBlank(message = "内容不能为空")
    private String content;

    /**
     * 页码，从1开始；纯文本建议设为1
     */
    @Field(name = "page_number", type = FieldType.Integer)
    @Schema(description = "页码，从1开始；纯文本建议设为1")
    @JsonProperty("page_number")
    @JsonAlias("page_number")
    private Integer pageNumber;


    /**
     * 文档状态：enabled=启用，disabled=禁用
     */
    @Field(name = "status", type = FieldType.Keyword)
    @Schema(description = "文档状态：enabled=启用，disabled=禁用")
    private String status;

    /**
     * 设置相似度函数
     * dot_product（点积，适用于归一化后的向量，此时等价于余弦相似度）
     * l2_norm（欧氏距离）
     * cosine（余弦相似度，某些版本支持）
     */
    @Field(name = "embedding", type = FieldType.Dense_Vector, dims = EMBEDDING_DIMS, knnSimilarity = KnnSimilarity.DOT_PRODUCT)
    private float[] embedding;
}
