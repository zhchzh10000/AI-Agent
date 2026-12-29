package com.wanji.web.controller.tool;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wanji.common.annotation.Log;
import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.PageDomain;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.common.core.page.TableSupport;
import com.wanji.common.enums.BusinessType;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.domain.AiModel;
import com.wanji.know.service.IAiModelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * AI 模型管理 Controller
 *
 * @author wanji
 * @date 2026-02-11
 */
@Tag(name = "模型管理")
@RestController
@RequestMapping("/tool/model")
public class AiModelController extends BaseController {

    @Autowired
    private IAiModelService aiModelService;

    @Operation(summary = "分页查询模型列表")
    @PreAuthorize("@ss.hasPermi('tool:model:list')")
    @GetMapping("/list")
    public TableDataInfo list(AiModel aiModel) {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        Page<AiModel> page = new Page<>(pageDomain.getPageNum(), pageDomain.getPageSize());
        IPage<AiModel> result = aiModelService.selectModelList(page, aiModel);
        result.getRecords().forEach(this::maskApiKey);
        TableDataInfo rsp = new TableDataInfo(result.getRecords(), result.getTotal());
        rsp.setCode(HttpStatus.SUCCESS);
        rsp.setMsg("查询成功");
        return rsp;
    }

    @Operation(summary = "根据ID查询模型详情")
    @PreAuthorize("@ss.hasPermi('tool:model:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        return success(aiModelService.getById(id));
    }

    @Operation(summary = "新增模型")
    @PreAuthorize("@ss.hasPermi('tool:model:add')")
    @Log(title = "模型管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody AiModel aiModel) {
        aiModel.setCreateBy(getUsername());
        return toAjax(aiModelService.save(aiModel));
    }

    @Operation(summary = "修改模型")
    @PreAuthorize("@ss.hasPermi('tool:model:edit')")
    @Log(title = "模型管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody AiModel aiModel) {
        aiModel.setUpdateBy(getUsername());
        return toAjax(aiModelService.updateById(aiModel));
    }

    @Operation(summary = "删除模型")
    @PreAuthorize("@ss.hasPermi('tool:model:remove')")
    @Log(title = "模型管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(aiModelService.removeByIds(java.util.Arrays.asList(ids)));
    }

    @Operation(summary = "切换模型状态")
    @PreAuthorize("@ss.hasPermi('tool:model:edit')")
    @Log(title = "模型管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody AiModel aiModel) {
        if (aiModel.getId() == null || StringUtils.isEmpty(aiModel.getStatus())) {
            return error("参数错误");
        }
        aiModelService.changeStatus(aiModel.getId(), aiModel.getStatus());
        return success();
    }

    private void maskApiKey(AiModel m) {
        if (m.getApiKey() != null && m.getApiKey().length() > 4) {
            m.setApiKey(m.getApiKey().substring(0, 4) + "****");
        }
    }
}
