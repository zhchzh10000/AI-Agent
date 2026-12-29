package com.wanji.web.controller.know;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiSkill;
import com.wanji.know.dto.SkillSaveRequest;
import com.wanji.know.dto.request.SkillStreamRequest;
import com.wanji.know.constant.SkillStreamTimeouts;
import com.wanji.know.service.IAiSkillService;
import com.wanji.know.service.ISkillStreamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 技能中心
 */
@Tag(name = "技能中心")
@RestController
@RequestMapping("/know/skill")
@RequiredArgsConstructor
@Slf4j
public class AiSkillController extends BaseController {

    private final IAiSkillService aiSkillService;
    private final ISkillStreamService skillStreamService;

    @Operation(summary = "技能列表")
    @PreAuthorize("@ss.hasPermi('know:skill:list')")
    @GetMapping("/list")
    public TableDataInfo list(AiSkill query) {
        startPage();
        String username = SecurityUtils.getUsername();
        List<AiSkill> list = aiSkillService.selectVisibleList(query, username);
        return getDataTable(list);
    }

    @Operation(summary = "技能详情（含文件）")
    @PreAuthorize("@ss.hasPermi('know:skill:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        return success(aiSkillService.getDetailWithFiles(id, SecurityUtils.getUsername()));
    }

    @Operation(summary = "新增技能")
    @PreAuthorize("@ss.hasPermi('know:skill:add')")
    @PostMapping
    public AjaxResult add(@RequestBody SkillSaveRequest request) {
        Long id = aiSkillService.createSkill(request, getUsername());
        return AjaxResult.success("操作成功", id);
    }

    @Operation(summary = "修改技能")
    @PreAuthorize("@ss.hasPermi('know:skill:edit')")
    @PutMapping("/{id}")
    public AjaxResult edit(@PathVariable Long id, @RequestBody SkillSaveRequest request) {
        return toAjax(aiSkillService.updateSkill(id, request, getUsername(), SecurityUtils.isAdmin()));
    }

    @Operation(summary = "删除技能")
    @PreAuthorize("@ss.hasPermi('know:skill:remove')")
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(aiSkillService.deleteByIds(ids, getUsername(), SecurityUtils.isAdmin()));
    }

    @Operation(summary = "发布技能（需已配置 SKILL.md）")
    @PreAuthorize("@ss.hasPermi('know:skill:edit')")
    @PostMapping("/{id}/publish")
    public AjaxResult publish(@PathVariable Long id) {
        return toAjax(aiSkillService.publish(id, getUsername(), SecurityUtils.isAdmin()));
    }

    @Operation(summary = "对外发布（需已激活；同时开通页面与 API）")
    @PreAuthorize("@ss.hasPermi('know:skill:edit')")
    @PostMapping("/{id}/external-publish")
    public AjaxResult externalPublish(@PathVariable Long id) {
        return success(aiSkillService.openExternalPublish(id, getUsername(), SecurityUtils.isAdmin()));
    }

    @Operation(summary = "对外下线")
    @PreAuthorize("@ss.hasPermi('know:skill:edit')")
    @PostMapping("/{id}/external-offline")
    public AjaxResult externalOffline(@PathVariable Long id) {
        return success(aiSkillService.closeExternalPublish(id, getUsername(), SecurityUtils.isAdmin()));
    }

    @Operation(summary = "查询对外发布状态")
    @PreAuthorize("@ss.hasPermi('know:skill:edit')")
    @GetMapping("/{id}/publish-info")
    public AjaxResult publishInfo(@PathVariable Long id) {
        return success(aiSkillService.getPublishInfo(id, getUsername(), SecurityUtils.isAdmin()));
    }

    @Operation(summary = "切换公开/私有（仅所有者）")
    @PreAuthorize("@ss.hasPermi('know:skill:edit')")
    @PutMapping("/{id}/visibility")
    public AjaxResult visibility(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        boolean pub = body != null && Boolean.TRUE.equals(body.get("isPublic"));
        return toAjax(aiSkillService.togglePublic(id, pub, getUsername()));
    }

    /**
     * 技能使用页流式问答：使用模型管理中 {@code model_type=skill} 的对话模型；请求体可带附件访问地址列表。
     */
    @Operation(summary = "技能对话（流式，技能模型 + SKILL.md 上下文）")
    @PreAuthorize("@ss.hasPermi('know:skill:use') or @ss.hasPermi('know:skill:add')")
    @PostMapping(value = "/{id}/mock-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter mockStream(@PathVariable Long id, @RequestBody(required = false) SkillStreamRequest body,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        servletResponse.setHeader("Cache-Control", "no-store, no-transform");
        servletResponse.setHeader("X-Accel-Buffering", "no");
        servletResponse.setHeader("Connection", "keep-alive");

        SkillStreamRequest req = body != null ? body : new SkillStreamRequest();
        aiSkillService.incUsageCount(id);
        SseEmitter emitter = new SseEmitter(SkillStreamTimeouts.SSE_EMITTER_MS);
        skillStreamService.streamSkill(id, req, emitter, SecurityUtils.getUsername(), servletRequest);
        return emitter;
    }
}
