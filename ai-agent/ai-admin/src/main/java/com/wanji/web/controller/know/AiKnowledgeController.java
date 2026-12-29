package com.wanji.web.controller.know;

import com.wanji.common.annotation.Log;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.common.enums.BusinessType;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.request.CreateKnowledgeRequest;
import com.wanji.know.service.IAiKnowledgeService;
import com.wanji.know.service.IKnowledgeBaseService;
import com.wanji.system.service.ISysDeptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 知识库管理 Controller
 *
 * @author wanji
 */
@Tag(name = "知识库管理")
@RestController
@RequiredArgsConstructor
@RequestMapping("/know/knowledge")
public class AiKnowledgeController extends BaseController {

    private final IAiKnowledgeService aiKnowledgeService;

    private final IKnowledgeBaseService knowledgeBaseService;

    private final ISysDeptService deptService;

    /**
     * 查询知识库管理列表
     */
    @Operation(summary = "获取知识库首页")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("index")
    public TableDataInfo list(AiKnowledge aiKnowledge) {
        startPage();
        List<AiKnowledge> list = aiKnowledgeService.selectAiKnowledgeList(aiKnowledge);
        return getDataTable(list);
    }

    /**
     * 查询知识库管理列表
     */
    @Operation(summary = "获取知识库树（必传parentId）")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("tree")
    public AjaxResult tree(AiKnowledge aiKnowledge) {
        return success(aiKnowledgeService.selectAiKnowledgeTree(aiKnowledge));
    }

    /**
     * 获取知识库管理详细信息
     */
    @Operation(summary = "获取知识库管理详细信息")
    @PreAuthorize("@ss.hasPermi('know:knowledge:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        return success(aiKnowledgeService.getById(id));
    }

    /**
     * 新增知识库管理
     */
    @Operation(summary = "新增知识库")
    @PreAuthorize("@ss.hasPermi('know:knowledge:add')")
    @Log(title = "知识库管理", businessType = BusinessType.INSERT)
    @PostMapping
    @Valid
    public AjaxResult add(@RequestBody CreateKnowledgeRequest aiKnowledge) {
        aiKnowledgeService.createKnowledge(aiKnowledge);
        return success();
    }

    /**
     * 修改知识库管理
     */
    @Operation(summary = "修改知识库")
    @PreAuthorize("@ss.hasPermi('know:knowledge:edit')")
    @Log(title = "知识库管理", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}")
    public AjaxResult edit(@PathVariable Long id, @RequestBody CreateKnowledgeRequest aiKnowledge) {
        aiKnowledgeService.updateKnowledge(id, aiKnowledge);
        return success();
    }

    /**
     * 删除知识库管理
     */
    @Operation(summary = "删除知识库")
    @PreAuthorize("@ss.hasPermi('know:knowledge:remove')")
    @Log(title = "知识库管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}")
    public AjaxResult remove(@PathVariable Long id) {
        aiKnowledgeService.deleteKnowledge(id);
        return success();
    }

    /**
     * 查询知识库管理列表
     */
    @Operation(summary = "索引重建")
    @GetMapping("rebuild")
    public AjaxResult rebuildIndex(@RequestParam String aliasName) throws IOException {
        knowledgeBaseService.rebuildIndex(aliasName);
        return success();
    }

    /**
     * 获取部门树列表（本部门及以下）
     */
    @Operation(summary = "获取部门树列表（本部门及以下）")
    @GetMapping("deptTree")
    public AjaxResult deptTree() {
        return success(deptService.selectDeptTreeListDeptAndChildren());
    }

    /**
     * 获取全部部门树（知识库共享指定部门用）
     */
    @Operation(summary = "获取全部部门树（共享指定部门）")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("shareDeptTree")
    public AjaxResult shareDeptTree() {
        return success(deptService.selectAllDeptTreeList());
    }

    /**
     * 获取知识库树
     */
    @Operation(summary = "使用知识库树")
    @GetMapping("use/tree")
    public AjaxResult useKnowledgeTree(AiKnowledge aiKnowledge) {
        return success(this.aiKnowledgeService.useKnowledgeTree(aiKnowledge));
    }

    @Operation(summary = "获取共享知识库首页（他部门共享的一级卡片）")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("shared/index")
    public TableDataInfo sharedIndex(AiKnowledge aiKnowledge) {
        startPage();
        List<AiKnowledge> list = aiKnowledgeService.selectSharedKnowledgeList(aiKnowledge);
        return getDataTable(list);
    }

    @Operation(summary = "获取共享知识库树（必传parentId，仅含已共享二级目录）")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("shared/tree")
    public AjaxResult sharedTree(AiKnowledge aiKnowledge) {
        return success(aiKnowledgeService.selectSharedKnowledgeTree(aiKnowledge));
    }

    @Operation(summary = "切换二级知识库共享状态（可指定部门范围；deptIds 空表示全部其他部门）")
    @PreAuthorize("@ss.hasPermi('know:knowledge:edit')")
    @Log(title = "知识库共享", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}/share")
    public AjaxResult toggleShare(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body,
                                  @RequestParam(required = false) Boolean shared) {
        boolean shareFlag;
        List<Long> deptIds = null;
        if (body != null && !body.isEmpty()) {
            Object s = body.get("shared");
            shareFlag = s != null && (Boolean.TRUE.equals(s) || "true".equalsIgnoreCase(String.valueOf(s)) || "1".equals(String.valueOf(s)));
            Object idsObj = body.get("deptIds");
            if (idsObj instanceof List) {
                deptIds = new ArrayList<>();
                for (Object o : (List<?>) idsObj) {
                    if (o == null) continue;
                    if (o instanceof Number) {
                        deptIds.add(((Number) o).longValue());
                    } else {
                        try {
                            deptIds.add(Long.parseLong(o.toString().trim()));
                        } catch (NumberFormatException ignored) {
                            // skip
                        }
                    }
                }
            }
        } else {
            shareFlag = Boolean.TRUE.equals(shared);
        }
        aiKnowledgeService.toggleShare(id, shareFlag, deptIds);
        return success();
    }

    @Operation(summary = "查询二级知识库共享部门范围")
    @PreAuthorize("@ss.hasPermi('know:knowledge:list')")
    @GetMapping("/{id}/share-depts")
    public AjaxResult getShareDepts(@PathVariable Long id) {
        List<Long> deptIds = aiKnowledgeService.getShareDeptIds(id);
        return success(Map.of(
                "deptIds", deptIds != null ? deptIds : List.of(),
                "allDepts", deptIds == null || deptIds.isEmpty()
        ));
    }
}
