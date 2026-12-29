package com.wanji.know.service;

import com.wanji.know.dto.response.FeishuJsapiConfigResponse;
import com.wanji.know.dto.response.FeishuJsapiDiagResponse;

/**
 * 飞书 H5 网页应用 JSAPI 鉴权（jsapi_ticket + 签名）。
 */
public interface IFeishuJsapiService {

    /**
     * 生成 JSAPI 鉴权参数。
     *
     * @param pageUrl     当前页完整 URL（不含 #），须与前端 location.href.split('#')[0] 一致
     * @param uniqueKey   智能体 uniqueKey；按 h5_app 外部渠道解析凭据
     * @param feishuAppId 可选：飞书客户端入口 AppId（URL app_id 等），多 h5 渠道时用于消歧
     * @param channelId   可选：外部渠道 ID（手动指定，兼容旧用法）
     */
    FeishuJsapiConfigResponse buildJsapiConfig(String pageUrl, String uniqueKey, String feishuAppId, Long channelId);

    /** 诊断凭据与飞书 OpenAPI 连通性（不返回 secret） */
    FeishuJsapiDiagResponse diagnose(String uniqueKey, String feishuAppId, Long channelId);
}
