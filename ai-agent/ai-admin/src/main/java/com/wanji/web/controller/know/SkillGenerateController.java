package com.wanji.web.controller.know;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.dto.skill.SkillPackageGenerateResult;
import com.wanji.know.service.ISkillMdGenerateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 技能 SKILL.md 一键生成（模型工厂 Chat 模型）。
 */
@Tag(name = "技能 AI 生成")
@RestController
@RequestMapping("/know/skill")
@RequiredArgsConstructor
@Slf4j
public class SkillGenerateController extends BaseController {

    private final ISkillMdGenerateService skillMdGenerateService;

    @Operation(summary = "一键生成技能包草稿", description = "使用系统默认 Chat 模型生成 SKILL.md，并按技能场景按需附带 scripts/、references/、assets/ 下的说明或示例文件")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @PostMapping("/generate-skill-md")
    public AjaxResult generate(@RequestBody GenBody body) {
        try {
            SkillPackageGenerateResult pack = skillMdGenerateService.generateSkillPackage(
                    body.getName(),
                    body.getDisplayName(),
                    body.getDescription(),
                    body.getTags());
            Map<String, Object> data = new HashMap<>();
            data.put("content", pack.getSkillMd());
            data.put("files", pack.getRelatedFiles());
            return AjaxResult.success("操作成功", data);
        } catch (Exception e) {
            log.warn("generate skill md: {}", e.getMessage());
            return AjaxResult.error(e.getMessage());
        }
    }

    @Data
    public static class GenBody {
        private String name;
        private String displayName;
        private String description;
        private String tags;
    }
}
