package com.wanji.know.dto.batchqa;

import lombok.Data;

import java.util.List;

/**
 * 同一题目行号下，多条执行记录展开的对比条目（对齐合并宽表按 seq 与各 run 顺序）
 */
@Data
public class BatchQaCompareGroupVO {

    private Integer seq;
    private String question;
    /** 不同执行中该行的题干不完全一致时为 true，前端可提示 */
    private boolean questionMismatch;
    private List<BatchQaCompareVariantVO> variants;
}
