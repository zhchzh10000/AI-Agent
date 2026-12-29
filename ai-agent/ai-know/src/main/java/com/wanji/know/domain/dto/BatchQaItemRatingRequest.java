package com.wanji.know.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class BatchQaItemRatingRequest {

    @NotNull(message = "评分不能为空")
    @Min(value = 1, message = "评分范围为 1～10")
    @Max(value = 10, message = "评分范围为 1～10")
    private Integer ratingScore;

    @Size(max = 2000, message = "备注过长")
    private String ratingComment;
}
