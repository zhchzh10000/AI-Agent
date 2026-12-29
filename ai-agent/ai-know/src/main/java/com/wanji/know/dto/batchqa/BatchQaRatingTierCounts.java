package com.wanji.know.dto.batchqa;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/** 与智能体打分统计分段一致：6 分以下 / 6–8 / 9–10 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "批量评测评分分档计数")
public class BatchQaRatingTierCounts implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "6 分以下（不满意）")
    private int below6;

    @Schema(description = "6–8 分（满意）")
    private int range6to8;

    @Schema(description = "9–10 分（特别满意）")
    private int range9to10;
}
