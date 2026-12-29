package com.wanji.web.controller.know;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.annotation.Anonymous;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.dto.response.FeishuJsapiConfigResponse;
import com.wanji.know.dto.response.FeishuJsapiDiagResponse;
import com.wanji.know.service.IFeishuJsapiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 飞书 H5 网页应用 JSAPI（发布页 / 飞书 App 内打开时使用）。
 */
@Tag(name = "飞书 H5 JSAPI")
@Anonymous
@RestController
@RequiredArgsConstructor
@RequestMapping("/public/feishu")
public class PublicFeishuController extends BaseController {

    private final IFeishuJsapiService feishuJsapiService;

    @Operation(summary = "飞书 H5 JSAPI 鉴权参数")
    @GetMapping("/jsapi-config")
    public AjaxResult jsapiConfig(@RequestParam String url,
            @RequestParam(required = false) String uniqueKey,
            @RequestParam(required = false) String feishuAppId,
            @RequestParam(required = false) Long channelId) {
        if (StrUtil.isBlank(url)) {
            return error("url不能为空");
        }
        try {
            FeishuJsapiConfigResponse cfg = feishuJsapiService.buildJsapiConfig(url, uniqueKey, feishuAppId, channelId);
            return success(cfg);
        } catch (ServiceException e) {
            return error(e.getMessage());
        }
    }

    @Operation(summary = "飞书 H5 JSAPI 凭据诊断（不含 secret）")
    @GetMapping("/jsapi-diag")
    public AjaxResult jsapiDiag(@RequestParam(required = false) String uniqueKey,
            @RequestParam(required = false) String feishuAppId,
            @RequestParam(required = false) Long channelId) {
        FeishuJsapiDiagResponse diag = feishuJsapiService.diagnose(uniqueKey, feishuAppId, channelId);
        return success(diag);
    }
}
