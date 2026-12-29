package com.wanji.web.controller.system;


import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.system.domain.SysApiKey;
import com.wanji.system.domain.dto.CreateApiKeyDto;
import com.wanji.system.service.ISysApiKeyService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@RestController
@RequestMapping("/system/api/key")
@RequiredArgsConstructor
public class SysApiKeyController extends BaseController {

    private final ISysApiKeyService apiKeyService;


    @Operation(summary = "创建API Key")
    @PostMapping
    @Valid
    public AjaxResult create(@RequestBody CreateApiKeyDto dto) {
        String rawKey = apiKeyService.generate(dto);
        return AjaxResult.success("API Key 创建成功，请立即复制保存！", rawKey);
    }

    @Operation(summary = "删除API Key")
    @DeleteMapping("/{id}")
    public AjaxResult delete(@PathVariable Long id) {
        apiKeyService.removeById(id);
        return AjaxResult.success();
    }

    @Operation(summary = "更新API Key")
    @PutMapping("/{id}")
    public AjaxResult update(@PathVariable Long id, @RequestBody CreateApiKeyDto dto) {
        SysApiKey sysApiKey = new SysApiKey().setId(id);
        if (StrUtil.isNotBlank(dto.getName())) {
            sysApiKey.setName(dto.getName());
        }
        if (dto.getExpireDay() != null) {
            sysApiKey.setExpiresAt(Instant.now().plus(dto.getExpireDay(), ChronoUnit.DAYS));
        }
        if (StrUtil.isNotBlank(dto.getRemark())) {
            sysApiKey.setRemark(dto.getRemark());
        }
        apiKeyService.updateById(sysApiKey);
        return AjaxResult.success();
    }

    @Operation(summary = "查询API Key列表")
    @GetMapping("/list")
    public TableDataInfo list() {
        startPage();
        if (isAdmin()) {
            return getDataTable(apiKeyService.list(Wrappers.<SysApiKey>lambdaQuery().orderByDesc(SysApiKey::getUpdateTime)));
        }
        return getDataTable(apiKeyService.list(Wrappers.<SysApiKey>lambdaQuery().eq(SysApiKey::getOwnerId, getUserId()).orderByDesc(SysApiKey::getUpdateTime)));
    }
}
