package com.wanji.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 读取项目相关配置
 *
 * @author wanji
 */
@Component
@ConfigurationProperties(prefix = "wanji")
public class WanjiConfig {
    /**
     * 项目名称
     */
    private String name;

    /**
     * 版本
     */
    private String version;

    /**
     * 版权年份
     */
    private String copyrightYear;

    /**
     * 上传路径（磁盘目录，与对外 URL 前缀无关）
     */
    private static String profile;

    /**
     * 上传文件对外访问的 URL 路径前缀（如 /profile、/data），须以 / 开头、无尾随 /。
     * 未配置时默认 /profile。与 {@link #profile} 解耦。
     */
    private static String resourcePrefix;

    /**
     * 获取地址开关
     */
    private static boolean addressEnabled;

    /**
     * 验证码类型
     */
    private static String captchaType;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getCopyrightYear() {
        return copyrightYear;
    }

    public void setCopyrightYear(String copyrightYear) {
        this.copyrightYear = copyrightYear;
    }

    public static String getProfile() {
        return profile;
    }

    public void setProfile(String profile) {
        WanjiConfig.profile = profile;
    }

    public static String getResourcePrefix() {
        if (resourcePrefix == null || resourcePrefix.isEmpty()) {
            return "/profile";
        }
        return resourcePrefix;
    }

    /**
     * 配置项 wanji.resource-prefix / resourcePrefix，如 /data、/profile。
     */
    public void setResourcePrefix(String prefix) {
        WanjiConfig.resourcePrefix = normalizeResourcePrefix(prefix);
    }

    private static String normalizeResourcePrefix(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        if (!t.startsWith("/")) {
            t = "/" + t;
        }
        while (t.length() > 1 && t.endsWith("/")) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }

    public static boolean isAddressEnabled() {
        return addressEnabled;
    }

    public void setAddressEnabled(boolean addressEnabled) {
        WanjiConfig.addressEnabled = addressEnabled;
    }

    public static String getCaptchaType() {
        return captchaType;
    }

    public void setCaptchaType(String captchaType) {
        WanjiConfig.captchaType = captchaType;
    }

    /**
     * 获取导入上传路径
     */
    public static String getImportPath() {
        return getProfile() + "/import";
    }

    /**
     * 获取头像上传路径
     */
    public static String getAvatarPath() {
        return getProfile() + "/avatar";
    }

    /**
     * 获取下载路径
     */
    public static String getDownloadPath() {
        return getProfile() + "/download/";
    }

    /**
     * 获取上传路径
     */
    public static String getUploadPath() {
        return getProfile() + "/upload";
    }


    /**
     * 获取图片上传路径
     */
    public static String getImagePath() {
        return getProfile() + "/image";
    }


    /**
     * 获取 pdf上传路径
     */
    public static String getPdfPath() {
        return getProfile() + "/pdf";
    }

    /**
     * 获取 html上传路径
     */
    public static String getHtmlPath() {
        return getProfile() + "/html";
    }
}
