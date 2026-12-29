package com.wanji.know.integration.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.constant.FeishuAccessMode;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiExternalChannel;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.feishu.FeishuAppConfig;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiExternalChannelMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 飞书开放平台 HTTP 事件（URL 校验、卡片交互等）。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FeishuEventCallbackService {

    private static final String CHANNEL_FEISHU = "feishu";

    private final FeishuKbSelectionService kbSelectionService;
    private final AiExternalChannelMapper externalChannelMapper;
    private final AiAgentMapper agentMapper;
    private final FeishuOperatorProfileCache feishuOperatorProfileCache;

    /**
     * @return 原样作为 HTTP body 返回的 JSON 字符串
     */
    public String handleEventBody(String body) {
        if (body == null || body.isEmpty()) {
            return "{}";
        }
        JSONObject root;
        try {
            root = JSONUtil.parseObj(body);
        } catch (Exception e) {
            log.warn("飞书事件非 JSON: {}", e.getMessage());
            return "{}";
        }
        if ("url_verification".equals(root.getStr("type"))) {
            String challenge = root.getStr("challenge");
            return JSONUtil.createObj().set("challenge", challenge).toString();
        }
        if (root.containsKey("encrypt")) {
            log.warn("飞书事件为加密包，请在开放平台配置 Encrypt Key 并在服务端解密后处理");
            return cardCallbackToast("error", "事件已加密，请配置解密或关闭事件加密");
        }
        JSONObject header = root.getJSONObject("header");
        String eventType = header != null ? header.getStr("event_type") : null;
        if ("card.action.trigger".equals(eventType)) {
            return tryHandleCardAction(root.getJSONObject("event"));
        }
        if ("application.bot.menu_v6".equals(eventType)) {
            JSONObject eventObj = root.getJSONObject("event");
            String appId = header != null ? firstHeaderStr(header, "app_id", "appId") : null;
            Long channelId = findFeishuChannelIdByAppId(appId);
            if (channelId == null) {
                log.warn("飞书菜单 HTTP 事件：未匹配到本地渠道 appId={}", appId);
            } else {
                feishuOperatorProfileCache.rememberFromMenuEventJson(channelId, eventObj);
            }
            return "{}";
        }
        return "{}";
    }

    private static String firstHeaderStr(JSONObject header, String k1, String k2) {
        if (header == null) {
            return null;
        }
        String v = header.getStr(k1);
        if (StrUtil.isNotBlank(v)) {
            return v;
        }
        v = header.getStr(k2);
        return StrUtil.isNotBlank(v) ? v : null;
    }

    private Long findFeishuChannelIdByAppId(String appId) {
        if (StrUtil.isBlank(appId)) {
            return null;
        }
        String needle = appId.trim();
        List<AiExternalChannel> rows = externalChannelMapper.selectList(
                new LambdaQueryWrapper<AiExternalChannel>()
                        .eq(AiExternalChannel::getChannelType, CHANNEL_FEISHU)
                        .eq(AiExternalChannel::getDelFlag, "0"));
        if (rows == null) {
            return null;
        }
        for (AiExternalChannel ch : rows) {
            if (ch == null || !FeishuAccessMode.isImBot(ch.getAccessMode())) {
                continue;
            }
            FeishuAppConfig cfg = FeishuChannelRuntime.parseFeishuConfig(ch.getConfig());
            if (cfg != null && needle.equals(StrUtil.trim(cfg.getAppId()))) {
                return ch.getId();
            }
        }
        return null;
    }

    /**
     * 卡片交互必须在约 3s 内返回合法 JSON；仅返回空对象可能导致客户端 200671。
     */
    private static String cardCallbackToast(String type, String zhCn) {
        return JSONUtil.createObj()
                .set("toast", JSONUtil.createObj()
                        .set("type", type)
                        .set("i18n", JSONUtil.createObj().set("zh_cn", zhCn)))
                .toString();
    }

    private String tryHandleCardAction(JSONObject event) {
        if (event == null) {
            return cardCallbackToast("error", "事件数据为空");
        }
        JSONObject action = event.getJSONObject("action");
        if (action == null) {
            return cardCallbackToast("error", "缺少 action");
        }
        String valueStr = extractActionValueString(action);
        if (valueStr == null || valueStr.isEmpty()) {
            log.warn("飞书卡片 action.value 为空，action={}", action);
            return cardCallbackToast("error", "缺少按钮参数");
        }
        JSONObject val = JSONUtil.parseObj(valueStr);
        Long channelId = parseLongField(val, "channelId");
        Long kbId = parseLongField(val, "kbId");
        if (channelId == null || kbId == null) {
            return cardCallbackToast("error", "参数不完整");
        }
        JSONObject operator = event.getJSONObject("operator");
        String openId = operator != null ? operator.getStr("open_id") : null;
        if (openId == null) {
            openId = operator != null ? operator.getStr("openId") : null;
        }
        JSONObject context = event.getJSONObject("context");
        String chatId = context != null ? context.getStr("open_chat_id") : null;
        if (chatId == null && context != null) {
            chatId = context.getStr("openChatId");
        }
        if (openId == null || chatId == null) {
            log.warn("卡片回调缺少 open_id 或 open_chat_id");
            return cardCallbackToast("error", "无法识别操作者或会话");
        }
        AiExternalChannel ch = externalChannelMapper.selectById(channelId);
        if (ch == null || !"1".equals(ch.getStatus())) {
            return cardCallbackToast("warning", "渠道不可用");
        }
        AiAgent agent = agentMapper.selectById(ch.getAgentId());
        if (agent == null) {
            return cardCallbackToast("warning", "智能体不存在");
        }
        java.util.List<Long> saved = kbSelectionService.toggleKbInSelection(channelId, openId, chatId, agent, kbId);
        if (saved == null) {
            log.warn("飞书卡片切换知识库未通过校验 channelId={} openId={} kbId={}（若为旧卡片可能是 JSON 数字精度问题，请让机器人重新发知识库卡片）",
                    channelId, openId, kbId);
            return cardCallbackToast("warning", "该知识库不可用或未绑定当前智能体");
        }
        log.info("飞书卡片切换知识库 channelId={} openId={} kbId={} saved={}", channelId, openId, kbId, saved);
        List<AiKnowledge> allKbs = kbSelectionService.listParentKbBoundToAgent(agent);
        String cardJson = FeishuInteractiveKbCard.buildContentJson(channelId, allKbs, saved);
        String toastZh = saved.isEmpty() ? "已取消全部知识库，请重新选择" : "已更新知识库选择，可直接提问";
        return cardCallbackSuccessWithUpdatedCard(toastZh, JSONUtil.parseObj(cardJson));
    }

    /**
     * 卡片交互成功：toast + 用 raw 数据替换当前消息卡片内容，客户端可见选中状态。
     */
    private static String cardCallbackSuccessWithUpdatedCard(String toastZh, JSONObject cardData) {
        return JSONUtil.createObj()
                .set("toast", JSONUtil.createObj()
                        .set("type", "success")
                        .set("i18n", JSONUtil.createObj().set("zh_cn", toastZh)))
                .set("card", JSONUtil.createObj()
                        .set("type", "raw")
                        .set("data", cardData))
                .toString();
    }

    /**
     * 飞书可能将 action.value 传为 JSON 字符串或已解析的对象，统一成字符串再解析。
     */
    private static String extractActionValueString(JSONObject action) {
        Object raw = action.get("value");
        if (raw == null) {
            return null;
        }
        if (raw instanceof String s) {
            return s;
        }
        if (raw instanceof JSONObject jo) {
            return jo.toString();
        }
        if (raw instanceof Map<?, ?> m) {
            return JSONUtil.toJsonStr(m);
        }
        return Objects.toString(raw, null);
    }

    /**
     * 兼容 channelId/kbId 为字符串或数字；雪花 ID 必须以字符串形式出现在卡片 value 中，避免精度丢失。
     */
    private static Long parseLongField(JSONObject val, String key) {
        if (val == null || StrUtil.isBlank(key)) {
            return null;
        }
        Object o = val.get(key);
        if (o == null) {
            return null;
        }
        if (o instanceof Long l) {
            return l;
        }
        if (o instanceof Integer i) {
            return i.longValue();
        }
        if (o instanceof Number n) {
            return n.longValue();
        }
        if (o instanceof String s) {
            if (StrUtil.isBlank(s)) {
                return null;
            }
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
