package com.wanji.web.controller.know;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.domain.BatchQaItem;
import com.wanji.know.domain.BatchQaRun;
import com.wanji.know.domain.BatchQaTask;
import com.wanji.know.domain.dto.BatchQaItemRatingRequest;
import com.wanji.know.dto.batchqa.BatchQaCompareGroupVO;
import com.wanji.know.dto.batchqa.BatchQaTaskCreateRequest;
import com.wanji.know.dto.batchqa.BatchQaTaskRatingStatsVO;
import com.wanji.know.service.IBatchQaItemRatingService;
import com.wanji.know.service.IBatchQaRunService;
import com.wanji.know.service.IBatchQaTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 批量测试问答（评测）
 */
@Tag(name = "批量评测问答")
@RestController
@RequiredArgsConstructor
@RequestMapping("/know/batch-qa")
public class BatchQaController extends BaseController {

    private final IBatchQaTaskService batchQaTaskService;
    private final IBatchQaRunService batchQaRunService;
    private final IBatchQaItemRatingService batchQaItemRatingService;

    @Operation(summary = "创建任务")
    @PostMapping("/tasks")
    public AjaxResult createTask(@Valid @RequestBody BatchQaTaskCreateRequest req) {
        return success(batchQaTaskService.createTask(req));
    }

    @Operation(summary = "更新任务（无排队中/进行中的执行时允许）")
    @PutMapping("/tasks/{taskId}")
    public AjaxResult updateTask(@PathVariable Long taskId, @Valid @RequestBody BatchQaTaskCreateRequest req) {
        batchQaTaskService.updateTask(taskId, req);
        return success();
    }

    @Operation(summary = "任务详情")
    @GetMapping("/tasks/{taskId}")
    public AjaxResult getTask(@PathVariable Long taskId) {
        BatchQaTask t = batchQaTaskService.getTask(taskId);
        return t == null ? error("任务不存在") : success(t);
    }

    @Operation(summary = "任务已评分明细满意度分布（全量/联网/知识库）")
    @GetMapping("/tasks/{taskId}/rating-stats")
    public AjaxResult taskRatingStats(@PathVariable Long taskId) {
        BatchQaTaskRatingStatsVO vo = batchQaRunService.getTaskRatingStats(taskId);
        return success(vo);
    }

    @Operation(summary = "任务分页列表（可选 name 名称筛选；仅传 limit 时兼容旧版）")
    @GetMapping("/tasks")
    public AjaxResult listTasks(@RequestParam(required = false) Long pageNum,
            @RequestParam(required = false) Long pageSize,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer limit) {
        boolean paged = pageNum != null || pageSize != null
                || (name != null && !name.trim().isEmpty());
        if (!paged) {
            return success(batchQaTaskService.listRecent(limit == null ? 50 : limit));
        }
        long pn = Math.max(1, pageNum == null ? 1 : pageNum);
        long ps = Math.max(1, Math.min(pageSize == null ? 20 : pageSize, 200));
        Page<BatchQaTask> p = new Page<>(pn, ps);
        return success(batchQaTaskService.pageTasks(p, name));
    }

    @Operation(summary = "删除任务（逻辑删除；存在排队中/进行中的执行时不可删）")
    @DeleteMapping("/tasks/{taskId}")
    public AjaxResult deleteTask(@PathVariable Long taskId) {
        batchQaTaskService.deleteTask(taskId);
        return success();
    }

    @Operation(summary = "发起执行（异步）")
    @PostMapping("/tasks/{taskId}/runs")
    public AjaxResult startRun(@PathVariable Long taskId) {
        return success(batchQaRunService.startRun(taskId));
    }

    @Operation(summary = "执行记录详情")
    @GetMapping("/runs/{runId}")
    public AjaxResult getRun(@PathVariable Long runId) {
        BatchQaRun r = batchQaRunService.getRun(runId);
        return r == null ? error("执行记录不存在") : success(r);
    }

    @Operation(summary = "分页执行记录")
    @GetMapping("/runs")
    public AjaxResult pageRuns(@RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Long taskId) {
        Page<BatchQaRun> p = new Page<>(pageNum, pageSize);
        return success(batchQaRunService.pageRuns(p, taskId));
    }

    @Operation(summary = "请求终止执行")
    @PostMapping("/runs/{runId}/cancel")
    public AjaxResult cancelRun(@PathVariable Long runId) {
        batchQaRunService.requestCancel(runId);
        return success();
    }

    @Operation(summary = "重试执行记录中的失败/超时明细")
    @PostMapping("/runs/{runId}/retry-failed")
    public AjaxResult retryFailed(@PathVariable Long runId) {
        return success(batchQaRunService.retryFailedItems(runId));
    }

    @Operation(summary = "删除执行记录（含明细；排队中/运行中不可删）")
    @DeleteMapping("/runs/{runId}")
    public AjaxResult deleteRun(@PathVariable Long runId) {
        batchQaRunService.deleteRun(runId);
        return success();
    }

    @Operation(summary = "分页执行明细")
    @GetMapping("/runs/{runId}/items")
    public AjaxResult pageItems(@PathVariable Long runId,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        Page<BatchQaItem> p = new Page<>(pageNum, pageSize);
        return success(batchQaRunService.pageItems(p, runId));
    }

    @Operation(summary = "对比评分数据（多执行记录按题目行号对齐，含已有评分）")
    @PreAuthorize("@ss.hasPermi('know:batchQa:list')")
    @PostMapping("/compare-rating")
    public AjaxResult compareRating(@RequestBody List<Long> runIdsInOrder) {
        List<BatchQaCompareGroupVO> groups = batchQaRunService.buildCompareRatingData(runIdsInOrder);
        return success(groups);
    }

    @Operation(summary = "保存单条明细人工评分（1～10 分，与强反馈档位一致）")
    @PreAuthorize("@ss.hasPermi('know:batchQa:list')")
    @PutMapping("/items/{itemId}/rating")
    public AjaxResult saveItemRating(@PathVariable Long itemId, @Valid @RequestBody BatchQaItemRatingRequest body) {
        batchQaItemRatingService.saveRating(itemId, body, getUsername());
        return success();
    }

    @Operation(summary = "单条执行记录宽表 CSV（每题一行，多模型分列）")
    @PostMapping("/export/wide")
    public ResponseEntity<byte[]> exportWide(@RequestBody List<Long> runIds) {
        if (runIds == null || runIds.size() != 1) {
            return ResponseEntity.badRequest().build();
        }
        String csv = batchQaRunService.exportWideCsv(runIds.get(0));
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=batch_qa_wide.csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }

    @Operation(summary = "导出长表 CSV（单条或合并）")
    @PostMapping("/export/long")
    public ResponseEntity<byte[]> exportLong(@RequestBody List<Long> runIds) {
        String csv = batchQaRunService.exportLongCsv(runIds);
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=batch_qa_long.csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }

    @Operation(summary = "合并宽表 CSV（多执行记录按题一行）")
    @PostMapping("/export/merged-wide")
    public ResponseEntity<byte[]> exportMergedWide(@RequestBody List<Long> runIdsInOrder) {
        String csv = batchQaRunService.exportMergedWideCsv(runIdsInOrder);
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=batch_qa_merged_wide.csv")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }
}
