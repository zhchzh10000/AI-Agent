package com.wanji.web.controller.know;

import com.wanji.common.annotation.Log;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.enums.BusinessType;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.schedule.ScheduleProposalService;
import com.wanji.know.schedule.ScheduleSpec;
import com.wanji.know.service.IScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 聊天定时任务 Controller。
 *
 * <p>入口权限复用 {@code know:agent:list}；任务归属在服务层按 user_id 隔离。</p>
 */
@Tag(name = "聊天定时任务")
@RestController
@RequiredArgsConstructor
@RequestMapping("/know/schedules")
@PreAuthorize("@ss.hasPermi('know:agent:list')")
public class ScheduleController extends BaseController {

    private final IScheduleService scheduleService;
    private final ScheduleProposalService proposalService;

    @Operation(summary = "定时任务表单选项")
    @GetMapping("/options")
    public AjaxResult options() {
        return success(scheduleService.options());
    }

    @Operation(summary = "当前用户任务列表")
    @GetMapping
    public AjaxResult list() {
        return success(scheduleService.list(currentUserId()));
    }

    @Operation(summary = "创建定时任务")
    @Log(title = "定时任务", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult create(@RequestBody ScheduleSpec spec) {
        return success(scheduleService.create(currentUserId(), getUsername(), spec));
    }

    @Operation(summary = "编辑定时任务")
    @Log(title = "定时任务", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}")
    public AjaxResult update(@PathVariable Long id, @RequestBody ScheduleSpec spec) {
        scheduleService.update(id, currentUserId(), spec);
        return success(id);
    }

    @Operation(summary = "删除定时任务")
    @Log(title = "定时任务", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}")
    public AjaxResult delete(@PathVariable Long id) {
        scheduleService.delete(id, currentUserId());
        return success();
    }

    @Operation(summary = "暂停定时任务")
    @Log(title = "定时任务", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/pause")
    public AjaxResult pause(@PathVariable Long id) {
        scheduleService.pause(id, currentUserId());
        return success();
    }

    @Operation(summary = "恢复定时任务")
    @Log(title = "定时任务", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/resume")
    public AjaxResult resume(@PathVariable Long id) {
        scheduleService.resume(id, currentUserId());
        return success();
    }

    @Operation(summary = "立即执行定时任务")
    @Log(title = "定时任务", businessType = BusinessType.OTHER)
    @PostMapping("/{id}/execute")
    public AjaxResult execute(@PathVariable Long id) {
        return success(scheduleService.execute(id, currentUserId()));
    }

    @Operation(summary = "定时任务执行历史")
    @GetMapping("/{id}/history")
    public AjaxResult history(@PathVariable Long id,
                              @RequestParam(required = false) Long before) {
        return success(scheduleService.history(id, currentUserId(), before));
    }

    @Operation(summary = "定时任务运行进度")
    @GetMapping("/{id}/progress")
    public AjaxResult progress(@PathVariable Long id) {
        return success(scheduleService.progress(id, currentUserId()));
    }

    @Operation(summary = "标记定时任务运行已读")
    @PostMapping("/{id}/read/{through}")
    public AjaxResult read(@PathVariable Long id, @PathVariable Long through) {
        scheduleService.markRead(id, currentUserId(), through);
        return success();
    }

    @Operation(summary = "查询工作模式定时任务草案")
    @GetMapping("/proposals")
    public AjaxResult listProposals(@RequestParam Long sessionId,
                                    @RequestParam(required = false) Long beforeId) {
        return success(proposalService.list(currentUserId(), getUsername(), sessionId, beforeId));
    }

    @Operation(summary = "确认定时任务草案并创建任务")
    @Log(title = "定时任务草案", businessType = BusinessType.INSERT)
    @PostMapping("/proposals/{id}/confirm")
    public AjaxResult confirmProposal(@PathVariable Long id) {
        return success(proposalService.confirm(id, currentUserId(), getUsername()));
    }

    @Operation(summary = "取消定时任务草案")
    @Log(title = "定时任务草案", businessType = BusinessType.UPDATE)
    @PostMapping("/proposals/{id}/cancel")
    public AjaxResult cancelProposal(@PathVariable Long id) {
        proposalService.cancel(id, currentUserId());
        return success();
    }

    private Long currentUserId() {
        return SecurityUtils.getUserId();
    }
}
