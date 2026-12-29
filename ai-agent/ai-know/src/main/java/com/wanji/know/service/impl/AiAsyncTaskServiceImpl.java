package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.constant.AsyncTaskStatus;
import com.wanji.know.constant.AsyncTaskType;
import com.wanji.know.domain.AiAsyncTask;
import com.wanji.know.mapper.AiAsyncTaskMapper;
import com.wanji.know.service.IAiAsyncTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiAsyncTaskServiceImpl extends ServiceImpl<AiAsyncTaskMapper, AiAsyncTask> implements IAiAsyncTaskService {

    @Override
    public List<AiAsyncTask> selectAiAsyncTaskList(AiAsyncTask aiAsyncTask) {
        LambdaQueryWrapper<AiAsyncTask> queryWrapper = Wrappers.lambdaQuery(AiAsyncTask.class);
        queryWrapper.orderByDesc(AiAsyncTask::getCreateTime);
        if (!SecurityUtils.isAdmin()) {
            queryWrapper.eq(AiAsyncTask::getCreateBy, SecurityUtils.getUsername());
        }
        if (aiAsyncTask != null) {
            queryWrapper.eq(StrUtil.isNotBlank(aiAsyncTask.getTaskId()), AiAsyncTask::getTaskId, aiAsyncTask.getTaskId());
            if (StrUtil.isNotBlank(aiAsyncTask.getTaskType())) {
                AsyncTaskType asyncTaskType = AsyncTaskType.fromType(aiAsyncTask.getTaskType());
                queryWrapper.eq(AiAsyncTask::getTaskType, asyncTaskType);
            }
            if (StrUtil.isNotBlank(aiAsyncTask.getStatus())) {
                AsyncTaskStatus asyncTaskStatus = AsyncTaskStatus.fromStatus(aiAsyncTask.getStatus());
                queryWrapper.eq(AiAsyncTask::getStatus, asyncTaskStatus);
            }
        }
        return list(queryWrapper);
    }
}
