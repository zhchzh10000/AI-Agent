package com.wanji.know.model.openapi;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * OpenAI 兼容厂商（Moonshot/Kimi、部分第三方网关）在 chat/completions 根级需要的扩展字段。<br/>
 * Spring AI {@code OpenAiChatOptions#setExtraBody} 会将键<strong>扁平</strong>到请求 JSON 根级（与设计文档一致）。
 */
public final class OpenAiVendorConfigExtras {

    private OpenAiVendorConfigExtras() {
    }

    /**
     * @param modelCfg 模型管理中 {@code AiModel.config} 解析得到的 JSON；可为 {@code null}
     * @return 供 {@link org.springframework.ai.openai.OpenAiChatOptions.Builder#extraBody(Map)} 使用；never {@code null}
     */
    public static Map<String, Object> mergeForSpringAiExtraBody(JSONObject modelCfg) {
        if (modelCfg == null || modelCfg.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Object> merged = new LinkedHashMap<>();

        JSONObject extraBody = modelCfg.getJSONObject("extraBody");
        if (extraBody != null && !extraBody.isEmpty()) {
            merged.putAll(jsonObjectToNestedMap(extraBody));
        }

        /*
         * 其他厂商（非 Kimi 2.x 常见链路）：顶层 thinking 对象，如 { "type": "disabled" }。
         */
        if (modelCfg.containsKey("thinking")) {
            merged.put("thinking", hutoolLeafToPlain(modelCfg.get("thinking")));
        }

        /*
         * Kimi 2.x：根级 chat_template_kwargs，如 { "thinking": false }。
         */
        if (modelCfg.containsKey("chat_template_kwargs")) {
            merged.put("chat_template_kwargs", hutoolLeafToPlain(modelCfg.get("chat_template_kwargs")));
        }

        return merged;
    }

    /**
     * GLM 等推理模型：若 config 未显式关闭思考，补全 {@code thinking.type=enabled}，
     * 避免仅改 UI 文案但未写入请求体导致上游不返回 {@code delta.reasoning}。
     */
    public static void ensureGlmThinkingEnabled(String modelName, JSONObject modelCfg, Map<String, Object> merged) {
        if (modelName == null || merged == null) {
            return;
        }
        if (!modelName.toLowerCase(Locale.ROOT).contains("glm")) {
            return;
        }
        if (isThinkingExplicitlyDisabled(modelCfg, merged)) {
            return;
        }
        if (!merged.containsKey("thinking")) {
            merged.put("thinking", Map.of("type", "enabled"));
        }
        Object kwargs = merged.get("chat_template_kwargs");
        if (kwargs instanceof Map<?, ?> km) {
            if (!km.containsKey("thinking")) {
                Map<String, Object> copy = new LinkedHashMap<>();
                km.forEach((k, v) -> copy.put(String.valueOf(k), v));
                copy.put("thinking", true);
                merged.put("chat_template_kwargs", copy);
            }
        } else if (modelCfg == null || !modelCfg.containsKey("chat_template_kwargs")) {
            merged.putIfAbsent("chat_template_kwargs", Map.of("thinking", true));
        }
    }

    static boolean isThinkingExplicitlyDisabled(JSONObject modelCfg, Map<String, Object> merged) {
        Object thinking = merged != null ? merged.get("thinking") : null;
        if (thinking instanceof Map<?, ?> tm) {
            Object type = tm.get("type");
            if (type != null && "disabled".equalsIgnoreCase(String.valueOf(type))) {
                return true;
            }
        }
        if (Boolean.FALSE.equals(thinking)) {
            return true;
        }
        Object kwargs = merged != null ? merged.get("chat_template_kwargs") : null;
        if (kwargs instanceof Map<?, ?> km && Boolean.FALSE.equals(km.get("thinking"))) {
            return true;
        }
        if (modelCfg != null && modelCfg.containsKey("thinking")) {
            Object cfgThinking = modelCfg.get("thinking");
            if (cfgThinking instanceof JSONObject jo) {
                Object type = jo.get("type");
                if (type != null && "disabled".equalsIgnoreCase(String.valueOf(type))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 将 Vendor 额外字段并入手工组装的 REST 请求体（如技能 SSE 直通上游）。
     */
    public static void mergeIntoRequestRoot(Map<String, Object> root, JSONObject modelCfg) {
        if (root == null || modelCfg == null || modelCfg.isEmpty()) {
            return;
        }
        mergeForSpringAiExtraBody(modelCfg).forEach(root::put);
    }

    static Map<String, Object> jsonObjectToNestedMap(JSONObject jo) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (jo == null) {
            return map;
        }
        for (String k : jo.keySet()) {
            map.put(k, hutoolLeafToPlain(jo.get(k)));
        }
        return map;
    }

    static Object hutoolLeafToPlain(Object o) {
        if (o instanceof JSONObject jo) {
            return jsonObjectToNestedMap(jo);
        }
        if (o instanceof JSONArray arr) {
            List<Object> list = new ArrayList<>(arr.size());
            for (int i = 0; i < arr.size(); i++) {
                list.add(hutoolLeafToPlain(arr.get(i)));
            }
            return list;
        }
        return o;
    }
}
