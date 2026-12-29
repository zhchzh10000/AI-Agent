package com.wanji.know.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.domain.BatchQaItem;
import com.wanji.know.domain.BatchQaRun;
import com.wanji.know.dto.batchqa.BatchQaCompareGroupVO;
import com.wanji.know.dto.batchqa.BatchQaTaskRatingStatsVO;

import java.util.List;

public interface IBatchQaRunService extends IService<BatchQaRun> {

    Long startRun(Long taskId);

    BatchQaRun getRun(Long runId);

    IPage<BatchQaRun> pageRuns(Page<BatchQaRun> page, Long taskId);

    void requestCancel(Long runId);

    /** 删除执行记录及其明细；排队中或运行中不允许删除 */
    void deleteRun(Long runId);

    /** 重试执行记录中失败/超时的明细，返回执行记录 id */
    Long retryFailedItems(Long runId);

    IPage<BatchQaItem> pageItems(Page<BatchQaItem> page, Long runId);

    String exportLongCsv(List<Long> runIds);

    /** {@code runIds} 顺序即合并导出槽位顺序 */
    String exportMergedWideCsv(List<Long> runIds);

    /** 单条执行记录宽表：每题一行，列 答案_&lt;模型slug&gt;、状态_*（需求 §7.4 / §12.3） */
    String exportWideCsv(Long runId);

    /**
     * 任务维度：所有已评分明细的满意度分档统计（全量 / 联网 / 仅知识库）
     */
    BatchQaTaskRatingStatsVO getTaskRatingStats(Long taskId);

    /**
     * 对比评分：按勾选顺序的执行记录，与 {@link #exportMergedWideCsv(List)} 相同按题目行号对齐多路回答。
     */
    List<BatchQaCompareGroupVO> buildCompareRatingData(List<Long> runIdsInOrder);
}
