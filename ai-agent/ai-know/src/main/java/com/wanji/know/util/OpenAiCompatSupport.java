package com.wanji.know.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.domain.AiModel;
import com.wanji.know.model.openapi.OpenAiVendorConfigExtras;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 标准 OpenAI 兼容协议工具：构造 {@code /v1/chat/completions} 请求体、解析响应、合并可选参数。
 *
 * <p>技能模型（SimpleClaw 上游，额外叠加 X-SimpleClaw-* header）与流程模型（纯标准 OpenAI，无自定义 header）共用，
 * 避免重复实现 OpenAI 协议。
 */
@Slf4j
public final class OpenAiCompatSupport {

    private OpenAiCompatSupport() {
    }

    /**
     * 由模型管理中的 {@code model_url} 得到 OpenAI 兼容的对话地址。
     * 已含 {@code /chat/completions} 则规范化后使用；已含 {@code /v1}、{@code /v4} 等版本段则追加
     * {@code /chat/completions}；否则追加 {@code /v1/chat/completions}。
     */
    public static String resolveOpenAiChatCompletionsUrl(AiModel m) {
        if (m == null || StrUtil.isBlank(m.getModelUrl())) {
            return "";
        }
        return OpenAiApiEndpoint.parse(m.getModelUrl()).chatCompletionsUrl();
    }

    /**
     * 由消息列表构造标准 OpenAI chat/completions 请求体 JSON。
     *
     * @param model         模型行（取 {@code modelName}）
     * @param modelCfg      模型 config JSON（可选，透传 temperature/topP/maxTokens 等）
     * @param promptMessages 消息列表（SystemMessage/UserMessage/AssistantMessage）
     * @param stream        是否流式
     * @return 请求体 JSON 字符串
     */
    public static String buildOpenAiRequestJsonFromMessages(AiModel model, JSONObject modelCfg,
            List<Message> promptMessages, boolean stream) {
        return buildOpenAiRequestJsonFromMessages(model, modelCfg, promptMessages, stream, null);
    }

    /**
     * 同上，但可附加 {@code user} 字段（OpenAI 协议中的终端用户标识，部分上游网关用于多轮/鉴权/取数隔离）。
     *
     * @param user 终端用户标识；null/空则不写
     */
    public static String buildOpenAiRequestJsonFromMessages(AiModel model, JSONObject modelCfg,
            List<Message> promptMessages, boolean stream, String user) {
        return buildOpenAiRequestJsonFromMessages(model, modelCfg, promptMessages, stream, user, null);
    }

    /**
     * 同上，但可附加 {@code user} 与 {@code flow_id}（流程模型网关路由/隔离用）。
     *
     * @param user   终端用户标识；null/空则不写
     * @param flowId 工作流标识（通常为技能目录名）；null/空则不写
     */
    public static String buildOpenAiRequestJsonFromMessages(AiModel model, JSONObject modelCfg,
            List<Message> promptMessages, boolean stream, String user, String flowId) {
        List<Map<String, Object>> msgs = new ArrayList<>();
        for (Message msg : promptMessages) {
            if (msg instanceof SystemMessage sm) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("role", "system");
                row.put("content", StrUtil.nullToEmpty(sm.getText()));
                msgs.add(row);
            } else if (msg instanceof UserMessage um) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("role", "user");
                row.put("content", StrUtil.nullToEmpty(um.getText()));
                msgs.add(row);
            } else if (msg instanceof AssistantMessage am) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("role", "assistant");
                row.put("content", StrUtil.nullToEmpty(am.getText()));
                msgs.add(row);
            }
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("model", StrUtil.nullToEmpty(model.getModelName()));
        // 默认按调用方传入的 stream（通常非流=false）；模型 config 显式配置了 stream 则透传覆盖
        root.put("stream", stream);
        root.put("messages", msgs);
        if (StrUtil.isNotBlank(user)) {
            root.put("user", user);
        }
        if (StrUtil.isNotBlank(flowId)) {
            root.put("flow_id", flowId);
        }
        mergeOpenAiOptionalParamsFromModelConfig(root, modelCfg);
        OpenAiVendorConfigExtras.mergeIntoRequestRoot(root, modelCfg);
        // 模型 config 里的 stream 优先级最高：显式配置即透传给上游
        if (modelCfg != null && modelCfg.containsKey("stream")) {
            root.put("stream", modelCfg.get("stream"));
        }
        return JSONUtil.toJsonStr(root);
    }

    /**
     * 从 OpenAI chat/completions 响应体中解析出助手回复正文（含 SimpleClaw 文件产物标记格式化）。
     */
    public static String extractAssistantContentFromOpenAiResponse(String body) {
        SimpleClawResponseParser.ParsedSkillModelResponse parsed = SimpleClawResponseParser.parse(body);
        if (CollUtil.isNotEmpty(parsed.artifacts())) {
            log.info("技能模型产出文件 {} 个: {}", parsed.artifacts().size(),
                    parsed.artifacts().stream().map(SimpleClawResponseParser.ArtifactEntry::accessUrl).toList());
        }
        return SkillChatMessageArtifacts.formatAssistantContentForStorage(
                parsed.assistantContent(), parsed.artifacts());
    }

    /**
     * 从 OpenAI 响应体中取出 {@code choices[0].message.content}（纯标准 OpenAI，不走 SimpleClaw 产物解析）。
     * 供流程模型等不涉及文件产物的场景使用。
     */
    public static String extractPlainAssistantContent(String body) {
        if (StrUtil.isBlank(body)) {
            return "";
        }
        try {
            JSONObject root = JSONUtil.parseObj(body);
            cn.hutool.json.JSONArray choices = root.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                return "";
            }
            JSONObject message = choices.getJSONObject(0).getJSONObject("message");
            if (message == null) {
                return "";
            }
            return StrUtil.nullToEmpty(message.getStr("content"));
        } catch (Exception e) {
            log.warn("解析 OpenAI 响应正文失败: {}", e.getMessage());
            return "";
        }
    }

    /**
     * 把模型 config JSON 中的可选参数（temperature/topP/maxTokens）合并进请求体 root。
     */
    public static void mergeOpenAiOptionalParamsFromModelConfig(Map<String, Object> root, JSONObject modelCfg) {
        if (modelCfg == null || modelCfg.isEmpty()) {
            return;
        }
        if (modelCfg.containsKey("temperature")) {
            root.put("temperature", modelCfg.get("temperature"));
        }
        if (modelCfg.containsKey("topP")) {
            root.put("top_p", modelCfg.get("topP"));
        }
        if (modelCfg.containsKey("maxTokens")) {
            root.put("max_tokens", modelCfg.get("maxTokens"));
        } else if (modelCfg.containsKey("max_tokens")) {
            root.put("max_tokens", modelCfg.get("max_tokens"));
        }
    }
}
