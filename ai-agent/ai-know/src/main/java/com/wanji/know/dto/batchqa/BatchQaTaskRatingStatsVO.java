package com.wanji.know.dto.batchqa;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 某任务下所有已评分明细的分布（全量 / 联网 / 仅知识库），与智能体卡片打分统计字段对齐。
 */
@Data
@Schema(description = "批量评测任务评分分布")
public class BatchQaTaskRatingStatsVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "总计（已评分条数的三档分布）")
    private BatchQaRatingTierCounts total;

    @Schema(description = "联网开启的已评分明细")
    private BatchQaRatingTierCounts webSearchScore;

    @Schema(description = "未开启联网（仅知识库检索）的已评分明细")
    private BatchQaRatingTierCounts knowledgeBaseScore;
}
