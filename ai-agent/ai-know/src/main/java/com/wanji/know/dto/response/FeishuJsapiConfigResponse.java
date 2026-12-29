package com.wanji.know.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 飞书 H5 JSAPI 鉴权参数（供前端 {@code h5sdk.config} 使用）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FeishuJsapiConfigResponse {

    private String appId;
    private long timestamp;
    private String nonceStr;
    private String signature;
    /** 凭据来源：yml / channel / fallback（便于排查 AppId 是否配对） */
    private String credentialSource;
}
