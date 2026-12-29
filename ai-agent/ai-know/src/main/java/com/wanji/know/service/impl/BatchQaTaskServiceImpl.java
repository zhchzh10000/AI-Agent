package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.batchqa.BatchQaConstants;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.BatchQaRun;
import com.wanji.know.domain.BatchQaTask;
import com.wanji.know.dto.batchqa.BatchQaTaskCreateRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.BatchQaRunMapper;
import com.wanji.know.mapper.BatchQaTaskMapper;
import com.wanji.know.service.IBatchQaTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BatchQaTaskServiceImpl extends ServiceImpl<BatchQaTaskMapper, BatchQaTask> implements IBatchQaTaskService {

    private final AiAgentMapper aiAgentMapper;
    private final BatchQaRunMapper batchQaRunMapper;

    @Value("${batch-qa.max-questions:500}")
    private int maxQuestions;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createTask(BatchQaTaskCreateRequest req) {
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, req.getAgentUniqueKey()));
        if (CollUtil.isEmpty(agents)) {
            throw new ServiceException("智能体不存在：" + req.getAgentUniqueKey());
        }
        List<String> questions = req.getQuestions().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        if (questions.isEmpty()) {
            throw new ServiceException("题目列表不能为空（有效行）");
        }
        if (questions.size() > maxQuestions) {
            throw new ServiceException("题目数量超过上限 " + maxQuestions);
        }
        List<Long> modelIds = req.getModelIds() == null ? List.of() : req.getModelIds().stream().filter(x -> x != null).distinct().toList();
        BatchQaTask task = new BatchQaTask();
        task.setName(req.getName());
        task.setAgentId(agents.get(0).getId());
        task.setAgentUniqueKey(req.getAgentUniqueKey());
        task.setKnowledgeIdsJson(JSONUtil.toJsonStr(req.getKnowledgeIds()));
        task.setEnableWebSearch(Boolean.TRUE.equals(req.getEnableWebSearch()) ? 1 : 0);
        task.setModelIdsJson(JSONUtil.toJsonStr(modelIds));
        task.setQuestionsJson(JSONUtil.toJsonStr(questions));
        task.setQuestionCount(questions.size());
        task.setStatus(com.wanji.know.batchqa.BatchQaConstants.TASK_STATUS_READY);
        task.setCreateBy(SecurityUtils.getUsername());
        task.setCreateTime(DateUtils.getNowDate());
        task.setUpdateTime(DateUtils.getNowDate());
        save(task);
        return task.getId();
    }

    @Override
    public BatchQaTask getTask(Long id) {
        return getById(id);
    }

    @Override
    public List<BatchQaTask> listRecent(int limit) {
        int n = Math.max(1, Math.min(limit, 200));
        return list(new LambdaQueryWrapper<BatchQaTask>()
                .orderByDesc(BatchQaTask::getCreateTime)
                .last("LIMIT " + n));
    }

    @Override
    public IPage<BatchQaTask> pageTasks(Page<BatchQaTask> page, String name) {
        LambdaQueryWrapper<BatchQaTask> q = Wrappers.lambdaQuery();
        if (name != null && !name.trim().isEmpty()) {
            q.like(BatchQaTask::getName, name.trim());
        }
        q.orderByDesc(BatchQaTask::getUpdateTime).orderByDesc(BatchQaTask::getId);
        return page(page, q);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTask(Long taskId) {
        if (taskId == null) {
            throw new ServiceException("任务 id 不能为空");
        }
        BatchQaTask existing = getById(taskId);
        if (existing == null) {
            throw new ServiceException("任务不存在");
        }
        if (batchesActiveCount(taskId) > 0) {
            throw new ServiceException("存在排队中或进行中的执行记录，请结束后再删除任务");
        }
        removeById(taskId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateTask(Long taskId, BatchQaTaskCreateRequest req) {
        BatchQaTask existing = getById(taskId);
        if (existing == null) {
            throw new ServiceException("任务不存在");
        }
        long active = batchesActiveCount(taskId);
        if (active > 0) {
            throw new ServiceException("存在排队中或进行中的执行记录，请结束后再修改任务");
        }
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, req.getAgentUniqueKey()));
        if (CollUtil.isEmpty(agents)) {
            throw new ServiceException("智能体不存在：" + req.getAgentUniqueKey());
        }
        List<String> questions = req.getQuestions().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        if (questions.isEmpty()) {
            throw new ServiceException("题目列表不能为空（有效行）");
        }
        if (questions.size() > maxQuestions) {
            throw new ServiceException("题目数量超过上限 " + maxQuestions);
        }
        List<Long> modelIds = req.getModelIds() == null ? List.of() : req.getModelIds().stream().filter(x -> x != null).distinct().toList();
        existing.setName(req.getName());
        existing.setAgentId(agents.get(0).getId());
        existing.setAgentUniqueKey(req.getAgentUniqueKey());
        existing.setKnowledgeIdsJson(JSONUtil.toJsonStr(req.getKnowledgeIds()));
        existing.setEnableWebSearch(Boolean.TRUE.equals(req.getEnableWebSearch()) ? 1 : 0);
        existing.setModelIdsJson(JSONUtil.toJsonStr(modelIds));
        existing.setQuestionsJson(JSONUtil.toJsonStr(questions));
        existing.setQuestionCount(questions.size());
        existing.setUpdateBy(SecurityUtils.getUsername());
        existing.setUpdateTime(DateUtils.getNowDate());
        updateById(existing);
    }

    private long batchesActiveCount(Long taskId) {
        return batchQaRunMapper.selectCount(
                Wrappers.<BatchQaRun>lambdaQuery()
                        .eq(BatchQaRun::getTaskId, taskId)
                        .in(BatchQaRun::getStatus, BatchQaConstants.RUN_QUEUED, BatchQaConstants.RUN_RUNNING));
    }
}
