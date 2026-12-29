package com.wanji.web.controller.system;

import com.wanji.common.annotation.Anonymous;
import com.wanji.common.annotation.Log;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.enums.BusinessType;
import com.wanji.common.utils.StringUtils;
import com.wanji.system.domain.SysConfig;
import com.wanji.system.service.ISysConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 站点外观（站点名称、Logo）设置。
 *
 * <p>数据复用 sys_config：{@code sys.site.name}、{@code sys.site.logo}。
 * 读取接口匿名开放，供登录页、发布页等未登录场景使用。</p>
 *
 * @author wanji
 */
@Tag(name = "站点外观设置")
@RestController
@RequestMapping("/system/site")
public class SysSiteSettingController extends BaseController {

    /** 站点名称参数键 */
    private static final String CONFIG_KEY_NAME = "sys.site.name";
    /** 站点 Logo 参数键（存相对路径，如 /profile/upload/2026/...） */
    private static final String CONFIG_KEY_LOGO = "sys.site.logo";

    private static final int NAME_MAX_LENGTH = 50;
    private static final int LOGO_MAX_LENGTH = 255;

    @Autowired
    private ISysConfigService configService;

    /**
     * 站点外观信息（匿名访问）：name/logo 为空字符串表示使用默认值。
     */
    @Operation(summary = "获取站点外观信息")
    @Anonymous
    @GetMapping("/info")
    public AjaxResult info() {
        return success(currentSiteInfo());
    }

    /**
     * 保存站点外观信息。名称或 Logo 为空表示恢复该项默认值。
     */
    @Operation(summary = "保存站点外观信息")
    @PreAuthorize("@ss.hasPermi('system:site:edit')")
    @Log(title = "站点外观", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult save(@RequestBody SiteSettingRequest request) {
        String name = StringUtils.trim(request.getName());
        String logo = StringUtils.trim(request.getLogo());
        if (StringUtils.isNotEmpty(name) && name.length() > NAME_MAX_LENGTH) {
            return error("站点名称不能超过" + NAME_MAX_LENGTH + "个字符");
        }
        if (StringUtils.isNotEmpty(logo)) {
            if (logo.length() > LOGO_MAX_LENGTH) {
                return error("Logo 地址长度不能超过" + LOGO_MAX_LENGTH + "个字符");
            }
            if (!logo.startsWith("/")) {
                return error("Logo 地址格式不正确，请重新上传");
            }
        }
        saveConfig(CONFIG_KEY_NAME, "站点名称", name);
        saveConfig(CONFIG_KEY_LOGO, "站点Logo", logo);
        return success(currentSiteInfo());
    }

    private Map<String, Object> currentSiteInfo() {
        Map<String, Object> data = new HashMap<>();
        data.put("name", StringUtils.defaultString(configService.selectConfigByKey(CONFIG_KEY_NAME)));
        data.put("logo", StringUtils.defaultString(configService.selectConfigByKey(CONFIG_KEY_LOGO)));
        return data;
    }

    /**
     * 写入参数配置。参数配置的 update 语句会跳过空值，因此"恢复默认"直接删除键值，
     * 由前端回退到默认名称/图标；这样也不会在缓存中留下空值。
     */
    private void saveConfig(String configKey, String configName, String configValue) {
        SysConfig existing = findConfig(configKey);
        if (StringUtils.isEmpty(configValue)) {
            if (existing != null) {
                configService.deleteConfigByIds(new Long[]{existing.getConfigId()});
            }
            return;
        }
        if (existing == null) {
            SysConfig config = new SysConfig();
            config.setConfigName(configName);
            config.setConfigKey(configKey);
            config.setConfigValue(configValue);
            config.setConfigType("N");
            config.setRemark("站点外观设置");
            config.setCreateBy(getUsername());
            configService.insertConfig(config);
        } else {
            existing.setConfigValue(configValue);
            existing.setUpdateBy(getUsername());
            configService.updateConfig(existing);
        }
    }

    private SysConfig findConfig(String configKey) {
        SysConfig query = new SysConfig();
        query.setConfigKey(configKey);
        List<SysConfig> list = configService.selectConfigList(query);
        if (list == null) {
            return null;
        }
        return list.stream()
                .filter(item -> configKey.equals(item.getConfigKey()))
                .findFirst()
                .orElse(null);
    }

    /**
     * 站点外观保存请求。空字符串表示恢复默认。
     */
    @Data
    public static class SiteSettingRequest {
        private String name;
        private String logo;
    }
}
