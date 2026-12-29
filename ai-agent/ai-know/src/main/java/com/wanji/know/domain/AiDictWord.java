package com.wanji.know.domain;


import com.baomidou.mybatisplus.annotation.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 字典词条实体类
 * 对应表名：ai_agent.ai_dict_word
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_dict_word")
public class AiDictWord implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 自增主键
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * Elasticsearch 索引别名
     */
    @NotBlank(message = "索引别名不能为空")
    private String indexName;

    /**
     * 词条
     */
    @NotBlank(message = "词条不能为空")
    private String word;

    /**
     * 类型：1=扩展词, 2=停用词
     */
    @NotNull(message = "类型不能为空")
    private Integer type;

    /**
     * 备注
     */
    private String remark;

    /**
     * 创建者
     */
    private String createBy;

    /**
     * 更新者
     */
    private String updateBy;

    /**
     * 创建时间
     * fill = FieldFill.INSERT 表示在插入时自动填充（需配置 MyBatis Plus 处理器）
     */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /**
     * 更新时间
     * fill = FieldFill.INSERT_UPDATE 表示在插入和更新时自动填充
     */
    @TableField(fill = FieldFill.UPDATE)
    private LocalDateTime updatedTime;
}
