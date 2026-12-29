package com.wanji.know.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 飞书 H5 JSAPI 凭据诊断（不含 secret / ticket）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FeishuJsapiDiagResponse {

    private boolean configured;
    /** yml / channel / fallback / none */
    private String credentialSource;
    private String appId;
    private boolean accessTokenOk;
    private boolean jsapiTicketOk;
    private String hint;
}
