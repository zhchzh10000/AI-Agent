package com.wanji.web.controller.know;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.dto.skill.SkillFilePayload;
import com.wanji.know.dto.skill.SkillFileItem;
import com.wanji.know.dto.skill.SkillWorkspaceState;
import com.wanji.know.service.ISkillWorkspaceService;
import com.wanji.know.service.IAiSkillService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 技能创建阶段：磁盘工作区 + 与前端树/编辑器同步。
 */
@Tag(name = "技能工作区", description = "创建技能时目录与文件同步，根路径在 wanji.profile/skill-workspace/…")
@RestController
@RequestMapping("/know/skill/workspace")
@RequiredArgsConstructor
@Slf4j
public class SkillWorkspaceController extends BaseController {

    private final ISkillWorkspaceService skillWorkspaceService;
    private final IAiSkillService aiSkillService;

    @Operation(summary = "初始化技能目录", description = "创建 references、scripts、assets 与默认 SKILL.md，并返回当前列表")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @PostMapping("/init")
    public AjaxResult init(@RequestBody InitBody body) {
        try {
            if (body == null || body.getName() == null || body.getName().isBlank()) {
                return AjaxResult.error("请填写技能名称");
            }
            SkillWorkspaceState st =
                    skillWorkspaceService.initWorkspace(body.getName(), body.getDisplayName(), getUsername());
            Long skillId =
                    aiSkillService.ensureWorkspaceDraft(body.getName(), body.getDisplayName(),
                            body.getDescription(), body.getTags(), body.getIsPublic(), getUsername());
            st.setSkillId(skillId);
            return AjaxResult.success("操作成功", st);
        } catch (Exception e) {
            log.warn("init workspace: {}", e.getMessage());
            return AjaxResult.error(e.getMessage());
        }
    }

    @Operation(summary = "拉取工作区状态")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @GetMapping("/state")
    public AjaxResult state(@RequestParam("name") String name) {
        try {
            SkillWorkspaceState st = skillWorkspaceService.loadState(name, getUsername());
            Long sid = aiSkillService.findWorkspaceDraftSkillId(name, getUsername());
            if (sid != null) {
                st.setSkillId(sid);
            }
            return AjaxResult.success("操作成功", st);
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    @Operation(summary = "保存 SKILL.md 到磁盘")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @PutMapping("/skill-md")
    public AjaxResult saveSkillMd(@RequestBody Map<String, String> body) {
        try {
            String name = body.get("name");
            String content = body.get("content");
            skillWorkspaceService.writeSkillMd(name, content, getUsername());
            return AjaxResult.success();
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    @Operation(summary = "从 zip 导入技能包到工作区", description = "覆盖当前技能名对应工作区内已有文件；包内需含 SKILL.md")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @PostMapping(value = "/import-zip", consumes = "multipart/form-data")
    public AjaxResult importZip(@RequestParam("name") String skillName,
            @RequestParam(value = "displayName", required = false) String displayName,
            @RequestParam("file") MultipartFile file) {
        try {
            SkillWorkspaceState st = skillWorkspaceService.importWorkspaceFromZip(skillName, displayName, file,
                    getUsername());
            Long skillId =
                    aiSkillService.ensureWorkspaceDraft(skillName, displayName, null, null, null, getUsername());
            st.setSkillId(skillId);
            return AjaxResult.success("已导入并解压", st);
        } catch (Exception e) {
            log.warn("import zip: {}", e.getMessage());
            return AjaxResult.error(e.getMessage());
        }
    }

    @Operation(summary = "上传到 references、scripts 或 assets", description = "参数 kind：ref / script / asset")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @PostMapping(value = "/upload", consumes = "multipart/form-data")
    public AjaxResult upload(@RequestParam("name") String skillName,
            @RequestParam("kind") String kind,
            @RequestParam("file") MultipartFile file) {
        try {
            SkillFileItem it = skillWorkspaceService.uploadToFolder(skillName, kind, file, getUsername());
            AjaxResult r = AjaxResult.success("已上传", null);
            r.put("fileName", it.getServerPath() != null ? it.getServerPath() : it.getPath());
            r.put("serverPath", it.getServerPath());
            r.put("name", it.getName());
            r.put("path", it.getPath());
            r.put("content", it.getContent() != null ? it.getContent() : "");
            return r;
        } catch (Exception e) {
            log.warn("upload: {}", e.getMessage());
            return AjaxResult.error(e.getMessage());
        }
    }

    @Operation(summary = "合并写入一键生成下发的附属文件到磁盘（不写入 SKILL.md，请使用 skill-md 接口）")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @PostMapping("/merge-files")
    public AjaxResult mergeFiles(@RequestBody MergeFilesBody body) {
        try {
            if (body == null || body.getName() == null || body.getName().isBlank()) {
                return AjaxResult.error("缺少技能英文名 name");
            }
            List<SkillFilePayload> payloads = new ArrayList<>();
            List<MergeFilesBody.FileRow> rows = body.getFiles();
            if (rows != null) {
                for (MergeFilesBody.FileRow row : rows) {
                    if (row == null || row.getPath() == null || row.getPath().isBlank()) {
                        continue;
                    }
                    payloads.add(new SkillFilePayload(normalizeVirtPath(row.getPath()),
                            row.getContent() == null ? "" : row.getContent()));
                }
            }
            skillWorkspaceService.mergeWorkspaceFiles(body.getName(), payloads, getUsername());
            return AjaxResult.success();
        } catch (Exception e) {
            log.warn("merge workspace files: {}", e.getMessage());
            return AjaxResult.error(e.getMessage());
        }
    }

    private static String normalizeVirtPath(String path) {
        String p = path.trim().replace('\\', '/');
        if (!p.startsWith("/")) {
            return "/" + p;
        }
        return p;
    }

    @Operation(summary = "删除工作区内文件", description = "虚拟路径，如 /references/x.md、/assets/icon.png，不可删 SKILL.md")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @DeleteMapping("/file")
    public AjaxResult deleteFile(@RequestParam("name") String skillName, @RequestParam("path") String path) {
        try {
            skillWorkspaceService.deleteFile(skillName, path, getUsername());
            return AjaxResult.success("已删除", null);
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    @Data
    public static class InitBody {
        private String name;
        private String displayName;
        /** 与工作区草稿同步 */
        private String description;
        private String tags;
        private Boolean isPublic;
    }

    @Data
    public static class MergeFilesBody {
        private String name;
        private List<FileRow> files;

        @Data
        public static class FileRow {
            private String path;
            private String content;
        }
    }
}
