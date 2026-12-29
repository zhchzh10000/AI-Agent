package com.wanji.web.controller.know;


import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.know.domain.AiAsyncTask;
import com.wanji.know.service.IAiAsyncTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 异步任务 Controller
 */
@Tag(name = "异步任务管理")
@RestController
@RequiredArgsConstructor
@RequestMapping("/know/task")
public class AiAsyncTaskController extends BaseController {

    private final IAiAsyncTaskService aiAsyncTaskService;


    @GetMapping("list")
    @Operation(summary = "查询异步任务列表")
    public TableDataInfo list(AiAsyncTask task) {
        startPage();
        return getDataTable(aiAsyncTaskService.selectAiAsyncTaskList(task));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除异步任务")
    public AjaxResult delete(@PathVariable Long id) {
        return toAjax(aiAsyncTaskService.removeById(id));
    }
}
