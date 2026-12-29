package com.wanji.web.controller.know;

import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchMcpService;
import com.wanji.know.dto.workbench.McpServerAdminView;
import com.wanji.know.dto.workbench.McpServerUpsertRequest;
import com.wanji.know.dto.workbench.McpServerUserView;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 工作台 MCP 管理接口。服务层校验超级管理员。
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize("@ss.hasPermi('know:workbench:use')")
public class WorkbenchMcpController {

    private final WorkbenchMcpService mcpService;

    @GetMapping("/know/agent/workbench/admin/mcp/servers")
    public AjaxResult adminList() {
        List<McpServerAdminView> views = mcpService.adminList(SecurityUtils.getUsername());
        return AjaxResult.success(views);
    }

    @PostMapping("/know/agent/workbench/admin/mcp/servers")
    public AjaxResult create(@RequestBody McpServerUpsertRequest request) {
        Long id = mcpService.create(SecurityUtils.getUsername(), request);
        return AjaxResult.success(id);
    }

    @PutMapping("/know/agent/workbench/admin/mcp/servers/{id}")
    public AjaxResult update(@PathVariable Long id, @RequestBody McpServerUpsertRequest request) {
        mcpService.update(SecurityUtils.getUsername(), id, request);
        return AjaxResult.success();
    }

    @DeleteMapping("/know/agent/workbench/admin/mcp/servers/{id}")
    public AjaxResult delete(@PathVariable Long id) {
        mcpService.delete(SecurityUtils.getUsername(), id);
        return AjaxResult.success();
    }

    @PostMapping("/know/agent/workbench/admin/mcp/servers/{id}/test")
    public AjaxResult test(@PathVariable Long id) {
        McpServerAdminView view = mcpService.test(SecurityUtils.getUsername(), id);
        return AjaxResult.success(view);
    }

    @GetMapping("/know/agent/workbench/mcp/servers")
    public AjaxResult userList() {
        List<McpServerUserView> views = mcpService.userList(SecurityUtils.getUsername());
        return AjaxResult.success(views);
    }

    @PutMapping("/know/agent/workbench/mcp/servers/{id}/enabled")
    public AjaxResult setEnabled(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        boolean enabled = body != null && Boolean.TRUE.equals(body.get("enabled"));
        McpServerUserView view = mcpService.setUserEnabled(SecurityUtils.getUsername(), id, enabled);
        return AjaxResult.success(view);
    }

    @PostMapping("/know/agent/workbench/mcp/servers/{id}/refresh")
    public AjaxResult refresh(@PathVariable Long id) {
        McpServerUserView view = mcpService.refresh(SecurityUtils.getUsername(), id);
        return AjaxResult.success(view);
    }

    @PutMapping("/know/agent/workbench/mcp/servers/{id}/tools/{tool}/enabled")
    public AjaxResult setToolEnabled(@PathVariable Long id, @PathVariable String tool,
            @RequestBody Map<String, Object> body) {
        boolean enabled = body != null && Boolean.TRUE.equals(body.get("enabled"));
        McpServerUserView view = mcpService.setUserToolEnabled(SecurityUtils.getUsername(), id, tool, enabled);
        return AjaxResult.success(view);
    }
}
