package com.wanji.know.integration.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 缓存飞书「机器人自定义菜单」事件中的操作者展示名（operator_name），按渠道 + open_id 维度，
 * 供后续聊天入库时写入 {@code ai_chat_session.user_key} 与会话标题。
 */
@Component
@Slf4j
public class FeishuOperatorProfileCache {

    private static final long TTL_MS = 90L * 24 * 60 * 60 * 1000;
    private static final int MAX_ENTRIES = 50_000;

    private record Entry(String operatorName, long expiresAt) {
    }

    private final ConcurrentHashMap<String, Entry> map = new ConcurrentHashMap<>();

    private static String cacheKey(Long channelId, String openId) {
        return channelId + ":" + openId;
    }

    public void rememberOperatorName(Long channelId, String openId, String operatorName) {
        if (channelId == null || StrUtil.isBlank(openId) || StrUtil.isBlank(operatorName)) {
            return;
        }
        String name = StrUtil.trim(operatorName);
        if (name.isEmpty()) {
            return;
        }
        map.put(cacheKey(channelId, openId), new Entry(name, System.currentTimeMillis() + TTL_MS));
        if (map.size() > MAX_ENTRIES) {
            pruneExpired();
        }
    }

    /**
     * 解析 HTTP / 长连接统一的 menu_v6 事件体 JSON（event 对象）。
     */
    public void rememberFromMenuEventJson(Long channelId, JSONObject eventObj) {
        if (channelId == null || eventObj == null) {
            return;
        }
        JSONObject operator = eventObj.getJSONObject("operator");
        if (operator == null) {
            log.debug("飞书菜单事件：无 operator channelId={}", channelId);
            return;
        }
        String operatorName = pickStr(operator, "operator_name", "operatorName");
        JSONObject operatorId = operator.getJSONObject("operator_id");
        if (operatorId == null) {
            operatorId = operator.getJSONObject("operatorId");
        }
        String openId = pickStr(operatorId, "open_id", "openId");
        if (StrUtil.isBlank(openId)) {
            log.debug("飞书菜单事件：open_id 为空 channelId={}", channelId);
            return;
        }
        if (StrUtil.isBlank(operatorName)) {
            log.debug("飞书菜单事件：operator_name 为空（需应用权限 application:application.bot.operator_name:readonly）channelId={} openId={}",
                    channelId, openId);
            return;
        }
        rememberOperatorName(channelId, openId, operatorName);
        log.info("飞书菜单事件：已缓存操作者展示名 channelId={} openId={} operatorName={}", channelId, openId, operatorName);
    }

    public Optional<String> findMenuOperatorName(Long channelId, String openId) {
        if (channelId == null || StrUtil.isBlank(openId)) {
            return Optional.empty();
        }
        Entry e = map.get(cacheKey(channelId, openId));
        if (e == null) {
            return Optional.empty();
        }
        if (System.currentTimeMillis() > e.expiresAt) {
            map.remove(cacheKey(channelId, openId), e);
            return Optional.empty();
        }
        return Optional.of(e.operatorName);
    }

    private void pruneExpired() {
        long now = System.currentTimeMillis();
        map.entrySet().removeIf(en -> en.getValue() != null && now > en.getValue().expiresAt);
    }

    private static String pickStr(JSONObject o, String k1, String k2) {
        if (o == null) {
            return null;
        }
        String v = o.getStr(k1);
        if (StrUtil.isNotBlank(v)) {
            return v;
        }
        v = o.getStr(k2);
        return StrUtil.isNotBlank(v) ? v : null;
    }
}
