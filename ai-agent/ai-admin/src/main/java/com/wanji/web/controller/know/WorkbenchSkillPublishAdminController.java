package com.wanji.web.controller.know;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchSkillPublishService;
import com.wanji.know.dto.workbench.WorkbenchFileData;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 工作台技能公开审核（管理端 / 审核侧）。
 */
@RestController
@RequestMapping("/know/agent/workbench/admin/skill-publish")
@RequiredArgsConstructor
@PreAuthorize("@ss.hasPermi('know:workbench:use') and @ss.hasPermi('know:workbench:skill:publish:review')")
public class WorkbenchSkillPublishAdminController {

    private final WorkbenchSkillPublishService publishService;

    private final ObjectMapper objectMapper;

    @GetMapping
    public AjaxResult list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String reviewer,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Long pageNum,
            @RequestParam(defaultValue = "10") Long pageSize) {
        boolean reviewerMe = "me".equalsIgnoreCase(reviewer);
        return AjaxResult.success(publishService.adminList(
            SecurityUtils.getUsername(), status, reviewerMe, deptId, keyword, pageNum, pageSize));
    }

    @GetMapping("/{requestId}")
    public AjaxResult detail(@PathVariable Long requestId) {
        return AjaxResult.success(publishService.adminDetail(SecurityUtils.getUsername(), requestId));
    }

    @GetMapping("/{requestId}/logs")
    public AjaxResult logs(@PathVariable Long requestId) {
        return AjaxResult.success(publishService.logs(SecurityUtils.getUsername(), requestId));
    }

    @GetMapping("/{requestId}/files/content")
    public AjaxResult fileContent(@PathVariable Long requestId, @RequestParam String path) {
        return AjaxResult.success(publishService.requestFileContent(SecurityUtils.getUsername(), requestId, path));
    }

    @GetMapping("/{requestId}/files/download")
    public ResponseEntity<byte[]> fileDownload(@PathVariable Long requestId, @RequestParam String path) {
        return fileResponse(publishService.requestFileDownload(SecurityUtils.getUsername(), requestId, path));
    }

    private static ResponseEntity<byte[]> fileResponse(WorkbenchFileData data) {
        String path = data.getPath() == null ? "file" : data.getPath();
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
            .contentType(MediaType.parseMediaType(data.getMime()))
            .body(data.getBytes());
    }

    @PutMapping("/{requestId}")
    public AjaxResult review(@PathVariable Long requestId, @RequestBody(required = false) Map<String, Object> body) {
        String action = stringValue(body, "action");
        String comment = stringValue(body, "comment");
        String checklistJson = null;
        if (body != null && body.get("checklist") != null) {
            try {
                checklistJson = objectMapper.writeValueAsString(body.get("checklist"));
            } catch (Exception ignored) {
                checklistJson = null;
            }
        }
        publishService.review(SecurityUtils.getUsername(), requestId, action, comment, checklistJson);
        return AjaxResult.success();
    }

    @PutMapping("/{requestId}/reassign")
    public AjaxResult reassign(@PathVariable Long requestId, @RequestBody(required = false) Map<String, Object> body) {
        publishService.reassign(SecurityUtils.getUsername(), requestId,
            stringValue(body, "reviewerUserKey"), stringValue(body, "reason"));
        return AjaxResult.success();
    }

    private static String stringValue(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return body.get(key).toString();
    }
}
