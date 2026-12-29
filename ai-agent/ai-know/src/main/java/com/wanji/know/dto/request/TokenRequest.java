package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "分词请求参数")
public class TokenRequest {

    /**
     * 索引名称
     */
    @NotNull(message = "索引名称不能为空")
    @Schema(description = "索引名称")
    private List<String> indexName;

    /**
     * 待分词的文本
     */
    @NotBlank(message = "待分词文本不能为空")
    @Schema(description = "待分词的文本")
    private String text;
}
