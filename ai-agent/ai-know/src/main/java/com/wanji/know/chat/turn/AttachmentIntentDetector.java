package com.wanji.know.chat.turn;

import cn.hutool.core.util.StrUtil;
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
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 附件场景意图识别：判断本轮属于纯附件问答 / 图片提取 / 模板填表 / 附件+KB 联合。
 * <p>
 * useLlm=true 时走一次轻量 LLM（复用 query-rewrite 同款 ChatModel 通道）做判断；
 * 超时或失败退化为规则判断。无附件时返回 null（不进入附件意图分流）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AttachmentIntentDetector {

    private final ChatTurnConfig config;
    private final ModelManager modelManager;

    private static final String SYSTEM_PROMPT = """
            你是附件场景意图分类器。基于【用户问题】与【附件信息】，输出严格 JSON（不要任何解释、不要 markdown 代码块）：
            {
              "intent": "PURE_ATTACHMENT | IMAGE_EXTRACT | TEMPLATE_FILL | ATTACHMENT_KB_JOINT",
              "confidence": 0.0~1.0,
              "reason": "简短理由"
            }
            判定规则：
            1. IMAGE_EXTRACT：用户主要想识别/提取附件里图片或截图中的内容（如「提取图片内容」「图里写了什么」「识别图中文字」），且附件含图片。
            2. TEMPLATE_FILL：用户想按附件模板/表格结构，从知识库中抽取信息逐项填写（如「按模板填表」「根据附件格式从知识库抽取」「填充附件中的字段」），或附件本身是空模板/表格待填。
            3. PURE_ATTACHMENT：用户仅就附件本身提问/总结/概括，不涉及知识库（如「附件内容是啥」「总结附件」「附件里有什么」）。
            4. ATTACHMENT_KB_JOINT：需要结合附件与知识库联合作答（默认）。
            只输出 JSON。
            """;

    private static final Pattern TEMPLATE_PATTERN = Pattern.compile(
            "按.*模板|填表|填写|填充|根据附件.*抽取|按附件.*格式|从知识库.*填|模板.*填");
    private static final Pattern IMAGE_PATTERN = Pattern.compile(
            "提取图片|图片内容|图中|图里|截图|识别图|图片里|看图|如图所示");
    private static final Pattern PURE_ATTACHMENT_PATTERN = Pattern.compile(
            "附件内容|总结附件|概括附件|附件有啥|附件里有|附件.*是什么|附件.*讲了|说一下附件|看看附件");

    /**
     * @param userMessage      用户最新问题
     * @param attachments      本轮可用附件（非空）
     * @param kbSelected       是否选了知识库
     * @param aiModelId        模型 id（LLM 识别用）
     * @return 意图；无附件或开关关闭返回 null
     */
    public AttachmentIntent detect(String userMessage, List<AiChatAttachment> attachments,
                                   boolean kbSelected, Long aiModelId) {
        if (StrUtil.isBlank(userMessage) || attachments == null || attachments.isEmpty()) {
            return null;
        }
        ChatTurnConfig.AttachmentIntentDetect cfg = config.getAttachmentIntentDetect();
        if (!cfg.isEnabled()) {
            return null;
        }
        if (cfg.isUseLlm()) {
            AttachmentIntent llm = detectByLlm(userMessage, attachments, kbSelected, aiModelId, cfg);
            if (llm != null) {
                log.info("[AttachmentIntent] LLM intent={} query=\"{}\"", llm,
                        StrUtil.brief(userMessage, 60));
                return llm;
            }
            log.warn("[AttachmentIntent] LLM 识别失败/超时，退化规则");
        }
        AttachmentIntent rule = detectByRule(userMessage, attachments, kbSelected);
        log.info("[AttachmentIntent] 规则 intent={} query=\"{}\"", rule, StrUtil.brief(userMessage, 60));
        return rule;
    }

    private AttachmentIntent detectByLlm(String userMessage, List<AiChatAttachment> attachments,
                                         boolean kbSelected, Long aiModelId,
                                         ChatTurnConfig.AttachmentIntentDetect cfg) {
        try {
            Object model = modelManager.getChatModel(aiModelId);
            if (!(model instanceof ChatModel chatModel)) {
                return null;
            }
            List<Message> messages = buildMessages(userMessage, attachments, kbSelected);
            String raw = callWithTimeout(chatModel, messages, cfg.getIntentDetectTimeoutMs());
            if (StrUtil.isBlank(raw)) {
                return null;
            }
            String json = extractJson(raw);
            if (StrUtil.isBlank(json)) {
                return null;
            }
            JSONObject obj = JSONUtil.parseObj(json);
            String intentStr = obj.getStr("intent");
            if (StrUtil.isBlank(intentStr)) {
                return null;
            }
            try {
                return AttachmentIntent.valueOf(intentStr.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                return null;
            }
        } catch (Exception e) {
            log.warn("[AttachmentIntent] LLM 调用异常: {}", e.getMessage());
            return null;
        }
    }

    private List<Message> buildMessages(String userMessage, List<AiChatAttachment> attachments,
                                        boolean kbSelected) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(SYSTEM_PROMPT));
        StringBuilder user = new StringBuilder();
        user.append("【用户问题】\n").append(userMessage).append("\n\n");
        user.append("【知识库是否选中】").append(kbSelected ? "是" : "否").append("\n\n");
        user.append("【附件信息】\n");
        int max = Math.min(3, attachments.size());
        for (int i = 0; i < max; i++) {
            AiChatAttachment att = attachments.get(i);
            String name = att.getFileName() != null ? att.getFileName() : ("附件" + (i + 1));
            String snippet = att.getContentText() != null ? att.getContentText().trim() : "";
            if (snippet.length() > 400) {
                snippet = snippet.substring(0, 400) + "…";
            }
            user.append("- 文件名：").append(name).append("；正文片段：").append(snippet).append("\n");
        }
        messages.add(new UserMessage(user.toString()));
        return messages;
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

    /** 规则回退：与 LLM 同语义的关键词判定。 */
    AttachmentIntent detectByRule(String userMessage, List<AiChatAttachment> attachments, boolean kbSelected) {
        String msg = userMessage.trim();
        if (IMAGE_PATTERN.matcher(msg).find()) {
            return AttachmentIntent.IMAGE_EXTRACT;
        }
        if (TEMPLATE_PATTERN.matcher(msg).find()) {
            return kbSelected ? AttachmentIntent.TEMPLATE_FILL : AttachmentIntent.PURE_ATTACHMENT;
        }
        if (PURE_ATTACHMENT_PATTERN.matcher(msg).find()) {
            return AttachmentIntent.PURE_ATTACHMENT;
        }
        return kbSelected ? AttachmentIntent.ATTACHMENT_KB_JOINT : AttachmentIntent.PURE_ATTACHMENT;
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
