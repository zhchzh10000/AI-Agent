package com.wanji.know.integration.feishu;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.domain.AiKnowledge;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 飞书消息卡片（interactive）：知识库快捷按钮，value 供 HTTP 回调解析 channelId/kbId。
 */
public final class FeishuInteractiveKbCard {

    private static final int MAX_BUTTONS = 5;

    private FeishuInteractiveKbCard() {}

    public static String buildContentJson(long channelId, List<AiKnowledge> kbs) {
        return buildContentJson(channelId, kbs, (List<Long>) null);
    }

    /**
     * @param selectedKbId 非空时：顶部展示已选状态；按钮可点击切换（与多选列表重载一致）。
     */
    public static String buildContentJson(long channelId, List<AiKnowledge> kbs, Long selectedKbId) {
        if (selectedKbId == null) {
            return buildContentJson(channelId, kbs, (List<Long>) null);
        }
        return buildContentJson(channelId, kbs, List.of(selectedKbId));
    }

    /**
     * @param selectedKbIds 非空时：顶部展示多选回显（名称顿号拼接），已选中的按钮均置灰；未选可点选。
     */
    public static String buildContentJson(long channelId, List<AiKnowledge> kbs, List<Long> selectedKbIds) {
        JSONArray elements = new JSONArray();
        if (CollUtil.isNotEmpty(selectedKbIds)) {
            String picked = kbDisplayNamesJoined(kbs, selectedKbIds);
            elements.add(divPlain("✅ 当前已选：" + picked));
            elements.add(divPlain("可点击未选中的知识库切换；多选可发 kb:知识库ID，英文逗号分隔；发「重选知识库」可清空后重选。"));
        } else {
            elements.add(divPlain("请选择知识库（可点击按钮；多选可发 kb:知识库ID，英文逗号分隔）"));
        }
        Set<Long> selectedSet = CollUtil.isEmpty(selectedKbIds)
                ? Collections.emptySet()
                : new HashSet<>(selectedKbIds);
        JSONArray actions = new JSONArray();
        int n = Math.min(MAX_BUTTONS, kbs.size());
        for (int i = 0; i < n; i++) {
            AiKnowledge k = kbs.get(i);
            String name = StrUtil.blankToDefault(k.getName(), "KB" + k.getId());
            String label = name.length() > 22 ? name.substring(0, 20) + "…" : name;
            boolean selected = selectedSet.contains(k.getId());
            if (selected) {
                label = "✓ " + label;
            }
            // 雪花 ID 必须用字符串：JSON 数字超过 JS Number 安全整数会丢精度，回传后 kbId 对不上导致校验失败
            JSONObject value = JSONUtil.createObj()
                    .set("channelId", String.valueOf(channelId))
                    .set("kbId", String.valueOf(k.getId()));
            // 必须为 JSON 对象，不能是字符串：长连接里 SDK 反序列化 P2CardActionTrigger 时 action.value 需为对象，否则 Gson 报 Expected BEGIN_OBJECT but was STRING
            JSONObject btn = JSONUtil.createObj()
                    .set("tag", "button")
                    .set("type", selected ? "default" : "primary")
                    .set("text", JSONUtil.createObj().set("tag", "plain_text").set("content", label))
                    .set("value", value);
            actions.add(btn);
        }
        elements.add(JSONUtil.createObj().set("tag", "action").set("actions", actions));
        return JSONUtil.createObj()
                .set("config", JSONUtil.createObj().set("wide_screen_mode", true))
                .set("elements", elements)
                .toString();
    }

    private static String kbDisplayName(List<AiKnowledge> kbs, Long kbId) {
        if (kbs == null || kbId == null) {
            return "知识库";
        }
        for (AiKnowledge k : kbs) {
            if (kbId.equals(k.getId())) {
                return StrUtil.blankToDefault(k.getName(), "KB" + k.getId());
            }
        }
        return "知识库 " + kbId;
    }

    /** 多选回显：按传入顺序去重后，用顿号拼接名称 */
    private static String kbDisplayNamesJoined(List<AiKnowledge> kbs, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        LinkedHashSet<Long> uniq = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null && id > 0) {
                uniq.add(id);
            }
        }
        if (uniq.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (Long id : uniq) {
            if (i++ > 0) {
                sb.append("、");
            }
            sb.append(kbDisplayName(kbs, id));
        }
        String s = sb.toString();
        final int maxChars = 900;
        if (s.length() > maxChars) {
            return s.substring(0, maxChars) + "…";
        }
        return s;
    }

    private static JSONObject divPlain(String text) {
        return JSONUtil.createObj()
                .set("tag", "div")
                .set("text", JSONUtil.createObj().set("tag", "plain_text").set("content", text == null ? "" : text));
    }
}
