package com.wanji.web.controller.know;

import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchSkillPublishService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 工作台技能公开申请（用户侧）。
 */
@RestController
@RequestMapping("/know/agent/workbench/skills")
@RequiredArgsConstructor
@PreAuthorize("@ss.hasPermi('know:workbench:use')")
public class WorkbenchSkillPublishController {

    private final WorkbenchSkillPublishService publishService;

    @GetMapping("/publish-reviewers")
    public AjaxResult reviewers() {
        return AjaxResult.success(publishService.reviewers(SecurityUtils.getUsername()));
    }

    @PostMapping("/{instanceId}/publish-apply")
    @PreAuthorize("@ss.hasPermi('know:workbench:use') and @ss.hasPermi('know:workbench:skill:publish:apply')")
    public AjaxResult apply(@PathVariable Long instanceId, @RequestBody(required = false) Map<String, Object> body) {
        String reason = stringValue(body, "reason");
        String reviewerUserKey = stringValue(body, "reviewerUserKey");
        Long requestId = publishService.apply(SecurityUtils.getUsername(), instanceId, reason, reviewerUserKey);
        return AjaxResult.success(requestId);
    }

    @PostMapping("/{instanceId}/publish-cancel")
    @PreAuthorize("@ss.hasPermi('know:workbench:use') and @ss.hasPermi('know:workbench:skill:publish:apply')")
    public AjaxResult cancel(@PathVariable Long instanceId) {
        publishService.cancel(SecurityUtils.getUsername(), instanceId);
        return AjaxResult.success();
    }

    @GetMapping("/{instanceId}/publish-status")
    public AjaxResult status(@PathVariable Long instanceId) {
        return AjaxResult.success(publishService.status(SecurityUtils.getUsername(), instanceId));
    }

    @PostMapping("/{instanceId}/offline")
    @PreAuthorize("@ss.hasPermi('know:workbench:use') and @ss.hasPermi('know:workbench:skill:publish:offline')")
    public AjaxResult offline(@PathVariable Long instanceId, @RequestBody(required = false) Map<String, Object> body) {
        publishService.offline(SecurityUtils.getUsername(), instanceId, stringValue(body, "reason"));
        return AjaxResult.success();
    }

    @PutMapping("/{instanceId}/rename")
    @PreAuthorize("@ss.hasPermi('know:workbench:use') and @ss.hasPermi('know:workbench:skill:import')")
    public AjaxResult rename(@PathVariable Long instanceId, @RequestBody(required = false) Map<String, Object> body) {
        publishService.rename(SecurityUtils.getUsername(), instanceId, stringValue(body, "name"));
        return AjaxResult.success();
    }

    private static String stringValue(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return body.get(key).toString();
    }
}
