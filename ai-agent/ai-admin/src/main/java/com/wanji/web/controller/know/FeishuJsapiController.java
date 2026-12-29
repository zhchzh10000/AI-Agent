package com.wanji.web.controller.know;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.dto.response.FeishuJsapiConfigResponse;
import com.wanji.know.service.IFeishuJsapiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 飞书 H5 JSAPI（管理端聊天页在飞书 App 内打开时使用）。
 */
@Tag(name = "飞书 H5 JSAPI")
@RestController
@RequiredArgsConstructor
@RequestMapping("/know/feishu")
public class FeishuJsapiController extends BaseController {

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
}
