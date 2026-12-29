package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.TransmittableSecurityContext;
import com.wanji.know.batchqa.BatchQaConstants;
import com.wanji.know.domain.AiModel;
import com.wanji.know.domain.BatchQaItem;
import com.wanji.know.domain.BatchQaRun;
import com.wanji.know.domain.BatchQaTask;
import com.wanji.know.dto.batchqa.BatchQaCompareGroupVO;
import com.wanji.know.dto.batchqa.BatchQaCompareVariantVO;
import com.wanji.know.dto.batchqa.BatchQaRatingTierCounts;
import com.wanji.know.dto.batchqa.BatchQaTaskRatingStatsVO;
import com.wanji.know.dto.request.BatchSingleTurnRequest;
import com.wanji.know.dto.response.BatchSingleTurnResult;
import com.wanji.know.mapper.BatchQaItemMapper;
import com.wanji.know.mapper.BatchQaRunMapper;
import com.wanji.know.mapper.BatchQaTaskMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IAiModelService;
import com.wanji.know.service.IBatchQaRunService;
import com.wanji.know.service.IBatchQaTaskService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Service
@Slf4j
public class BatchQaRunServiceImpl extends ServiceImpl<BatchQaRunMapper, BatchQaRun> implements IBatchQaRunService {

    private final BatchQaItemMapper batchQaItemMapper;
    private final IBatchQaTaskService batchQaTaskService;
    private final IAiChatService aiChatService;
    private final IAiModelService aiModelService;
    private final ModelManager modelManager;
    private final ExecutorService batchQaExecutor;
    private final ExecutorService batchQaItemExecutor;
    private final BatchQaTaskMapper batchQaTaskMapper;

    @Value("${batch-qa.item-timeout-seconds:600}")
    private int itemTimeoutSeconds;

    public BatchQaRunServiceImpl(BatchQaItemMapper batchQaItemMapper,
            IBatchQaTaskService batchQaTaskService,
            IAiChatService aiChatService,
            IAiModelService aiModelService,
            ModelManager modelManager,
            @Qualifier("batchQaExecutor") ExecutorService batchQaExecutor,
            @Qualifier("batchQaItemExecutor") ExecutorService batchQaItemExecutor,
            BatchQaTaskMapper batchQaTaskMapper) {
        this.batchQaItemMapper = batchQaItemMapper;
        this.batchQaTaskService = batchQaTaskService;
        this.aiChatService = aiChatService;
        this.aiModelService = aiModelService;
        this.modelManager = modelManager;
        this.batchQaExecutor = batchQaExecutor;
        this.batchQaItemExecutor = batchQaItemExecutor;
        this.batchQaTaskMapper = batchQaTaskMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long startRun(Long taskId) {
        // 锁定任务行，串行化同一任务的并发启动；第二个请求会等锁后看到已存在的活动运行
        BatchQaTask task = batchQaTaskMapper.selectOne(Wrappers.<BatchQaTask>lambdaQuery()
                .eq(BatchQaTask::getId, taskId)
                .last("FOR UPDATE"));
        if (task == null) {
            throw new ServiceException("任务不存在");
        }
        long active = count(Wrappers.<BatchQaRun>lambdaQuery()
                .eq(BatchQaRun::getTaskId, taskId)
                .in(BatchQaRun::getStatus, BatchQaConstants.RUN_QUEUED, BatchQaConstants.RUN_RUNNING));
        if (active > 0) {
            throw new ServiceException("该任务已有排队中或进行中的执行记录，请等待结束或先终止");
        }
        List<String> questions = JSONUtil.toList(task.getQuestionsJson(), String.class);
        List<Long> knowledgeIds = JSONUtil.toList(task.getKnowledgeIdsJson(), Long.class);
        List<Long> modelIds = JSONUtil.toList(task.getModelIdsJson(), Long.class);
        if (CollUtil.isEmpty(modelIds)) {
            modelIds = new ArrayList<>();
            modelIds.add(null);
        }

        for (Long modelId : modelIds) {
            try {
                modelManager.getChatModel(modelId);
            } catch (com.wanji.common.exception.base.BaseException e) {
                if (modelId == null) {
                    throw new ServiceException(
                            "当前默认对话模型不可用，无法执行批量评测。请在「模型管理」中启用 Chat 模型并确认配置正确。");
                }
                throw new ServiceException(String.format(
                        "任务绑定的对话模型不可用（id=%s）：%s", modelId, e.getMessage()));
            }
        }

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("taskId", task.getId());
        snapshot.put("taskName", task.getName());
        snapshot.put("agentUniqueKey", task.getAgentUniqueKey());
        snapshot.put("agentId", task.getAgentId());
        snapshot.put("knowledgeIds", knowledgeIds);
        snapshot.put("enableWebSearch", task.getEnableWebSearch() != null && task.getEnableWebSearch() == 1);
        snapshot.put("modelIds", modelIds);

        int total = questions.size() * modelIds.size();
        BatchQaRun run = new BatchQaRun();
        run.setTaskId(taskId);
        run.setSnapshotJson(JSONUtil.toJsonStr(snapshot));
        run.setStatus(BatchQaConstants.RUN_QUEUED);
        run.setTotalItems(total);
        run.setDoneCount(0);
        run.setSuccessCount(0);
        run.setFailCount(0);
        run.setCancelRequested(0);
        run.setCreateBy(SecurityUtils.getUsername());
        run.setCreateTime(DateUtils.getNowDate());
        run.setUpdateTime(DateUtils.getNowDate());
        save(run);
        Long runId = run.getId();

        Date now = DateUtils.getNowDate();
        for (int seq = 1; seq <= questions.size(); seq++) {
            String q = questions.get(seq - 1);
            int variant = 0;
            for (Long modelId : modelIds) {
                BatchQaItem item = new BatchQaItem();
                item.setRunId(runId);
                item.setTaskId(taskId);
                item.setSeq(seq);
                item.setVariantIdx(variant);
                item.setQuestion(q);
                item.setEnableWebSearch(task.getEnableWebSearch());
                item.setAgentUniqueKey(task.getAgentUniqueKey());
                item.setKnowledgeSnapshot(task.getKnowledgeIdsJson());
                item.setStatus(BatchQaConstants.ITEM_PENDING);
                item.setAiModelId(modelId);
                item.setModel(modelId == null ? "default" : ("id:" + modelId));
                item.setCreateTime(now);
                item.setUpdateTime(now);
                batchQaItemMapper.insert(item);
                variant++;
            }
        }

        submitExecutionAfterCommit(runId);

        return runId;
    }

    /** 事务提交后再启动异步执行，避免执行线程读不到尚未提交的运行与明细 */
    private void submitExecutionAfterCommit(Long runId) {
        Runnable submit = () -> submitExecution(runId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submit.run();
                }
            });
        } else {
            submit.run();
        }
    }

    private void submitExecution(Long runId) {
        TransmittableSecurityContext.capture();
        CompletableFuture.runAsync(() -> {
            TransmittableSecurityContext.restore();
            try {
                executeRunInternal(runId);
            } catch (Exception e) {
                log.error("批量评测执行异常 runId={}", runId, e);
                LambdaUpdateWrapper<BatchQaRun> up = Wrappers.lambdaUpdate();
                up.eq(BatchQaRun::getId, runId);
                up.set(BatchQaRun::getStatus, BatchQaConstants.RUN_PARTIAL_FAILED);
                up.set(BatchQaRun::getErrorSummary, truncate(e.getMessage(), 1800));
                up.set(BatchQaRun::getFinishedAt, DateUtils.getNowDate());
                up.set(BatchQaRun::getUpdateTime, DateUtils.getNowDate());
                update(up);
            } finally {
                TransmittableSecurityContext.clear();
            }
        }, batchQaExecutor);
    }

    private void executeRunInternal(Long runId) {
        Date started = DateUtils.getNowDate();
        LambdaUpdateWrapper<BatchQaRun> startUp = Wrappers.lambdaUpdate();
        startUp.eq(BatchQaRun::getId, runId);
        startUp.set(BatchQaRun::getStatus, BatchQaConstants.RUN_RUNNING);
        startUp.set(BatchQaRun::getStartedAt, started);
        startUp.set(BatchQaRun::getUpdateTime, started);
        update(startUp);

        List<BatchQaItem> items = batchQaItemMapper.selectList(
                Wrappers.<BatchQaItem>lambdaQuery()
                        .eq(BatchQaItem::getRunId, runId)
                        .orderByAsc(BatchQaItem::getSeq)
                        .orderByAsc(BatchQaItem::getVariantIdx));

        for (BatchQaItem item : items) {
            // 重试场景只执行被重置为 pending 的失败项，已完成项保持不动
            if (!BatchQaConstants.ITEM_PENDING.equals(item.getStatus())) {
                continue;
            }
            BatchQaRun runRow = getById(runId);
            if (runRow != null && runRow.getCancelRequested() != null && runRow.getCancelRequested() == 1) {
                cancelPendingItems(runId);
                finalizeRun(runId, BatchQaConstants.RUN_ABORTED);
                return;
            }

            Date t0 = DateUtils.getNowDate();
            item.setStartedAt(t0);
            item.setUpdateTime(t0);
            batchQaItemMapper.updateById(item);

            BatchSingleTurnRequest req = new BatchSingleTurnRequest();
            req.setUniqueKey(item.getAgentUniqueKey());
            req.setMessage(item.getQuestion());
            req.setSelectedKnowledgeIds(JSONUtil.toList(item.getKnowledgeSnapshot(), Long.class));
            req.setEnableWebSearch(item.getEnableWebSearch() != null && item.getEnableWebSearch() == 1);
            req.setAiModelId(item.getAiModelId());

            boolean success;
            try {
                BatchSingleTurnResult result = invokeItemWithTimeout(req);
                Date t1 = DateUtils.getNowDate();
                item.setAnswer(result.getAnswer());
                item.setReferencesJson(result.getReferencesJson());
                item.setModel(result.getModelName());
                item.setAiModelId(result.getAiModelId());
                item.setLatencyMs(result.getLatencyMs());
                item.setEndedAt(t1);
                item.setStatus(BatchQaConstants.ITEM_SUCCESS);
                item.setErrorMessage(null);
                success = true;
            } catch (BatchQaItemTimeoutException tex) {
                log.warn("批量评测单题超时 runId={} seq={}: {}", runId, item.getSeq(), tex.getMessage());
                Date t1 = DateUtils.getNowDate();
                item.setEndedAt(t1);
                item.setLatencyMs(t1.getTime() - t0.getTime());
                item.setStatus(BatchQaConstants.ITEM_TIMEOUT);
                item.setReferencesJson(null);
                item.setErrorMessage(truncate(tex.getMessage(), 1900));
                success = false;
            } catch (Exception ex) {
                log.warn("批量评测单题失败 runId={} seq={}", runId, item.getSeq(), ex);
                Date t1 = DateUtils.getNowDate();
                item.setEndedAt(t1);
                item.setLatencyMs(t1.getTime() - t0.getTime());
                item.setStatus(BatchQaConstants.ITEM_FAILED);
                item.setReferencesJson(null);
                item.setErrorMessage(truncate(ex.getMessage(), 1900));
                success = false;
            }
            item.setUpdateTime(DateUtils.getNowDate());
            batchQaItemMapper.updateById(item);

            LambdaUpdateWrapper<BatchQaRun> cnt = Wrappers.lambdaUpdate();
            cnt.eq(BatchQaRun::getId, runId);
            if (success) {
                cnt.setSql("done_count = done_count + 1, success_count = success_count + 1");
            } else {
                cnt.setSql("done_count = done_count + 1, fail_count = fail_count + 1");
            }
            cnt.set(BatchQaRun::getUpdateTime, DateUtils.getNowDate());
            update(cnt);
        }

        BatchQaRun finalRun = getById(runId);
        if (finalRun != null && finalRun.getCancelRequested() != null && finalRun.getCancelRequested() == 1) {
            finalizeRun(runId, BatchQaConstants.RUN_ABORTED);
            return;
        }
        int fail = finalRun != null && finalRun.getFailCount() != null ? finalRun.getFailCount() : 0;
        if (fail > 0) {
            long timeoutCount = batchQaItemMapper.selectCount(Wrappers.<BatchQaItem>lambdaQuery()
                    .eq(BatchQaItem::getRunId, runId)
                    .eq(BatchQaItem::getStatus, BatchQaConstants.ITEM_TIMEOUT));
            if (timeoutCount > 0 && timeoutCount >= fail) {
                finalizeRun(runId, BatchQaConstants.RUN_TIMEOUT);
            } else {
                finalizeRun(runId, BatchQaConstants.RUN_PARTIAL_FAILED);
            }
        } else {
            finalizeRun(runId, BatchQaConstants.RUN_SUCCEEDED);
        }
    }

    /** 单题调用加超时保护；超时后中断工作线程并标记 ITEM_TIMEOUT */
    private BatchSingleTurnResult invokeItemWithTimeout(BatchSingleTurnRequest req) {
        SecurityContext context = SecurityContextHolder.getContext();
        Future<BatchSingleTurnResult> future = batchQaItemExecutor.submit(() -> {
            SecurityContext previous = SecurityContextHolder.getContext();
            try {
                SecurityContextHolder.setContext(context);
                return aiChatService.invokeSingleTurnNoPersist(req);
            } finally {
                SecurityContextHolder.setContext(previous);
            }
        });
        try {
            return future.get(Math.max(1, itemTimeoutSeconds), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new BatchQaItemTimeoutException("单题执行超过 " + itemTimeoutSeconds + " 秒，已终止");
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new BatchQaItemTimeoutException("批量评测线程被中断");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(cause == null ? e.getMessage() : cause.getMessage(), cause);
        }
    }

    private static final class BatchQaItemTimeoutException extends RuntimeException {
        BatchQaItemTimeoutException(String message) {
            super(message);
        }
    }

    private void cancelPendingItems(Long runId) {
        LambdaUpdateWrapper<BatchQaItem> up = Wrappers.lambdaUpdate();
        up.eq(BatchQaItem::getRunId, runId);
        up.eq(BatchQaItem::getStatus, BatchQaConstants.ITEM_PENDING);
        up.set(BatchQaItem::getStatus, BatchQaConstants.ITEM_CANCELLED);
        up.set(BatchQaItem::getUpdateTime, DateUtils.getNowDate());
        batchQaItemMapper.update(null, up);
    }

    private void finalizeRun(Long runId, String status) {
        LambdaUpdateWrapper<BatchQaRun> up = Wrappers.lambdaUpdate();
        up.eq(BatchQaRun::getId, runId);
        up.set(BatchQaRun::getStatus, status);
        up.set(BatchQaRun::getFinishedAt, DateUtils.getNowDate());
        up.set(BatchQaRun::getUpdateTime, DateUtils.getNowDate());
        update(up);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    @Override
    public BatchQaRun getRun(Long runId) {
        BatchQaRun r = getById(runId);
        if (r != null) {
            List<BatchQaRun> single = Collections.singletonList(r);
            enrichRunChatModelNames(single);
            enrichRunRatedCounts(single);
        }
        return r;
    }

    @Override
    public IPage<BatchQaRun> pageRuns(Page<BatchQaRun> page, Long taskId) {
        LambdaQueryWrapper<BatchQaRun> q = Wrappers.lambdaQuery();
        if (taskId != null) {
            q.eq(BatchQaRun::getTaskId, taskId);
        }
        q.orderByDesc(BatchQaRun::getCreateTime);
        IPage<BatchQaRun> result = page(page, q);
        enrichRunChatModelNames(result.getRecords());
        enrichRunRatedCounts(result.getRecords());
        return result;
    }

    /**
     * 执行记录列表/详情：已评分数（明细 rating_score 非空条数）；总问题数用表字段 totalItems。
     */
    private void enrichRunRatedCounts(List<BatchQaRun> runs) {
        if (CollUtil.isEmpty(runs)) {
            return;
        }
        List<Long> runIds = new ArrayList<>();
        for (BatchQaRun run : runs) {
            if (run.getId() != null) {
                runIds.add(run.getId());
            }
        }
        if (runIds.isEmpty()) {
            return;
        }
        QueryWrapper<BatchQaItem> w = new QueryWrapper<>();
        w.select("run_id", "COUNT(*) AS cnt")
                .in("run_id", runIds)
                .isNotNull("rating_score")
                .groupBy("run_id");
        List<Map<String, Object>> maps = batchQaItemMapper.selectMaps(w);
        Map<Long, Integer> idToRated = new HashMap<>();
        if (CollUtil.isNotEmpty(maps)) {
            for (Map<String, Object> row : maps) {
                Long rid = extractRunIdFromMapRow(row);
                Integer cnt = extractCountFromMapRow(row);
                if (rid != null && cnt != null) {
                    idToRated.put(rid, cnt);
                }
            }
        }
        for (BatchQaRun run : runs) {
            Long id = run.getId();
            run.setCompletedRatingCount(id == null ? 0 : idToRated.getOrDefault(id, 0));
        }
    }

    private static Long extractRunIdFromMapRow(Map<String, Object> row) {
        Object v = row.get("run_id");
        if (v == null) {
            v = row.get("RUN_ID");
        }
        return v instanceof Number ? ((Number) v).longValue() : null;
    }

    private static Integer extractCountFromMapRow(Map<String, Object> row) {
        Object v = row.get("cnt");
        if (v == null) {
            v = row.get("CNT");
        }
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        for (Map.Entry<String, Object> e : row.entrySet()) {
            String k = e.getKey();
            if (k != null && !"run_id".equalsIgnoreCase(k) && e.getValue() instanceof Number) {
                return ((Number) e.getValue()).intValue();
            }
        }
        return null;
    }

    private void enrichRunChatModelNames(List<BatchQaRun> runs) {
        if (CollUtil.isEmpty(runs)) {
            return;
        }
        Set<Long> idSet = new HashSet<>();
        for (BatchQaRun run : runs) {
            for (Long mid : parseModelIdsFromSnapshot(run.getSnapshotJson())) {
                if (mid != null) {
                    idSet.add(mid);
                }
            }
        }
        Map<Long, String> idToName = new HashMap<>();
        if (!idSet.isEmpty()) {
            List<AiModel> models = aiModelService.listByIds(idSet);
            for (AiModel m : models) {
                if (m != null && m.getId() != null) {
                    idToName.put(m.getId(), StrUtil.nullToEmpty(m.getModelName()));
                }
            }
        }
        for (BatchQaRun run : runs) {
            List<Long> mids = parseModelIdsFromSnapshot(run.getSnapshotJson());
            if (CollUtil.isEmpty(mids)) {
                run.setChatModelNames("默认对话模型");
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (Long mid : mids) {
                if (mid == null) {
                    parts.add("默认对话模型");
                } else {
                    String n = idToName.get(mid);
                    parts.add(StrUtil.isNotBlank(n) ? n : ("id:" + mid));
                }
            }
            run.setChatModelNames(String.join("、", parts));
        }
    }

    private static List<Long> parseModelIdsFromSnapshot(String snapshotJson) {
        if (StrUtil.isBlank(snapshotJson)) {
            return Collections.singletonList(null);
        }
        try {
            JSONObject o = JSONUtil.parseObj(snapshotJson);
            JSONArray arr = o.getJSONArray("modelIds");
            if (arr == null || arr.isEmpty()) {
                return Collections.singletonList(null);
            }
            List<Long> out = new ArrayList<>();
            for (int i = 0; i < arr.size(); i++) {
                Object v = arr.get(i);
                if (v == null) {
                    out.add(null);
                    continue;
                }
                if (v instanceof Number) {
                    out.add(((Number) v).longValue());
                    continue;
                }
                String s = v.toString().trim();
                if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
                    out.add(null);
                } else {
                    out.add(Long.parseLong(s));
                }
            }
            return out.isEmpty() ? Collections.singletonList(null) : out;
        } catch (Exception e) {
            log.debug("解析执行快照 modelIds 失败: {}", e.getMessage());
            return Collections.singletonList(null);
        }
    }

    @Override
    public void requestCancel(Long runId) {
        LambdaUpdateWrapper<BatchQaRun> up = Wrappers.lambdaUpdate();
        up.eq(BatchQaRun::getId, runId);
        up.set(BatchQaRun::getCancelRequested, 1);
        up.set(BatchQaRun::getUpdateTime, DateUtils.getNowDate());
        update(up);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRun(Long runId) {
        if (runId == null) {
            throw new ServiceException("执行记录 id 不能为空");
        }
        BatchQaRun run = getById(runId);
        if (run == null) {
            throw new ServiceException("执行记录不存在");
        }
        String st = StrUtil.blankToDefault(run.getStatus(), "").trim().toLowerCase();
        if (BatchQaConstants.RUN_QUEUED.equals(st) || BatchQaConstants.RUN_RUNNING.equals(st)) {
            throw new ServiceException("排队中或运行中的执行记录无法删除，请先终止或等待结束");
        }
        batchQaItemMapper.delete(Wrappers.<BatchQaItem>lambdaQuery().eq(BatchQaItem::getRunId, runId));
        removeById(runId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long retryFailedItems(Long runId) {
        if (runId == null) {
            throw new ServiceException("执行记录 id 不能为空");
        }
        BatchQaRun run = getBaseMapper().selectOne(Wrappers.<BatchQaRun>lambdaQuery()
                .eq(BatchQaRun::getId, runId)
                .last("FOR UPDATE"));
        if (run == null) {
            throw new ServiceException("执行记录不存在");
        }
        String status = StrUtil.blankToDefault(run.getStatus(), "").trim().toLowerCase();
        if (BatchQaConstants.RUN_QUEUED.equals(status) || BatchQaConstants.RUN_RUNNING.equals(status)) {
            throw new ServiceException("排队中或运行中的执行记录无法重试");
        }
        if (!BatchQaConstants.RUN_PARTIAL_FAILED.equals(status)
                && !BatchQaConstants.RUN_TIMEOUT.equals(status)) {
            throw new ServiceException("仅部分失败或超时的执行记录支持重试失败项");
        }
        long failedCount = batchQaItemMapper.selectCount(Wrappers.<BatchQaItem>lambdaQuery()
                .eq(BatchQaItem::getRunId, runId)
                .in(BatchQaItem::getStatus, BatchQaConstants.ITEM_FAILED, BatchQaConstants.ITEM_TIMEOUT));
        if (failedCount <= 0) {
            throw new ServiceException("没有可重试的失败或超时明细");
        }
        Date now = DateUtils.getNowDate();
        LambdaUpdateWrapper<BatchQaItem> itemUp = Wrappers.lambdaUpdate();
        itemUp.eq(BatchQaItem::getRunId, runId);
        itemUp.in(BatchQaItem::getStatus, BatchQaConstants.ITEM_FAILED, BatchQaConstants.ITEM_TIMEOUT);
        itemUp.set(BatchQaItem::getStatus, BatchQaConstants.ITEM_PENDING);
        itemUp.set(BatchQaItem::getAnswer, null);
        itemUp.set(BatchQaItem::getReferencesJson, null);
        itemUp.set(BatchQaItem::getStartedAt, null);
        itemUp.set(BatchQaItem::getEndedAt, null);
        itemUp.set(BatchQaItem::getLatencyMs, null);
        itemUp.set(BatchQaItem::getErrorMessage, null);
        itemUp.set(BatchQaItem::getRatingScore, null);
        itemUp.set(BatchQaItem::getRatingComment, null);
        itemUp.set(BatchQaItem::getRatedAt, null);
        itemUp.set(BatchQaItem::getRatedBy, null);
        itemUp.set(BatchQaItem::getUpdateTime, now);
        batchQaItemMapper.update(null, itemUp);

        int success = run.getSuccessCount() == null ? 0 : run.getSuccessCount();
        LambdaUpdateWrapper<BatchQaRun> runUp = Wrappers.lambdaUpdate();
        runUp.eq(BatchQaRun::getId, runId);
        runUp.set(BatchQaRun::getStatus, BatchQaConstants.RUN_QUEUED);
        runUp.set(BatchQaRun::getDoneCount, success);
        runUp.set(BatchQaRun::getFailCount, 0);
        runUp.set(BatchQaRun::getCancelRequested, 0);
        runUp.set(BatchQaRun::getErrorSummary, null);
        runUp.set(BatchQaRun::getStartedAt, null);
        runUp.set(BatchQaRun::getFinishedAt, null);
        runUp.set(BatchQaRun::getUpdateTime, now);
        update(runUp);

        submitExecutionAfterCommit(runId);
        return runId;
    }

    @Override
    public IPage<BatchQaItem> pageItems(Page<BatchQaItem> page, Long runId) {
        return batchQaItemMapper.selectPage(page,
                Wrappers.<BatchQaItem>lambdaQuery().eq(BatchQaItem::getRunId, runId)
                        .orderByAsc(BatchQaItem::getSeq)
                        .orderByAsc(BatchQaItem::getVariantIdx));
    }

    @Override
    public BatchQaTaskRatingStatsVO getTaskRatingStats(Long taskId) {
        BatchQaTaskRatingStatsVO vo = new BatchQaTaskRatingStatsVO();
        if (taskId == null) {
            vo.setTotal(emptyTierCounts());
            vo.setWebSearchScore(emptyTierCounts());
            vo.setKnowledgeBaseScore(emptyTierCounts());
            return vo;
        }
        vo.setTotal(countRatingTiers(taskId, null));
        vo.setWebSearchScore(countRatingTiers(taskId, 1));
        vo.setKnowledgeBaseScore(countRatingTiers(taskId, 0));
        return vo;
    }

    private static BatchQaRatingTierCounts emptyTierCounts() {
        return new BatchQaRatingTierCounts(0, 0, 0);
    }

    /**
     * @param enableWebSearchFilter {@code null} 不限；{@code 1} 联网；{@code 0} 仅知识库
     */
    private BatchQaRatingTierCounts countRatingTiers(Long taskId, Integer enableWebSearchFilter) {
        int below6 = countRatedLt6(taskId, enableWebSearchFilter);
        int range6to8 = countRatedBetween(taskId, enableWebSearchFilter, 6, 8);
        int range9to10 = countRatedBetween(taskId, enableWebSearchFilter, 9, 10);
        return new BatchQaRatingTierCounts(below6, range6to8, range9to10);
    }

    private LambdaQueryWrapper<BatchQaItem> baseRatedItems(Long taskId, Integer enableWebSearchFilter) {
        LambdaQueryWrapper<BatchQaItem> q = Wrappers.<BatchQaItem>lambdaQuery()
                .eq(BatchQaItem::getTaskId, taskId)
                .isNotNull(BatchQaItem::getRatingScore);
        if (enableWebSearchFilter != null) {
            q.eq(BatchQaItem::getEnableWebSearch, enableWebSearchFilter);
        }
        return q;
    }

    private int countRatedLt6(Long taskId, Integer enableWebSearchFilter) {
        LambdaQueryWrapper<BatchQaItem> q = baseRatedItems(taskId, enableWebSearchFilter);
        q.lt(BatchQaItem::getRatingScore, 6);
        return Math.toIntExact(batchQaItemMapper.selectCount(q));
    }

    private int countRatedBetween(Long taskId, Integer enableWebSearchFilter, int minInclusive, int maxInclusive) {
        LambdaQueryWrapper<BatchQaItem> q = baseRatedItems(taskId, enableWebSearchFilter);
        q.ge(BatchQaItem::getRatingScore, minInclusive).le(BatchQaItem::getRatingScore, maxInclusive);
        return Math.toIntExact(batchQaItemMapper.selectCount(q));
    }

    @Override
    public List<BatchQaCompareGroupVO> buildCompareRatingData(List<Long> runIdsInOrder) {
        if (CollUtil.isEmpty(runIdsInOrder) || runIdsInOrder.size() < 2) {
            throw new ServiceException("请至少选择 2 条执行记录");
        }
        if (runIdsInOrder.size() > 12) {
            throw new ServiceException("对比评分一次最多选择 12 条执行记录");
        }
        List<BatchQaRun> found = listByIds(runIdsInOrder);
        if (found.size() != runIdsInOrder.size()) {
            throw new ServiceException("部分执行记录不存在");
        }
        Map<Long, BatchQaRun> runMap = found.stream().collect(Collectors.toMap(BatchQaRun::getId, r -> r, (a, b) -> a));
        List<BatchQaRun> orderedRuns = new ArrayList<>();
        for (Long rid : runIdsInOrder) {
            BatchQaRun r = runMap.get(rid);
            if (r != null) {
                orderedRuns.add(r);
            }
        }
        enrichRunChatModelNames(orderedRuns);
        Map<Long, String> runIdToChatNames = new HashMap<>();
        for (BatchQaRun r : orderedRuns) {
            runIdToChatNames.put(r.getId(), StrUtil.blankToDefault(r.getChatModelNames(), ""));
        }

        Map<Long, List<BatchQaItem>> byRun = new LinkedHashMap<>();
        int maxSeq = 0;
        Set<Long> aiIdSet = new HashSet<>();
        for (Long rid : runIdsInOrder) {
            List<BatchQaItem> items = batchQaItemMapper.selectList(
                    Wrappers.<BatchQaItem>lambdaQuery().eq(BatchQaItem::getRunId, rid)
                            .orderByAsc(BatchQaItem::getSeq)
                            .orderByAsc(BatchQaItem::getVariantIdx));
            byRun.put(rid, items);
            for (BatchQaItem it : items) {
                if (it.getSeq() != null) {
                    maxSeq = Math.max(maxSeq, it.getSeq());
                }
                if (it.getAiModelId() != null) {
                    aiIdSet.add(it.getAiModelId());
                }
            }
        }
        Map<Long, String> idToModelName = new HashMap<>();
        if (!aiIdSet.isEmpty()) {
            List<AiModel> models = aiModelService.listByIds(aiIdSet);
            for (AiModel m : models) {
                if (m != null && m.getId() != null) {
                    idToModelName.put(m.getId(), StrUtil.nullToEmpty(m.getModelName()));
                }
            }
        }

        List<BatchQaCompareGroupVO> groups = new ArrayList<>();
        for (int seq = 1; seq <= maxSeq; seq++) {
            String canonicalQ = null;
            boolean mismatch = false;
            List<BatchQaCompareVariantVO> variants = new ArrayList<>();
            for (Long rid : runIdsInOrder) {
                for (BatchQaItem it : byRun.get(rid)) {
                    if (it.getSeq() == null || it.getSeq() != seq) {
                        continue;
                    }
                    String q = it.getQuestion();
                    if (canonicalQ == null) {
                        canonicalQ = q;
                    } else if (q != null && canonicalQ != null && !canonicalQ.trim().equals(q.trim())) {
                        mismatch = true;
                    }
                    variants.add(toCompareVariant(it, runIdToChatNames.get(rid), idToModelName));
                }
            }
            if (!variants.isEmpty()) {
                BatchQaCompareGroupVO g = new BatchQaCompareGroupVO();
                g.setSeq(seq);
                g.setQuestion(canonicalQ);
                g.setQuestionMismatch(mismatch);
                g.setVariants(variants);
                groups.add(g);
            }
        }
        return groups;
    }

    private static BatchQaCompareVariantVO toCompareVariant(BatchQaItem it, String runChatModelNames,
            Map<Long, String> idToModelName) {
        BatchQaCompareVariantVO vo = new BatchQaCompareVariantVO();
        vo.setId(it.getId());
        vo.setRunId(it.getRunId());
        vo.setTaskId(it.getTaskId());
        vo.setSeq(it.getSeq());
        vo.setVariantIdx(it.getVariantIdx());
        vo.setQuestion(it.getQuestion());
        vo.setAnswer(it.getAnswer());
        vo.setModel(it.getModel());
        vo.setAiModelId(it.getAiModelId());
        if (it.getAiModelId() == null) {
            vo.setChatModelName("默认对话模型");
        } else {
            String n = idToModelName.get(it.getAiModelId());
            vo.setChatModelName(StrUtil.isNotBlank(n) ? n : ("id:" + it.getAiModelId()));
        }
        vo.setRunChatModelNames(StrUtil.nullToEmpty(runChatModelNames));
        vo.setEnableWebSearch(it.getEnableWebSearch());
        vo.setAgentUniqueKey(it.getAgentUniqueKey());
        vo.setKnowledgeSnapshot(it.getKnowledgeSnapshot());
        vo.setStatus(it.getStatus());
        vo.setErrorMessage(it.getErrorMessage());
        vo.setReferencesJson(it.getReferencesJson());
        vo.setLatencyMs(it.getLatencyMs());
        vo.setRatingScore(it.getRatingScore());
        vo.setRatingComment(it.getRatingComment());
        vo.setRatedAt(it.getRatedAt());
        vo.setRatedBy(it.getRatedBy());
        return vo;
    }

    @Override
    public String exportLongCsv(List<Long> runIds) {
        if (CollUtil.isEmpty(runIds)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff');
        sb.append("执行记录ID,任务ID,题目行号,variant_idx,问题,答案,模型,ai_model_id,联网是否开启,智能体,知识库快照,开始时间,结束时间,耗时(ms),状态,batch_item_id,错误信息\n");
        for (Long rid : runIds) {
            List<BatchQaItem> items = batchQaItemMapper.selectList(
                    Wrappers.<BatchQaItem>lambdaQuery().eq(BatchQaItem::getRunId, rid)
                            .orderByAsc(BatchQaItem::getSeq).orderByAsc(BatchQaItem::getVariantIdx));
            for (BatchQaItem it : items) {
                sb.append(csv(rid)).append(',');
                sb.append(csv(it.getTaskId())).append(',');
                sb.append(csv(it.getSeq())).append(',');
                sb.append(csv(it.getVariantIdx())).append(',');
                sb.append(csv(it.getQuestion())).append(',');
                sb.append(csv(it.getAnswer())).append(',');
                sb.append(csv(it.getModel())).append(',');
                sb.append(csv(it.getAiModelId())).append(',');
                sb.append(it.getEnableWebSearch() != null && it.getEnableWebSearch() == 1 ? "是" : "否").append(',');
                sb.append(csv(it.getAgentUniqueKey())).append(',');
                sb.append(csv(it.getKnowledgeSnapshot())).append(',');
                sb.append(csv(it.getStartedAt())).append(',');
                sb.append(csv(it.getEndedAt())).append(',');
                sb.append(csv(it.getLatencyMs())).append(',');
                sb.append(csv(it.getStatus())).append(',');
                sb.append(csv(it.getId())).append(',');
                sb.append(csv(it.getErrorMessage())).append('\n');
            }
        }
        return sb.toString();
    }

    @Override
    public String exportMergedWideCsv(List<Long> runIdsInOrder) {
        if (CollUtil.isEmpty(runIdsInOrder)) {
            return "";
        }
        Map<Long, List<BatchQaItem>> byRun = new LinkedHashMap<>();
        int maxSeq = 0;
        for (Long rid : runIdsInOrder) {
            List<BatchQaItem> items = batchQaItemMapper.selectList(
                    Wrappers.<BatchQaItem>lambdaQuery().eq(BatchQaItem::getRunId, rid)
                            .orderByAsc(BatchQaItem::getSeq).orderByAsc(BatchQaItem::getVariantIdx));
            byRun.put(rid, items);
            for (BatchQaItem it : items) {
                maxSeq = Math.max(maxSeq, it.getSeq());
            }
        }
        int maxSlots = 0;
        for (int seq = 1; seq <= maxSeq; seq++) {
            int cnt = 0;
            for (Long rid : runIdsInOrder) {
                for (BatchQaItem it : byRun.get(rid)) {
                    if (it.getSeq() == seq) {
                        cnt++;
                    }
                }
            }
            maxSlots = Math.max(maxSlots, cnt);
        }
        maxSlots = Math.max(1, maxSlots);

        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff');
        sb.append("题目行号,问题");
        for (int s = 1; s <= maxSlots; s++) {
            sb.append(",槽").append(s).append("_执行记录ID");
            sb.append(",槽").append(s).append("_模型");
            sb.append(",槽").append(s).append("_联网是否开启");
            sb.append(",槽").append(s).append("_答案");
            sb.append(",槽").append(s).append("_状态");
        }
        sb.append('\n');

        for (int seq = 1; seq <= maxSeq; seq++) {
            String question = null;
            List<BatchQaItem> orderedSlots = new ArrayList<>();
            for (Long rid : runIdsInOrder) {
                for (BatchQaItem it : byRun.get(rid)) {
                    if (it.getSeq() == seq) {
                        orderedSlots.add(it);
                        if (question == null) {
                            question = it.getQuestion();
                        }
                    }
                }
            }
            sb.append(csv(seq)).append(',').append(csv(question));
            for (int i = 0; i < maxSlots; i++) {
                if (i < orderedSlots.size()) {
                    BatchQaItem it = orderedSlots.get(i);
                    sb.append(',').append(csv(it.getRunId()));
                    sb.append(',').append(csv(it.getModel()));
                    sb.append(',').append(it.getEnableWebSearch() != null && it.getEnableWebSearch() == 1 ? "是" : "否");
                    sb.append(',').append(csv(it.getAnswer()));
                    sb.append(',').append(csv(it.getStatus()));
                } else {
                    sb.append(",,,,,");
                }
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    @Override
    public String exportWideCsv(Long runId) {
        if (runId == null) {
            return "";
        }
        List<BatchQaItem> items = batchQaItemMapper.selectList(
                Wrappers.<BatchQaItem>lambdaQuery().eq(BatchQaItem::getRunId, runId)
                        .orderByAsc(BatchQaItem::getSeq)
                        .orderByAsc(BatchQaItem::getVariantIdx));
        if (CollUtil.isEmpty(items)) {
            return "\ufeff执行记录ID,任务ID,题目行号,问题,联网是否开启,智能体,知识库快照\n";
        }
        Integer minSeq = items.stream().map(BatchQaItem::getSeq).min(Integer::compareTo).orElse(1);
        List<BatchQaItem> templateRow = items.stream()
                .filter(i -> minSeq.equals(i.getSeq()))
                .sorted(Comparator.comparing(BatchQaItem::getVariantIdx))
                .toList();
        List<String> colSlugs = new ArrayList<>();
        for (BatchQaItem it : templateRow) {
            colSlugs.add(wideColumnSlug(it.getModel(), it.getVariantIdx()));
        }
        if (colSlugs.isEmpty()) {
            colSlugs.add("model_v0");
        }
        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff');
        sb.append("执行记录ID,任务ID,题目行号,问题");
        for (String slug : colSlugs) {
            sb.append(",答案_").append(slug);
            sb.append(",状态_").append(slug);
        }
        sb.append(",联网是否开启,智能体,知识库快照\n");
        Map<Integer, List<BatchQaItem>> bySeq = items.stream().collect(Collectors.groupingBy(BatchQaItem::getSeq));
        List<Integer> seqs = new ArrayList<>(bySeq.keySet());
        Collections.sort(seqs);
        for (Integer seq : seqs) {
            List<BatchQaItem> rowItems = bySeq.get(seq).stream()
                    .sorted(Comparator.comparing(BatchQaItem::getVariantIdx))
                    .toList();
            BatchQaItem first = rowItems.get(0);
            Map<Integer, BatchQaItem> byVariant = new HashMap<>();
            for (BatchQaItem it : rowItems) {
                byVariant.put(it.getVariantIdx(), it);
            }
            sb.append(csv(runId)).append(',');
            sb.append(csv(first.getTaskId())).append(',');
            sb.append(csv(seq)).append(',');
            sb.append(csv(first.getQuestion()));
            for (int i = 0; i < colSlugs.size(); i++) {
                BatchQaItem it = byVariant.get(i);
                if (it != null) {
                    sb.append(',').append(csv(it.getAnswer())).append(',').append(csv(it.getStatus()));
                } else {
                    sb.append(",,");
                }
            }
            sb.append(',');
            sb.append(first.getEnableWebSearch() != null && first.getEnableWebSearch() == 1 ? "是" : "否");
            sb.append(',').append(csv(first.getAgentUniqueKey()));
            sb.append(',').append(csv(first.getKnowledgeSnapshot()));
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String wideColumnSlug(String modelName, int variantIdx) {
        return slugifyModel(modelName) + "_v" + variantIdx;
    }

    private static String slugifyModel(String modelName) {
        if (modelName == null || modelName.isEmpty()) {
            return "model";
        }
        String s = modelName.replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fa5_-]+", "_");
        s = s.replaceAll("^_+|_+$", "");
        if (s.length() > 40) {
            s = s.substring(0, 40);
        }
        return s.isEmpty() ? "model" : s;
    }

    private static String csv(Object o) {
        if (o == null) {
            return "";
        }
        String s = String.valueOf(o);
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }
}
