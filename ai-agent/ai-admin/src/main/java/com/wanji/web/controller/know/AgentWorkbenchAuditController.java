package com.wanji.web.controller.know;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.know.agent.workbench.WorkbenchAuditQueryService;
import com.wanji.know.dto.workbench.WorkbenchRunAuditQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端工作台运行审计（仅超级管理员）。
 */
@RestController
@RequestMapping("/know/agent/workbench/audit")
@RequiredArgsConstructor
@PreAuthorize("@ss.hasRole('admin')")
public class AgentWorkbenchAuditController extends BaseController {

    private final WorkbenchAuditQueryService auditQueryService;

    @GetMapping("/runs")
    public TableDataInfo list(WorkbenchRunAuditQuery query) {
        startPage();
        return getDataTable(auditQueryService.list(query));
    }

    @GetMapping("/runs/{runId}")
    public AjaxResult detail(@PathVariable String runId) {
        return AjaxResult.success(auditQueryService.detail(runId));
    }
}
