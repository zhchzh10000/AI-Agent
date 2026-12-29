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
import com.wanji.know.domain.AiExternalChannel;
import com.wanji.know.service.IAiExternalChannelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Tag(name = "外部渠道")
@RestController
@RequestMapping("/tool/channel")
public class AiExternalChannelController extends BaseController {

    @Autowired
    private IAiExternalChannelService externalChannelService;

    @Operation(summary = "分页查询外部渠道")
    @PreAuthorize("@ss.hasPermi('tool:channel:list')")
    @GetMapping("/list")
    public TableDataInfo list(AiExternalChannel query) {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        Page<AiExternalChannel> page = new Page<>(pageDomain.getPageNum(), pageDomain.getPageSize());
        IPage<AiExternalChannel> result = externalChannelService.selectChannelPage(page, query);
        result.getRecords().forEach(this::maskFeishuSecret);
        TableDataInfo rsp = new TableDataInfo(result.getRecords(), result.getTotal());
        rsp.setCode(HttpStatus.SUCCESS);
        rsp.setMsg("查询成功");
        return rsp;
    }

    @Operation(summary = "详情")
    @PreAuthorize("@ss.hasPermi('tool:channel:query')")
    @GetMapping("/{id}")
    public AjaxResult getInfo(@PathVariable Long id) {
        AiExternalChannel ch = externalChannelService.getById(id);
        maskFeishuSecret(ch);
        return success(ch);
    }

    @Operation(summary = "新增")
    @PreAuthorize("@ss.hasPermi('tool:channel:add')")
    @Log(title = "外部渠道", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody AiExternalChannel body) {
        body.setCreateBy(getUsername());
        return toAjax(externalChannelService.save(body));
    }

    @Operation(summary = "修改")
    @PreAuthorize("@ss.hasPermi('tool:channel:edit')")
    @Log(title = "外部渠道", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody AiExternalChannel body) {
        body.setUpdateBy(getUsername());
        return toAjax(externalChannelService.updateById(body));
    }

    @Operation(summary = "删除")
    @PreAuthorize("@ss.hasPermi('tool:channel:remove')")
    @Log(title = "外部渠道", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids) {
        return toAjax(externalChannelService.removeByIds(java.util.Arrays.asList(ids)));
    }

    @Operation(summary = "切换状态")
    @PreAuthorize("@ss.hasPermi('tool:channel:edit')")
    @Log(title = "外部渠道", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus")
    public AjaxResult changeStatus(@RequestBody AiExternalChannel body) {
        if (body.getId() == null || StringUtils.isEmpty(body.getStatus())) {
            return error("参数错误");
        }
        externalChannelService.changeStatus(body.getId(), body.getStatus());
        return success();
    }

    private void maskFeishuSecret(AiExternalChannel ch) {
        if (ch == null || ch.getConfig() == null) {
            return;
        }
        try {
            cn.hutool.json.JSONObject o = cn.hutool.json.JSONUtil.parseObj(ch.getConfig());
            if (o.containsKey("appSecret") && o.getStr("appSecret") != null && o.getStr("appSecret").length() > 4) {
                o.set("appSecret", o.getStr("appSecret").substring(0, 4) + "****");
                ch.setConfig(o.toString());
            }
        } catch (Exception ignored) {
        }
    }
}
