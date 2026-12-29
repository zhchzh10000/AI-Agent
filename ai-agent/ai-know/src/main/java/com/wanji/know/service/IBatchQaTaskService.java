package com.wanji.know.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.domain.BatchQaTask;
import com.wanji.know.dto.batchqa.BatchQaTaskCreateRequest;

import java.util.List;

public interface IBatchQaTaskService extends IService<BatchQaTask> {

    Long createTask(BatchQaTaskCreateRequest req);

    BatchQaTask getTask(Long id);

    List<BatchQaTask> listRecent(int limit);

    /** 任务分页；name 非空时按名称模糊过滤 */
    IPage<BatchQaTask> pageTasks(Page<BatchQaTask> page, String name);

    /**
     * 更新任务母本；存在排队中/进行中的执行记录时不允许修改。
     */
    void updateTask(Long taskId, BatchQaTaskCreateRequest req);

    /** 逻辑删除任务；存在排队中/进行中的执行记录时不允许删除 */
    void deleteTask(Long taskId);
}
