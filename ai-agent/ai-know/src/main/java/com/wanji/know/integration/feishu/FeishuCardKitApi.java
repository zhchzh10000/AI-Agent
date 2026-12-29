package com.wanji.know.integration.feishu;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.Method;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.UUID;

/**
 * 飞书 CardKit：创建流式卡片实体、更新元素内容、结束流式（与 IM「编辑 text 消息」不同，无单条 20 次编辑上限）。
 *
 * @see <a href="https://open.feishu.cn/document/uAjLw4CM/ukTMukTMukTM/cardkit-v1/card/create">创建卡片实体</a>
 */
@Slf4j
public final class FeishuCardKitApi {

    private static final String CREATE_CARD_URL = "https://open.feishu.cn/open-apis/cardkit/v1/cards";

    /** 与创建卡片 JSON 中一致，长度需符合文档对 element_id 的限制 */
    public static final String STREAM_MARKDOWN_ELEMENT_ID = "feishu_ai_md_1";

    private FeishuCardKitApi() {}

    /**
     * 创建开启流式、可多次更新的卡片实体，返回 card_id。
     */
    public static String createStreamingCardEntity(String tenantAccessToken) {
        if (tenantAccessToken == null || tenantAccessToken.isBlank()) {
            return null;
        }
        JSONObject inner = buildInitialCardJson();
        JSONObject req = JSONUtil.createObj()
                .set("type", "card_json")
                .set("data", inner.toString());
        try {
            String resp = HttpRequest.post(CREATE_CARD_URL)
                    .header("Authorization", "Bearer " + tenantAccessToken)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body(req.toString())
                    .execute()
                    .body();
            JSONObject r = JSONUtil.parseObj(resp);
            Integer code = r.getInt("code");
            if (code == null || code != 0) {
                log.warn("飞书 CardKit 创建卡片失败: {}", resp);
                return null;
            }
            JSONObject data = r.getJSONObject("data");
            if (data == null) {
                return null;
            }
            String cardId = data.getStr("card_id");
            if (cardId == null || cardId.isBlank()) {
                cardId = data.getStr("cardId");
            }
            return cardId != null && !cardId.isBlank() ? cardId.trim() : null;
        } catch (Exception e) {
            log.warn("飞书 CardKit 创建卡片异常: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 全量更新流式 markdown 元素内容。同一张卡片上所有带 sequence 的操作必须严格递增。
     */
    public static boolean putMarkdownElementContent(String tenantAccessToken, String cardId, String elementId,
            String markdown, int sequence) {
        if (tenantAccessToken == null || tenantAccessToken.isBlank() || cardId == null || cardId.isBlank()
                || elementId == null || elementId.isBlank() || sequence < 1) {
            return false;
        }
        markdown = FeishuContentLimits.truncateUtf8BytesForCardKitMarkdown(markdown,
                FeishuContentLimits.CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES);
        String url = "https://open.feishu.cn/open-apis/cardkit/v1/cards/" + cardId + "/elements/" + elementId + "/content";
        JSONObject body = JSONUtil.createObj()
                .set("content", markdown)
                .set("sequence", sequence)
                .set("uuid", UUID.randomUUID().toString());
        try {
            String resp = HttpRequest.put(url)
                    .header("Authorization", "Bearer " + tenantAccessToken)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body(body.toString())
                    .execute()
                    .body();
            JSONObject r = JSONUtil.parseObj(resp);
            Integer code = r.getInt("code");
            if (code == null || code != 0) {
                log.warn("飞书 CardKit 更新元素失败 cardId={} seq={} body={}", cardId, sequence, resp);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("飞书 CardKit 更新元素异常 cardId={} : {}", cardId, e.getMessage());
            return false;
        }
    }

    /**
     * 流式结束后将 streaming_mode 置为 false，避免客户端一直显示「生成中」。
     */
    public static boolean patchStreamingFinished(String tenantAccessToken, String cardId, int sequence) {
        if (tenantAccessToken == null || tenantAccessToken.isBlank() || cardId == null || cardId.isBlank()
                || sequence < 1) {
            return false;
        }
        JSONObject settingsObj = JSONUtil.createObj()
                .set("config", JSONUtil.createObj().set("streaming_mode", false));
        JSONObject body = JSONUtil.createObj()
                .set("settings", settingsObj)
                .set("sequence", sequence)
                .set("uuid", UUID.randomUUID().toString());
        String url = "https://open.feishu.cn/open-apis/cardkit/v1/cards/" + cardId + "/settings";
        try {
            String resp = HttpRequest.of(url)
                    .method(Method.PATCH)
                    .header("Authorization", "Bearer " + tenantAccessToken)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body(body.toString())
                    .execute()
                    .body();
            if (resp == null) {
                resp = "";
            }
            resp = stripBom(resp.trim());
            if (resp.isEmpty() || resp.charAt(0) != '{') {
                log.warn("飞书 CardKit 结束流式响应非 JSON cardId={} seq={} resp={}", cardId, sequence,
                        abbreviateForLog(resp, 800));
                return false;
            }
            JSONObject r = JSONUtil.parseObj(resp);
            Integer code = r.getInt("code");
            if (code == null || code != 0) {
                log.warn("飞书 CardKit 结束流式失败 cardId={} seq={} body={}", cardId, sequence, resp);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("飞书 CardKit 结束流式异常 cardId={} : {}", cardId, e.getMessage());
            return false;
        }
    }

    /**
     * 单元素 markdown + 流式 config；CardKit 流式更新仅支持对固定 element_id 的 content 全量替换，勿在流式过程中 PATCH header。
     * 若改用 div+lark_md 需与开放平台流式元素类型一致后再切换，避免 PUT content 不兼容。
     */
    static JSONObject buildInitialCardJson() {
        // 客户端「打字」节奏：略拉长间隔、略加大步长，减轻端上频繁重排导致的卡顿感
        JSONObject printMs = JSONUtil.createObj()
                .set("default", 120)
                .set("android", 120)
                .set("ios", 120)
                .set("pc", 120);
        JSONObject printStep = JSONUtil.createObj()
                .set("default", 3)
                .set("android", 3)
                .set("ios", 3)
                .set("pc", 3);
        JSONObject streamingConfig = JSONUtil.createObj()
                .set("print_frequency_ms", printMs)
                .set("print_step", printStep)
                .set("print_strategy", "fast");
        JSONObject config = JSONUtil.createObj()
                .set("update_multi", true)
                .set("streaming_mode", true)
                .set("streaming_config", streamingConfig);
        JSONObject md = JSONUtil.createObj()
                .set("tag", "markdown")
                .set("element_id", STREAM_MARKDOWN_ELEMENT_ID)
                .set("content", "正在生成回复…");
        JSONArray elements = JSONUtil.createArray();
        elements.add(md);
        JSONObject body = JSONUtil.createObj().set("elements", elements);
        return JSONUtil.createObj()
                .set("schema", "2.0")
                .set("config", config)
                .set("body", body);
    }

    private static String stripBom(String s) {
        if (s != null && !s.isEmpty() && s.charAt(0) == '\uFEFF') {
            return s.substring(1);
        }
        return s;
    }

    private static String abbreviateForLog(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen) + "…(共" + s.length() + "字符)";
    }
}
