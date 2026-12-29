package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
@Schema(description = "搜索知识库请求参数")
public class SearchRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "智能体唯一标识")
    @NotBlank(message = "uniqueKey不能为空")
    private String uniqueKey;


    @Schema(description = "搜索内容")
    @NotBlank(message = "搜索内容不能为空")
    private String content;
}
