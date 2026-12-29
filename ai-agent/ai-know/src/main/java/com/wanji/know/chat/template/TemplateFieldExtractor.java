package com.wanji.know.chat.template;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.model.ModelManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从附件模板正文抽取待填字段：{占位符}、表格空位、___下划线、【待填】标记等。
 * <p>
 * useLlm=true 时走一次轻量 LLM 结构化抽取；超时/失败退化正则兜底；正则也抽不到返回空列表（上游降级回 ATTACHMENT_KB_JOINT）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TemplateFieldExtractor {

    private final ChatTurnConfig config;
    private final ModelManager modelManager;

    private static final String SYSTEM_PROMPT = """
            你是模板字段抽取器。从【模板正文】中识别所有待填字段，输出严格 JSON（不要任何解释、不要 markdown 代码块）：
            {
              "fields": [
                {"key": "原始占位符或标识", "label": "字段可读名称", "context": "该字段在模板中的上下文一句", "type": "placeholder|table_cell|blank_line|other"}
              ]
            }
            抽取规则：
            1. 识别 {占位符}、<占位符>、【待填】、___下划线、表格中留空的单元格、`项目：___`等待填位置。
            2. label 为该字段的人话名称，用于后续检索（如 {project_name} → 项目名称）。
            3. context 为该字段附近一句话，帮助检索匹配。
            4. 跳过非待填的普通正文；最多返回 30 个字段，按出现顺序。
            只输出 JSON。
            """;

    private static final Pattern PLACEHOLDER = Pattern.compile("[{<【]([^}】>]{1,40})[}>】]");
    private static final Pattern UNDERLINE = Pattern.compile("_{3,}");
    private static final Pattern LABEL_UNDERLINE = Pattern.compile("([\\u4e00-\\u9fa5A-Za-z0-9]{2,20})[:：]\\s*_{2,}");

    /**
     * @param attachment 模板附件
     * @param aiModelId  模型 id
     * @return 抽取到的字段列表（空表示非模板或抽取失败）
     */
    public List<TemplateField> extract(AiChatAttachment attachment, Long aiModelId) {
        if (attachment == null || StrUtil.isBlank(attachment.getContentText())) {
            return List.of();
        }
        String content = attachment.getContentText().trim();
        int max = Math.max(1, config.getTemplateFieldMax());
        ChatTurnConfig.AttachmentIntentDetect cfg = config.getAttachmentIntentDetect();

        List<TemplateField> fields;
        if (cfg.isUseLlm()) {
            fields = extractByLlmMultiSegment(content, aiModelId, cfg);
            if (CollUtil.isEmpty(fields)) {
                log.warn("[TemplateField] LLM 抽取失败/超时，退化正则");
                fields = extractByRegex(content);
            }
        } else {
            fields = extractByRegex(content);
        }
        if (fields.size() > max) {
            fields = fields.subList(0, max);
        }
        log.info("[TemplateField] 抽取字段 {} 个 file={}", fields.size(), attachment.getFileName());
        return fields;
    }

    /** 超长模板分段抽取后按 label 去重合并，减少尾部字段漏抽。 */
    private List<TemplateField> extractByLlmMultiSegment(
            String content, Long aiModelId, ChatTurnConfig.AttachmentIntentDetect cfg) {
        int seg = Math.max(2000, cfg.getTemplateExtractSegmentChars());
        int overlap = Math.max(0, Math.min(seg / 2, cfg.getTemplateExtractSegmentOverlap()));
        int maxSeg = Math.max(1, cfg.getTemplateExtractMaxSegments());
        long timeoutMs = cfg.getTemplateFieldExtractTimeoutMs();

        if (content.length() <= seg) {
            return extractByLlm(content, aiModelId, timeoutMs);
        }

        Set<String> seen = new LinkedHashSet<>();
        List<TemplateField> merged = new ArrayList<>();
        int step = Math.max(1, seg - overlap);
        int segments = 0;
        for (int start = 0; start < content.length() && segments < maxSeg; start += step, segments++) {
            int end = Math.min(content.length(), start + seg);
            String piece = content.substring(start, end);
            List<TemplateField> part = extractByLlm(piece, aiModelId, timeoutMs);
            for (TemplateField f : part) {
                if (f == null || StrUtil.isBlank(f.getLabel())) {
                    continue;
                }
                if (seen.add(f.getLabel().trim())) {
                    merged.add(f);
                }
            }
            if (end >= content.length()) {
                break;
            }
        }
        if (CollUtil.isEmpty(merged)) {
            // 分段都失败时再试全文头一段（已在循环内做过），返回空让上层走正则
            return List.of();
        }
        log.info("[TemplateField] 分段抽取 segments={} fields={}", segments, merged.size());
        return merged;
    }

    private List<TemplateField> extractByLlm(String content, Long aiModelId, long timeoutMs) {
        try {
            Object model = modelManager.getChatModel(aiModelId);
            if (!(model instanceof ChatModel chatModel)) {
                return List.of();
            }
            String sample = content.length() > 8000 ? content.substring(0, 8000) : content;
            List<Message> messages = new ArrayList<>();
            messages.add(new SystemMessage(SYSTEM_PROMPT));
            messages.add(new UserMessage("【模板正文】\n" + sample));
            String raw = callWithTimeout(chatModel, messages, timeoutMs);
            if (StrUtil.isBlank(raw)) {
                return List.of();
            }
            String json = extractJson(raw);
            if (StrUtil.isBlank(json)) {
                return List.of();
            }
            JSONObject obj = JSONUtil.parseObj(json);
            JSONArray arr = obj.getJSONArray("fields");
            if (arr == null || arr.isEmpty()) {
                return List.of();
            }
            Set<String> seen = new LinkedHashSet<>();
            List<TemplateField> out = new ArrayList<>();
            for (Object o : arr) {
                if (!(o instanceof JSONObject jo)) {
                    continue;
                }
                String key = jo.getStr("key");
                String label = jo.getStr("label");
                if (StrUtil.isBlank(key) && StrUtil.isBlank(label)) {
                    continue;
                }
                String normLabel = StrUtil.blankToDefault(label, key).trim();
                if (!seen.add(normLabel)) {
                    continue;
                }
                out.add(TemplateField.builder()
                        .key(StrUtil.blankToDefault(key, normLabel).trim())
                        .label(normLabel)
                        .context(StrUtil.blankToDefault(jo.getStr("context"), "").trim())
                        .type(StrUtil.blankToDefault(jo.getStr("type"), "other").trim())
                        .build());
            }
            return out;
        } catch (Exception e) {
            log.warn("[TemplateField] LLM 抽取异常: {}", e.getMessage());
            return List.of();
        }
    }

    /** 正则兜底：抽 {占位符} 与 `标签：___`。 */
    List<TemplateField> extractByRegex(String content) {
        Set<String> seen = new LinkedHashSet<>();
        List<TemplateField> out = new ArrayList<>();
        Matcher m = LABEL_UNDERLINE.matcher(content);
        while (m.find() && out.size() < config.getTemplateFieldMax()) {
            String label = m.group(1).trim();
            if (seen.add(label)) {
                out.add(TemplateField.builder().key(label).label(label).context("").type("blank_line").build());
            }
        }
        Matcher ph = PLACEHOLDER.matcher(content);
        while (ph.find() && out.size() < config.getTemplateFieldMax()) {
            String label = ph.group(1).trim();
            if (label.isEmpty() || !seen.add(label)) {
                continue;
            }
            out.add(TemplateField.builder().key(ph.group()).label(label).context("").type("placeholder").build());
        }
        return out;
    }

    private String callWithTimeout(ChatModel chatModel, List<Message> messages, long timeoutMs) throws Exception {
        CompletableFuture<String> future = CompletableFuture.supplyAsync(() -> {
            var resp = chatModel.call(new Prompt(messages));
            if (resp != null && resp.getResult() != null && resp.getResult().getOutput() != null) {
                return resp.getResult().getOutput().getText();
            }
            return null;
        });
        if (timeoutMs > 0) {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        }
        return future.get();
    }

    private String extractJson(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        String text = raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return null;
    }
}
