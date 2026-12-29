package com.wanji.web.controller.know;

import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchSkillPublishService;
import com.wanji.know.agent.workbench.WorkbenchSkillService;
import com.wanji.know.dto.workbench.WorkbenchAdminSkillView;
import com.wanji.know.dto.workbench.WorkbenchFileData;
import com.wanji.know.dto.workbench.WorkbenchSkillDetailView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 工作台技能管理端接口。服务层再校验超级管理员。
 */
@RestController
@RequestMapping("/know/agent/workbench/admin/skills")
@RequiredArgsConstructor
@PreAuthorize("@ss.hasPermi('know:workbench:use')")
public class WorkbenchAdminSkillController {

    private final WorkbenchSkillService skillService;

    private final WorkbenchSkillPublishService publishService;

    @GetMapping
    public AjaxResult list() {
        List<WorkbenchAdminSkillView> views = skillService.adminList(SecurityUtils.getUsername());
        return AjaxResult.success(views);
    }

    @GetMapping("/{id}")
    public AjaxResult detail(@PathVariable Long id) {
        WorkbenchSkillDetailView detail = skillService.adminDetail(SecurityUtils.getUsername(), id);
        return AjaxResult.success(detail);
    }

    @GetMapping("/{id}/files/content")
    public AjaxResult fileContent(@PathVariable Long id, @RequestParam String path) {
        return AjaxResult.success(skillService.adminFileContent(SecurityUtils.getUsername(), id, path));
    }

    @GetMapping("/{id}/files/download")
    public ResponseEntity<byte[]> fileDownload(@PathVariable Long id, @RequestParam String path) {
        return fileResponse(skillService.adminFileDownload(SecurityUtils.getUsername(), id, path));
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

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AjaxResult importSkill(@RequestPart("file") MultipartFile file,
            @RequestParam(value = "scope", required = false) String scope) {
        skillService.requireSuperAdmin(SecurityUtils.getUsername());
        Long skillId = skillService.importSkill(SecurityUtils.getUsername(), file, scope);
        return AjaxResult.success(skillId);
    }

    @DeleteMapping("/{id}")
    public AjaxResult delete(@PathVariable Long id) {
        skillService.deleteSkill(SecurityUtils.getUsername(), id);
        return AjaxResult.success();
    }

    @PostMapping("/{id}/offline")
    public AjaxResult offline(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String userKey = SecurityUtils.getUsername();
        skillService.requireSuperAdmin(userKey);
        publishService.adminOffline(userKey, id, stringValue(body, "reason"));
        return AjaxResult.success();
    }

    @PostMapping("/{id}/publish")
    public AjaxResult publish(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        publishService.exemptPublish(SecurityUtils.getUsername(), id, stringValue(body, "reason"));
        return AjaxResult.success();
    }

    private static String stringValue(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return body.get(key).toString();
    }
}
