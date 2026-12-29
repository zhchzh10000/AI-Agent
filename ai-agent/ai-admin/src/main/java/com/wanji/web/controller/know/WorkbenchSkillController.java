package com.wanji.web.controller.know;

import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchSkillPublishService;
import com.wanji.know.agent.workbench.WorkbenchSkillService;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.dto.workbench.WorkbenchFileData;
import com.wanji.know.dto.workbench.WorkbenchSkillView;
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
import org.springframework.web.bind.annotation.PutMapping;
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
 * 工作台技能接口（MVP：列表与启用开关）。
 */
@RestController
@RequestMapping("/know/agent/workbench")
@RequiredArgsConstructor
@PreAuthorize("@ss.hasAnyPermi('know:workbench:use,know:general:work')")
public class WorkbenchSkillController {

    private final WorkbenchSkillService skillService;

    private final WorkbenchSkillPublishService publishService;

    private final IGeneralAgentConfigService generalAgentConfigService;

    @GetMapping("/skills")
    public AjaxResult listSkills() {
        requireWorkbenchOrGeneralWork();
        List<WorkbenchSkillView> views = skillService.listSkills(SecurityUtils.getUsername());
        return AjaxResult.success(views);
    }

    @GetMapping("/skills/max-enabled")
    public AjaxResult maxEnabled() {
        requireWorkbenchOrGeneralWork();
        return AjaxResult.success(Map.of("maxEnabledSkills", skillService.getMaxEnabledSkills()));
    }

    @GetMapping("/skills/{instanceId}")
    public AjaxResult detail(@PathVariable Long instanceId) {
        requireWorkbenchOrGeneralWork();
        return AjaxResult.success(skillService.userDetail(SecurityUtils.getUsername(), instanceId));
    }

    @GetMapping("/skills/{instanceId}/files/content")
    public AjaxResult fileContent(@PathVariable Long instanceId, @RequestParam String path) {
        requireWorkbenchOrGeneralWork();
        return AjaxResult.success(skillService.userFileContent(SecurityUtils.getUsername(), instanceId, path));
    }

    @GetMapping("/skills/{instanceId}/files/download")
    public ResponseEntity<byte[]> fileDownload(@PathVariable Long instanceId, @RequestParam String path) {
        requireWorkbenchOrGeneralWork();
        return fileResponse(skillService.userFileDownload(SecurityUtils.getUsername(), instanceId, path));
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

    @GetMapping("/skills/capabilities")
    public AjaxResult capabilities() {
        requireWorkbenchOrGeneralWork();
        String userKey = SecurityUtils.getUsername();
        boolean workbench = SecurityUtils.hasPermi("know:workbench:use");
        return AjaxResult.success(Map.of(
            "canImport", workbench && skillService.canImport(userKey),
            "canGenerate", workbench && skillService.canGenerate(userKey),
            "canReview", workbench && publishService.canReview(userKey),
            "canExemptPublish", workbench && skillService.isSuperAdmin(userKey),
            "maxEnabledSkills", skillService.getMaxEnabledSkills()
        ));
    }

    @PostMapping(value = "/skills/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@ss.hasPermi('know:workbench:use') and @ss.hasPermi('know:workbench:skill:import')")
    public AjaxResult importSkill(@RequestPart("file") MultipartFile file,
            @RequestParam(value = "scope", required = false) String scope) {
        Long skillId = skillService.importSkill(SecurityUtils.getUsername(), file, scope);
        return AjaxResult.success(skillId);
    }

    @DeleteMapping("/skills/{instanceId}")
    @PreAuthorize("@ss.hasPermi('know:workbench:use') and @ss.hasPermi('know:workbench:skill:delete')")
    public AjaxResult delete(@PathVariable Long instanceId) {
        skillService.deleteOwnSkill(SecurityUtils.getUsername(), instanceId);
        return AjaxResult.success();
    }

    @PutMapping("/skills/{id}/enabled")
    @PreAuthorize("@ss.hasAnyPermi('know:workbench:use,know:general:work')")
    public AjaxResult setEnabled(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        requireWorkbenchOrGeneralWork();
        boolean enabled = body != null && Boolean.TRUE.equals(body.get("enabled"));
        skillService.setEnabled(id, enabled, SecurityUtils.getUsername());
        return AjaxResult.success();
    }

    /** 普通工作台权限，或 GENERAL 工作模式已开放且具备 know:general:work。 */
    private void requireWorkbenchOrGeneralWork() {
        if (SecurityUtils.hasPermi("know:workbench:use")) {
            return;
        }
        if (!SecurityUtils.hasPermi("know:general:work") || !generalAgentConfigService.isWorkModeEnabled()) {
            throw new com.wanji.know.exception.GeneralAgentException("没有工作台权限",
                    com.wanji.common.constant.HttpStatus.FORBIDDEN);
        }
    }
}
