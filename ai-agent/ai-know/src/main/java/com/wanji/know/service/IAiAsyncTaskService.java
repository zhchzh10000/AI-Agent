package com.wanji.know.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.domain.AiAsyncTask;

import java.util.List;

public interface IAiAsyncTaskService extends IService<AiAsyncTask> {
    List<AiAsyncTask> selectAiAsyncTaskList(AiAsyncTask aiAsyncTask);
}
