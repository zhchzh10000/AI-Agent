package com.wanji.know.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 飞书 H5 网页语音 JSAPI 鉴权凭据（已废弃，请在外部渠道配置 h5_app 类型）。
 * <p>
 * 兼容旧部署：仍可读 {@code app-id}/{@code app-secret} 或 {@code channel-id}。
 */
@Data
@Component
@ConfigurationProperties(prefix = "wanji.feishu-h5")
public class FeishuH5Properties {

    private String appId;
    private String appSecret;

    /**
     * 可选：外部渠道 ID，仅读取其 config 中的 AppId/AppSecret（不要求当前聊天页智能体与该渠道的 agentId 一致）。
     */
    private Long channelId;
}
