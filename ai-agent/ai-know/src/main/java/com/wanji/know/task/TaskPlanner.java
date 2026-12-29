package com.wanji.know.task;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.model.ModelManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 任务规划：把用户一句话拆成若干子步骤（结构化 JSON）。
 *
 * <p>规则护栏：仅允许 {@code retrieve_kb} / {@code web_search} 两种执行步骤，
 * 步骤数上限（默认 4，最大 5）；解析失败或无可执行步骤时退化为单步（等价普通问答）。
 * L0 不使用真实 function-calling 循环，改为「结构化计划 + 后端按步骤执行」，更稳、可预期。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TaskPlanner {

    private static final List<String> ALLOWED_TYPES = List.of("retrieve_kb", "web_search");

    private final ModelManager modelManager;

    /**
     * @param kbEnabled              是否允许使用知识库检索步骤（未选知识库/关闭检索时不允许 retrieve_kb）
     * @param hasDocumentAttachments 是否携带文档附件；携带时强制至少一个 retrieve_kb 步骤以读取附件正文
     * @param hasCurrentTurnImages   当前轮是否携带图片；图片随最终回答提供，不单独强制 retrieve_kb
     * @param webEnabled             联网检索是否可用（模型管理中无已开启的 web_search 模型时为 false）；
     *                               不可用时提示词禁止 web_search，并在解析后硬过滤，避免规划出必然空跑的步骤
     */
    public List<TaskStep> plan(String userMessage, Long aiModelId, int stepMax,
                               boolean kbEnabled, boolean hasDocumentAttachments,
                               boolean hasCurrentTurnImages, boolean webEnabled) {
        int cap = Math.min(Math.max(stepMax, 1), 5);
        List<TaskStep> steps = planLlm(userMessage, aiModelId, cap, kbEnabled,
                hasDocumentAttachments, hasCurrentTurnImages, webEnabled);
        if (!webEnabled && CollUtil.isNotEmpty(steps)) {
            // 硬护栏：提示词之外再过滤一次。模型偶尔仍会规划 web_search，而联网模型未开启时该步骤
            // 只会拿到空结果，空跑还会让汇总误以为「已做过联网检索」。
            int before = steps.size();
            steps = steps.stream()
                    .filter(s -> !"web_search".equals(s.getStepType()))
                    .toList();
            if (steps.size() != before) {
                log.info("[TaskPlanner] 联网检索不可用，已剔除 {} 个 web_search 步骤", before - steps.size());
            }
        }
        if (CollUtil.isEmpty(steps)) {
            return singleAnswer(userMessage);
        }
        return steps;
    }

    private List<TaskStep> planLlm(String userMessage, Long aiModelId, int cap,
                                   boolean kbEnabled, boolean hasDocumentAttachments,
                                   boolean hasCurrentTurnImages, boolean webEnabled) {
        try {
            ChatModel chatModel = asChatModel(aiModelId);
            String sys = buildSystemPrompt(cap, kbEnabled, hasDocumentAttachments,
                    hasCurrentTurnImages, webEnabled);
            ChatResponse resp = chatModel.call(new Prompt(List.of(
                    new SystemMessage(sys),
                    new UserMessage(userMessage))));
            String text = extractText(resp);
            if (StrUtil.isBlank(text)) {
                return List.of();
            }
            JSONArray arr = JSONUtil.parseArray(text);
            List<TaskStep> steps = new ArrayList<>();
            for (Object o : arr) {
                if (!(o instanceof JSONObject jo)) {
                    continue;
                }
                String stepType = normalizeType(jo.getStr("stepType"));
                String query = jo.getStr("query");
                if (!ALLOWED_TYPES.contains(stepType) || StrUtil.isBlank(query)) {
                    continue;
                }
                String label = StrUtil.blankToDefault(jo.getStr("label"), query);
                steps.add(new TaskStep(stepType, query.trim(), label.trim()));
                if (steps.size() >= cap) {
                    break;
                }
            }
            return steps;
        } catch (Exception e) {
            log.warn("[TaskPlanner] 计划生成失败，退化为单步: {}", e.getMessage());
            return List.of();
        }
    }

    private ChatModel asChatModel(Long aiModelId) {
        Object model = modelManager.getChatModel(aiModelId);
        if (!(model instanceof ChatModel chatModel)) {
            throw new IllegalStateException("当前模型不是 ChatModel 类型");
        }
        return chatModel;
    }

    private String extractText(ChatResponse resp) {
        if (resp == null || resp.getResult() == null || resp.getResult().getOutput() == null) {
            return null;
        }
        try {
            String t = resp.getResult().getOutput().getText();
            return StrUtil.trimToNull(t);
        } catch (Exception e) {
            return null;
        }
    }

    private String buildSystemPrompt(int cap, boolean kbEnabled, boolean hasDocumentAttachments,
                                     boolean hasCurrentTurnImages, boolean webEnabled) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是任务规划器。把用户的问题拆成 1~").append(cap)
                .append(" 个可独立执行的子步骤。只输出 JSON 数组，不要任何解释。\n");
        sb.append("每项格式：{\"stepType\":\"...\",\"query\":\"子任务内容\",\"label\":\"面向用户的中文步骤名\"}\n");
        sb.append("stepType 只能取：retrieve_kb（从知识库/附件检索该子问题）、web_search（联网检索该子问题）。\n");
        sb.append("规则：\n");
        sb.append("1. 能通过查资料得到的子问题优先拆解；需要多角度/多来源的调研应拆成多步。\n");
        sb.append("2. 不要拆出『检索步骤』之外的步骤（不要出现汇总/生成步骤，汇总由系统统一完成）。\n");
        sb.append("3. 问题本身很简单、无需多步时，拆成一步即可。\n");
        int ruleNo = 4;
        if (hasDocumentAttachments) {
            sb.append(ruleNo++).append(". 本次问题带有用户上传的文档附件，必须至少规划一个 retrieve_kb 步骤用于阅读理解附件内容"
                    + "（该步骤会同时读取附件与知识库），并把它排在前面；不要只做联网检索。\n");
        }
        if (hasCurrentTurnImages) {
            sb.append(ruleNo++).append(". 本次问题带有当前轮图片，图片会随最终回答一起提供；不要为图片单独规划 retrieve_kb 步骤"
                    + "（除非同时还有文档附件或知识库需要检索）。\n");
        }
        if (kbEnabled) {
            sb.append(ruleNo++).append(". 本次已启用知识库，必须至少规划一个 retrieve_kb 步骤。\n");
        }
        if (!webEnabled) {
            sb.append(ruleNo++).append(". 当前联网检索不可用，禁止使用 web_search。\n");
        }
        if (!kbEnabled && !hasDocumentAttachments && !hasCurrentTurnImages) {
            sb.append(ruleNo++).append(webEnabled
                    ? ". 当前未启用知识库也没有附件，禁止使用 retrieve_kb，仅可用 web_search。\n"
                    : ". 当前知识库与联网检索均不可用，不要规划任何检索步骤，只输出 JSON 数组 []。\n");
        }
        return sb.toString();
    }

    private String normalizeType(String raw) {
        if (StrUtil.isBlank(raw)) {
            return "";
        }
        String t = raw.trim().toLowerCase();
        if (t.contains("kb") || t.contains("knowledge") || t.contains("retrieve") || t.contains("检索")) {
            return "retrieve_kb";
        }
        if (t.contains("web") || t.contains("search") || t.contains("internet") || t.contains("联网") || t.contains("搜索")) {
            return "web_search";
        }
        return t;
    }

    private List<TaskStep> singleAnswer(String userMessage) {
        return List.of(new TaskStep("answer", userMessage, "回答"));
    }
}
