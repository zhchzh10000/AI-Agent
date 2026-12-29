package com.wanji.web.controller.know;

import com.github.pagehelper.PageInfo;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiModel;
import com.wanji.know.domain.AiSkill;
import com.wanji.know.dto.partner.PartnerAgentOptionVo;
import com.wanji.know.dto.skill.SkillInstanceResponse;
import com.wanji.know.dto.skill.SkillWorkspaceState;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.know.service.IAiAgentService;
import com.wanji.know.service.IAiSkillInstanceService;
import com.wanji.know.service.IAiSkillService;
import com.wanji.know.service.IPartnerSettingsService;
import com.wanji.know.service.ISkillWorkspaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能伙伴 — 个人技能实例与安装
 */
@Tag(name = "智能伙伴")
@RestController
@RequestMapping("/know/partner")
@RequiredArgsConstructor
public class PartnerController extends BaseController {

    private static final String MODEL_TYPE_SKILL = "skill";
    private static final String MODEL_TYPE_FLOW = "flow";

    private final IAiSkillInstanceService aiSkillInstanceService;
    private final IAiSkillService aiSkillService;
    private final IAiAgentService aiAgentService;
    private final ISkillWorkspaceService skillWorkspaceService;
    private final IPartnerSettingsService partnerSettingsService;
    private final AiModelMapper aiModelMapper;

    @Operation(summary = "可选知识库 Agent（已发布，本部门及子部门）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/agents")
    public AjaxResult partnerAgents() {
        List<AiAgent> agents = aiAgentService.listPartnerOpenAgents();
        List<PartnerAgentOptionVo> rows = new ArrayList<>();
        for (AiAgent a : agents) {
            PartnerAgentOptionVo vo = new PartnerAgentOptionVo();
            vo.setId(a.getId());
            vo.setName(a.getName());
            vo.setUniqueKey(a.getUniqueKey());
            vo.setDescription(a.getDescription());
            rows.add(vo);
        }
        return success(rows);
    }

    @Operation(summary = "我的技能实例（个人空间 / 聊天引用）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/my-instances")
    public AjaxResult myInstances() {
        return success(aiSkillInstanceService.listMyInstances(getUsername()));
    }

    @Operation(summary = "实例详情")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/instances/{instanceId}")
    public AjaxResult instanceDetail(@PathVariable Long instanceId) {
        return success(aiSkillInstanceService.getInstanceDetail(instanceId, getUsername()));
    }

    @Operation(summary = "用户个人工作区（整树）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/workspace")
    public AjaxResult userWorkspace() {
        try {
            SkillWorkspaceState st = skillWorkspaceService.loadPartnerUserWorkspace(getUsername());
            return AjaxResult.success("操作成功", st);
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    @Operation(summary = "个人实例工作区文件树")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/instances/{instanceId}/workspace")
    public AjaxResult instanceWorkspace(@PathVariable Long instanceId) {
        try {
            aiSkillInstanceService.requireOwnedInstance(instanceId, getUsername());
            SkillWorkspaceState st = skillWorkspaceService.loadStateByInstance(getUsername(), instanceId);
            return AjaxResult.success("操作成功", st);
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    @Operation(summary = "安装公开技能到个人工作空间")
    @PreAuthorize("@ss.hasPermi('know:skill:use')")
    @PostMapping("/catalog/{catalogId}/install")
    public AjaxResult install(@PathVariable Long catalogId) {
        Long instanceId = aiSkillInstanceService.installFromCatalog(catalogId, getUsername());
        Map<String, Object> body = new HashMap<>();
        body.put("instanceId", instanceId);
        return AjaxResult.success("已安装到个人工作空间", body);
    }

    @Operation(summary = "卸载已安装实例")
    @PreAuthorize("@ss.hasPermi('know:skill:use')")
    @DeleteMapping("/instances/{instanceId}")
    public AjaxResult uninstall(@PathVariable Long instanceId) {
        aiSkillInstanceService.uninstallInstance(instanceId, getUsername());
        return success();
    }

    @Operation(summary = "公开技能目录（分页，带是否已安装）")
    @PreAuthorize("@ss.hasPermi('know:skill:list') or @ss.hasPermi('know:skill:use')")
    @GetMapping("/catalog/public")
    public TableDataInfo publicCatalog(@RequestParam(value = "searchKeyword", required = false) String searchKeyword) {
        startPage();
        String username = getUsername();
        List<AiSkill> catalogs = aiSkillService.selectPartnerPublicCatalog(username, searchKeyword);
        List<SkillInstanceResponse> mine = aiSkillInstanceService.listMyInstances(username);
        Map<Long, Long> installedMap = new HashMap<>();
        for (SkillInstanceResponse inst : mine) {
            if (inst.getCatalogSkillId() != null) {
                installedMap.put(inst.getCatalogSkillId(), inst.getInstanceId());
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AiSkill c : catalogs) {
            Map<String, Object> row = new HashMap<>();
            row.put("catalogSkillId", c.getId());
            row.put("name", c.getName());
            row.put("displayName", c.getDisplayName());
            row.put("description", c.getDescription());
            row.put("iconUrl", c.getIconUrl());
            row.put("skillMdPreview", c.getSkillMdPreview());
            row.put("tags", c.getTags());
            row.put("createBy", c.getCreateBy());
            row.put("publishKey", c.getPublishKey());
            row.put("skillType", c.getSkillType());
            row.put("modelId", c.getModelId());
            Long instId = installedMap.get(c.getId());
            row.put("installed", instId != null);
            row.put("instanceId", instId);
            rows.add(row);
        }
        TableDataInfo rsp = getDataTable(rows);
        rsp.setTotal(new PageInfo<>(catalogs).getTotal());
        return rsp;
    }

    @Operation(summary = "已开启的模型列表（供技能/工具绑定；按 skillType 过滤：skill=技能模型，tool=流模型）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/skill-models")
    public AjaxResult skillModels(@RequestParam(value = "skillType", required = false) String skillType) {
        // tool 型绑流模型，其余（含缺省）绑技能模型
        String modelType = "tool".equalsIgnoreCase(skillType) ? MODEL_TYPE_FLOW : MODEL_TYPE_SKILL;
        List<AiModel> list = aiModelMapper.selectEnabledListByModelType(modelType);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AiModel m : list) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", m.getId());
            row.put("modelName", m.getModelName());
            row.put("modelDesc", m.getModelDesc());
            row.put("providerName", m.getProviderName());
            rows.add(row);
        }
        return success(rows);
    }

    @Operation(summary = "智能伙伴用户偏好")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:list')")
    @GetMapping("/preferences")
    public AjaxResult preferences() {
        return success(partnerSettingsService.load(getUsername()));
    }

    @Operation(summary = "保存智能伙伴用户偏好")
    @PreAuthorize("@ss.hasPermi('know:skill:use')")
    @PutMapping("/preferences")
    public AjaxResult savePreferences(@RequestBody PreferencesBody body) {
        if (body != null) {
            partnerSettingsService.saveSkillModelId(getUsername(), body.getSkillModelId());
        }
        return success();
    }

    @Data
    public static class PreferencesBody {
        private Long skillModelId;
    }
}
