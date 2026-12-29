package com.wanji.web.controller.know;

import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchArtifactService;
import com.wanji.know.domain.AiAgentArtifact;
import com.wanji.know.dto.workbench.WorkbenchArtifactView;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/**
 * 工作台产物接口。
 */
@RestController
@RequestMapping("/know/agent/workbench")
@RequiredArgsConstructor
@PreAuthorize("@ss.hasAnyPermi('know:workbench:use,know:general:work')")
public class WorkbenchArtifactController {

    private final WorkbenchArtifactService artifactService;

    @GetMapping("/artifacts")
    public AjaxResult list(@RequestParam Long sessionId) {
        List<WorkbenchArtifactView> views = artifactService.list(sessionId, SecurityUtils.getUsername());
        return AjaxResult.success(views);
    }

    @GetMapping("/artifacts/{id}")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        String username = SecurityUtils.getUsername();
        AiAgentArtifact artifact = artifactService.get(id, username);
        Path file = artifactService.resolvePath(id, username);
        FileSystemResource resource = new FileSystemResource(file);

        MediaType mediaType;
        try {
            mediaType = artifact.getMime() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(artifact.getMime());
        } catch (Exception e) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        String encoded = URLEncoder.encode(artifact.getName(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
            .contentType(mediaType)
            .contentLength(file.toFile().length())
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
            .body(resource);
    }
}
