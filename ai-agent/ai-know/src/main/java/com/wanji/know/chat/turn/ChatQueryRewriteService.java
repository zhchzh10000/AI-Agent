package com.wanji.know.chat.turn;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.model.ModelManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 用一次 LLM 调用同时完成：检索门控（要不要检索）+ 上下文查询改写（消解指代生成独立问题）+ 话题判定。
 * 取代原正则回合分类与历史拼接式 query 构造。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChatQueryRewriteService {

    private final ChatTurnConfig config;
    private final ModelManager modelManager;

    private static final String SYSTEM_PROMPT = """
            你是对话检索规划器。基于【历史对话】与【用户最新消息】，输出严格 JSON（不要任何解释、不要 markdown 代码块）：
            {
              "needRetrieval": true/false,
              "standaloneQuery": "改写后的独立问题",
              "isFollowUp": true/false,
              "topicShifted": true/false
            }
            规则：
            1. needRetrieval：用户在咨询知识/查资料/问业务事实时为 true；纯寒暄、闲聊、感谢、与对方确认、纯指令性操作（如「再写一个」「翻译上文」）等不需要查知识库时为 false。
            2. standaloneQuery：把【用户最新消息】改写成不依赖上下文也能独立检索的完整问题。必须消解「它/这个/那个/第N个/上面/这份」等指代为具体实体；保留型号、编号、专有名词、错误码、路径等原样；不要新增用户没有表达的限定词或假设；若最新消息本身已完整，原样返回。
            3. isFollowUp：最新消息是否是对上文的追问/延续。
            4. topicShifted：相比上一轮，主题是否明显切换到新事物。
            只输出 JSON。
            """;

    /**
     * 调用 LLM 规划本轮检索与改写。失败/超时时返回安全默认（需要检索、用原句、视为追问）。
     */
    public ChatQueryPlan plan(String currentMessage, List<AiChatMessage> historyChronological, Long aiModelId) {
        String message = StrUtil.trim(currentMessage);
        ChatQueryPlan safeDefault = ChatQueryPlan.builder()
                .needRetrieval(true)
                .standaloneQuery(message)
                .followUp(true)
                .topicShifted(false)
                .build();
        if (StrUtil.isBlank(message)) {
            return safeDefault;
        }
        try {
            Object model = modelManager.getChatModel(aiModelId);
            if (!(model instanceof ChatModel chatModel)) {
                log.warn("[QueryRewrite] 未取得 ChatModel，使用原句");
                return safeDefault;
            }
            List<Message> messages = buildMessages(message, historyChronological);
            String raw = callWithTimeout(chatModel, messages);
            if (StrUtil.isBlank(raw)) {
                return safeDefault;
            }
            ChatQueryPlan parsed = parse(raw, message);
            log.info("[QueryRewrite] needRetrieval={} followUp={} topicShifted={} query={}",
                    parsed.isNeedRetrieval(), parsed.isFollowUp(), parsed.isTopicShifted(),
                    StrUtil.brief(parsed.getStandaloneQuery(), 80));
            return parsed;
        } catch (Exception e) {
            log.warn("[QueryRewrite] 规划失败，使用原句: {}", e.getMessage());
            return safeDefault;
        }
    }

    private List<Message> buildMessages(String currentMessage, List<AiChatMessage> historyChronological) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(SYSTEM_PROMPT));

        StringBuilder user = new StringBuilder();
        String historyText = buildHistoryText(historyChronological);
        if (StrUtil.isNotBlank(historyText)) {
            user.append("【历史对话】\n").append(historyText).append("\n\n");
        }
        user.append("【用户最新消息】\n").append(currentMessage);
        messages.add(new UserMessage(user.toString()));
        return messages;
    }

    private String buildHistoryText(List<AiChatMessage> historyChronological) {
        if (historyChronological == null || historyChronological.isEmpty()) {
            return "";
        }
        int maxTurns = Math.max(1, config.getQueryRewrite().getHistoryTurns());
        int maxMessages = maxTurns * 2;
        int perMsgMax = config.getQueryRewrite().getPerMessageMaxChars();

        List<AiChatMessage> tail = historyChronological.size() > maxMessages
                ? historyChronological.subList(historyChronological.size() - maxMessages, historyChronological.size())
                : historyChronological;

        StringBuilder sb = new StringBuilder();
        for (AiChatMessage m : tail) {
            if (m == null || StrUtil.isBlank(m.getContent())) {
                continue;
            }
            String role = "user".equals(m.getRole()) ? "用户" : ("assistant".equals(m.getRole()) ? "助手" : m.getRole());
            String content = m.getContent().trim();
            if (perMsgMax > 0 && content.length() > perMsgMax) {
                content = content.substring(0, perMsgMax) + "…";
            }
            sb.append(role).append("：").append(content).append("\n");
        }
        return sb.toString();
    }

    private String callWithTimeout(ChatModel chatModel, List<Message> messages) throws Exception {
        long timeout = config.getQueryRewrite().getTimeoutMs();
        CompletableFuture<String> future = CompletableFuture.supplyAsync(() -> {
            var resp = chatModel.call(new Prompt(messages));
            if (resp != null && resp.getResult() != null && resp.getResult().getOutput() != null) {
                return resp.getResult().getOutput().getText();
            }
            return null;
        });
        if (timeout > 0) {
            return future.get(timeout, TimeUnit.MILLISECONDS);
        }
        return future.get();
    }

    private ChatQueryPlan parse(String raw, String fallbackQuery) {
        String json = extractJson(raw);
        if (StrUtil.isBlank(json)) {
            return ChatQueryPlan.builder()
                    .needRetrieval(true).standaloneQuery(fallbackQuery).followUp(true).topicShifted(false).build();
        }
        JSONObject obj = JSONUtil.parseObj(json);
        String query = obj.getStr("standaloneQuery");
        if (StrUtil.isBlank(query)) {
            query = fallbackQuery;
        }
        return ChatQueryPlan.builder()
                .needRetrieval(obj.getBool("needRetrieval", true))
                .standaloneQuery(query.trim())
                .followUp(obj.getBool("isFollowUp", true))
                .topicShifted(obj.getBool("topicShifted", false))
                .build();
    }

    /** 从模型输出中提取首个 JSON 对象（容忍代码块包裹与前后说明文字）。 */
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
