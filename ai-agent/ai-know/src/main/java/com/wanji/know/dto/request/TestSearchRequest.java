package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
@Schema(description = "搜索知识库请求参数")
public class TestSearchRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "知识库索引")
    @NotNull(message = "知识库索引不能为空")
    private List<String> indexNames;


    @Schema(description = "搜索内容")
    @NotBlank(message = "搜索内容不能为空")
    private String content;
}
