package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 直接搜索知识库请求参数（不绑定智能体，默认全知识库匹配）
 * 
 * @author wanji
 */
@Data
@Schema(description = "直接搜索知识库请求参数")
public class DirectSearchRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "搜索内容/用户问题", example = "如何配置数据库连接")
    @NotBlank(message = "搜索内容不能为空")
    private String question;

    @Schema(description = "搜索类型：embed(向量搜索) 或 hybrid(混合搜索)，默认为embed", example = "embed")
    private String searchType = "embed";
}
