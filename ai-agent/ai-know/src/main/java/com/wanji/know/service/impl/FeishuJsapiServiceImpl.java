package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.config.FeishuH5Properties;
import com.wanji.know.constant.FeishuAccessMode;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiExternalChannel;
import com.wanji.know.dto.feishu.FeishuAppConfig;
import com.wanji.know.dto.response.FeishuJsapiConfigResponse;
import com.wanji.know.dto.response.FeishuJsapiDiagResponse;
import com.wanji.know.integration.feishu.FeishuChannelRuntime;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiExternalChannelMapper;
import com.wanji.know.service.IFeishuJsapiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeishuJsapiServiceImpl implements IFeishuJsapiService {

    private final AiExternalChannelMapper externalChannelMapper;
    private final AiAgentMapper agentMapper;
    private final FeishuH5Properties feishuH5Properties;

    @Override
    public FeishuJsapiConfigResponse buildJsapiConfig(String pageUrl, String uniqueKey, String feishuAppId,
            Long channelId) {
        pageUrl = normalizePageUrl(pageUrl);
        if (StrUtil.isBlank(pageUrl)) {
            throw new ServiceException("url 不能为空");
        }
        CredentialResolveResult resolved = resolveFeishuCredentials(uniqueKey, feishuAppId, channelId);
        FeishuAppConfig cfg = resolved.config();
        if (cfg == null || StrUtil.isBlank(cfg.getAppId()) || StrUtil.isBlank(cfg.getAppSecret())) {
            throw new ServiceException(resolved.errorHint() != null ? resolved.errorHint()
                    : "未配置飞书 H5 语音凭据：请在外部渠道新增「应用跳转」类型并绑定当前智能体");
        }
        String token = fetchTenantAccessToken(cfg.getAppId(), cfg.getAppSecret());
        if (StrUtil.isBlank(token)) {
            throw new ServiceException("获取飞书 access_token 失败，请检查 AppId/AppSecret 是否与入口飞书应用一致");
        }
        String ticket = fetchJsapiTicket(token);
        if (StrUtil.isBlank(ticket)) {
            throw new ServiceException("获取飞书 jsapi_ticket 失败");
        }
        long timestamp = System.currentTimeMillis();
        String nonceStr = UUID.randomUUID().toString().replace("-", "");
        String signature = signJsapi(ticket, nonceStr, timestamp, pageUrl);
        log.info("飞书 H5 JSAPI 签名: source={}, appId={}, uniqueKey={}, entryAppId={}, url={}",
                resolved.source(), cfg.getAppId(), uniqueKey, feishuAppId, pageUrl);
        return new FeishuJsapiConfigResponse(cfg.getAppId(), timestamp, nonceStr, signature, resolved.source());
    }

    private record CredentialResolveResult(FeishuAppConfig config, String source, String errorHint) {
        CredentialResolveResult(FeishuAppConfig config, String source) {
            this(config, source, null);
        }
    }

    /** 与前端 location.href.split('#')[0] 对齐，避免重复编码导致签名不一致 */
    private static String normalizePageUrl(String pageUrl) {
        if (pageUrl == null) {
            return "";
        }
        String u = pageUrl.trim();
        for (int i = 0; i < 2 && u.contains("%"); i++) {
            try {
                String decoded = URLDecoder.decode(u, StandardCharsets.UTF_8);
                if (decoded.equals(u)) {
                    break;
                }
                u = decoded;
            } catch (Exception e) {
                break;
            }
        }
        return u;
    }

    /**
     * 解析 H5 JSAPI 凭据，优先级：
     * 1. uniqueKey + feishuAppId（或仅一条 h5_app）→ 智能体绑定的 h5_app 渠道
     * 2. 请求 channelId 或 yml channel-id → 指定 h5_app 渠道
     * 3. application.yml wanji.feishu-h5（废弃，兼容旧部署）
     */
    private CredentialResolveResult resolveFeishuCredentials(String uniqueKey, String feishuAppId,
            Long requestChannelId) {
        if (StrUtil.isNotBlank(uniqueKey)) {
            CredentialResolveResult fromAgent = loadH5ConfigByUniqueKey(uniqueKey.trim(), feishuAppId);
            if (fromAgent.config() != null || fromAgent.errorHint() != null) {
                return fromAgent;
            }
        }
        Long channelId = requestChannelId != null ? requestChannelId : feishuH5Properties.getChannelId();
        if (channelId != null) {
            FeishuAppConfig fromChannel = loadH5ChannelConfig(channelId);
            if (fromChannel != null) {
                return new CredentialResolveResult(fromChannel, "channel");
            }
            log.warn("飞书 H5 channel-id={} 未找到或未启用 h5_app 渠道", channelId);
        }
        if (StrUtil.isNotBlank(feishuH5Properties.getAppId())
                && StrUtil.isNotBlank(feishuH5Properties.getAppSecret())) {
            log.warn("飞书 H5 凭据来自 application.yml，建议在外部渠道配置 h5_app 类型");
            FeishuAppConfig cfg = new FeishuAppConfig();
            cfg.setAppId(feishuH5Properties.getAppId().trim());
            cfg.setAppSecret(feishuH5Properties.getAppSecret().trim());
            return new CredentialResolveResult(cfg, "yml");
        }
        return new CredentialResolveResult(null, "none");
    }

    private CredentialResolveResult loadH5ConfigByUniqueKey(String uniqueKey, String feishuAppId) {
        AiAgent agent = agentMapper.selectOne(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey).last("LIMIT 1"));
        if (agent == null) {
            return new CredentialResolveResult(null, "none");
        }
        List<AiExternalChannel> channels = externalChannelMapper.selectList(
                new LambdaQueryWrapper<AiExternalChannel>()
                        .eq(AiExternalChannel::getChannelType, "feishu")
                        .eq(AiExternalChannel::getAccessMode, FeishuAccessMode.H5_APP)
                        .eq(AiExternalChannel::getAgentId, agent.getId())
                        .eq(AiExternalChannel::getStatus, "1")
                        .eq(AiExternalChannel::getDelFlag, "0")
                        .orderByAsc(AiExternalChannel::getId));
        if (channels.isEmpty()) {
            return new CredentialResolveResult(null, "none");
        }
        String entryAppId = StrUtil.isNotBlank(feishuAppId) ? feishuAppId.trim() : null;
        if (entryAppId != null) {
            for (AiExternalChannel ch : channels) {
                FeishuAppConfig cfg = FeishuChannelRuntime.parseFeishuConfig(ch.getConfig());
                if (cfg != null && entryAppId.equals(StrUtil.trim(cfg.getAppId()))) {
                    return new CredentialResolveResult(cfg, "h5_agent_app");
                }
            }
            return new CredentialResolveResult(null, "none",
                    "未找到与入口 AppId（" + entryAppId + "）匹配的应用跳转渠道，请检查外部渠道配置");
        }
        if (channels.size() == 1) {
            return new CredentialResolveResult(FeishuChannelRuntime.parseFeishuConfig(channels.get(0).getConfig()),
                    "h5_agent");
        }
        return new CredentialResolveResult(null, "none",
                "该智能体绑定了 " + channels.size() + " 个应用跳转渠道，请从飞书工作台打开页面"
                        + "（URL 需含 app_id 参数）或手动指定 channelId");
    }

    private FeishuAppConfig loadH5ChannelConfig(Long channelId) {
        AiExternalChannel ch = externalChannelMapper.selectById(channelId);
        if (ch == null || !"feishu".equals(ch.getChannelType()) || !FeishuAccessMode.isH5App(ch.getAccessMode())
                || !"1".equals(ch.getStatus()) || !"0".equals(ch.getDelFlag())) {
            return null;
        }
        return FeishuChannelRuntime.parseFeishuConfig(ch.getConfig());
    }

    private static String fetchTenantAccessToken(String appId, String appSecret) {
        try {
            String tokenBody = JSONUtil.createObj()
                    .set("app_id", appId)
                    .set("app_secret", appSecret)
                    .toString();
            String tokenResp = HttpRequest.post("https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal")
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body(tokenBody)
                    .execute()
                    .body();
            JSONObject tr = JSONUtil.parseObj(tokenResp);
            Integer code = tr.getInt("code");
            if (code == null || code != 0) {
                log.warn("飞书 tenant_access_token 失败: {}", tokenResp);
                return null;
            }
            return tr.getStr("tenant_access_token");
        } catch (Exception e) {
            log.warn("飞书 tenant_access_token 异常: {}", e.getMessage());
            return null;
        }
    }

    private static String fetchJsapiTicket(String tenantAccessToken) {
        try {
            String resp = HttpRequest.post("https://open.feishu.cn/open-apis/jssdk/ticket/get")
                    .header("Authorization", "Bearer " + tenantAccessToken)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body("{}")
                    .execute()
                    .body();
            JSONObject o = JSONUtil.parseObj(resp);
            Integer code = o.getInt("code");
            if (code == null || code != 0) {
                log.warn("飞书 jsapi_ticket 失败: {}", resp);
                return null;
            }
            JSONObject data = o.getJSONObject("data");
            return data != null ? data.getStr("ticket") : null;
        } catch (Exception e) {
            log.warn("飞书 jsapi_ticket 异常: {}", e.getMessage());
            return null;
        }
    }

    static String signJsapi(String ticket, String nonceStr, long timestamp, String url) {
        String verifyStr = "jsapi_ticket=" + ticket
                + "&noncestr=" + nonceStr
                + "&timestamp=" + timestamp
                + "&url=" + url;
        return DigestUtil.sha1Hex(verifyStr.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public FeishuJsapiDiagResponse diagnose(String uniqueKey, String feishuAppId, Long channelId) {
        CredentialResolveResult resolved = resolveFeishuCredentials(uniqueKey, feishuAppId, channelId);
        FeishuAppConfig cfg = resolved.config();
        if (cfg == null || StrUtil.isBlank(cfg.getAppId()) || StrUtil.isBlank(cfg.getAppSecret())) {
            String hint = resolved.errorHint() != null ? resolved.errorHint()
                    : "未配置 AppId/AppSecret：请在外部渠道新增 h5_app 类型并绑定智能体";
            return new FeishuJsapiDiagResponse(false, resolved.source(), null, false, false, hint);
        }
        String token = fetchTenantAccessToken(cfg.getAppId(), cfg.getAppSecret());
        boolean tokenOk = StrUtil.isNotBlank(token);
        boolean ticketOk = false;
        if (tokenOk) {
            ticketOk = StrUtil.isNotBlank(fetchJsapiTicket(token));
        }
        String hint;
        if (!tokenOk) {
            hint = "access_token 获取失败：AppId/AppSecret 错误或不是当前入口使用的飞书应用";
        } else if (!ticketOk) {
            hint = "jsapi_ticket 获取失败：请确认应用已发布且具备网页应用能力";
        } else {
            hint = "服务端凭据正常；若手机仍失败，请核对 H5 可信域名与地址栏 IP:端口 一致";
        }
        return new FeishuJsapiDiagResponse(true, resolved.source(), cfg.getAppId(), tokenOk, ticketOk, hint);
    }
}
