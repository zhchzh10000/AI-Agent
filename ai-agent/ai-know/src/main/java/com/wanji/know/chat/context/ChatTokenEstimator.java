package com.wanji.know.chat.context;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.config.ChatTurnConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 轻量 token/字符估算：CJK 字符与拉丁/数字分别按系数折算，避免引入分词器依赖。
 *
 * <p>工具结果与工具调用参数并不是普通文本：{@link ToolResponseMessage#getText()} 为空，
 * 输出在 {@code responses[].responseData}；{@link AssistantMessage#getToolCalls()} 的参数单独存放。
 * 工作台工具循环必须把它们计入估算，否则工具输出再多也会被低估。</p>
 */
@Component
@RequiredArgsConstructor
public class ChatTokenEstimator {

    /** 每条消息固定开销（role/分隔符等）。 */
    private static final int MESSAGE_TOKEN_OVERHEAD = 4;

    /** 每个 tool call 固定开销（id/name/type 等）。 */
    private static final int TOOL_CALL_TOKEN_OVERHEAD = 8;

    private final ChatTurnConfig config;

    public int estimate(String text) {
        if (StrUtil.isBlank(text)) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isCjk(c)) {
                cjk++;
            } else if (!Character.isWhitespace(c)) {
                other++;
            }
        }
        double cjkPerToken = config.getCharsPerTokenCjk() > 0 ? config.getCharsPerTokenCjk() : 1.6;
        double latinPerToken = config.getCharsPerTokenLatin() > 0 ? config.getCharsPerTokenLatin() : 4.0;
        return (int) Math.ceil(cjk / cjkPerToken + other / latinPerToken);
    }

    /**
     * 估算消息列表的 token，包含普通文本、工具结果、工具调用参数和图片。
     */
    public int estimateMessages(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return 0;
        }
        int sum = 0;
        for (Message message : messages) {
            sum += estimateMessage(message);
        }
        return sum;
    }

    public int estimateMessage(Message message) {
        if (message == null) {
            return 0;
        }
        int tokens = MESSAGE_TOKEN_OVERHEAD;
        tokens += estimate(message.getText());

        if (message instanceof ToolResponseMessage toolResponse) {
            for (ToolResponseMessage.ToolResponse response : toolResponse.getResponses()) {
                if (response == null) {
                    continue;
                }
                tokens += estimate(response.name());
                tokens += estimate(response.responseData());
            }
        }

        if (message instanceof AssistantMessage assistant) {
            for (AssistantMessage.ToolCall toolCall : assistant.getToolCalls()) {
                if (toolCall == null) {
                    continue;
                }
                tokens += TOOL_CALL_TOKEN_OVERHEAD;
                tokens += estimate(toolCall.name());
                tokens += estimate(toolCall.arguments());
            }
            tokens += estimateMedia(assistant.getMedia());
        }

        if (message instanceof UserMessage user) {
            tokens += estimateMedia(user.getMedia());
        }
        return tokens;
    }

    /**
     * 估算消息列表的字符数，包含工具结果与工具调用参数。
     */
    public int estimateChars(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return 0;
        }
        int sum = 0;
        for (Message message : messages) {
            sum += estimateChars(message);
        }
        return sum;
    }

    public int estimateChars(Message message) {
        if (message == null) {
            return 0;
        }
        int chars = StrUtil.nullToEmpty(message.getText()).length();
        if (message instanceof ToolResponseMessage toolResponse) {
            for (ToolResponseMessage.ToolResponse response : toolResponse.getResponses()) {
                if (response == null) {
                    continue;
                }
                chars += StrUtil.nullToEmpty(response.name()).length();
                chars += StrUtil.nullToEmpty(response.responseData()).length();
            }
        }
        if (message instanceof AssistantMessage assistant) {
            for (AssistantMessage.ToolCall toolCall : assistant.getToolCalls()) {
                if (toolCall == null) {
                    continue;
                }
                chars += StrUtil.nullToEmpty(toolCall.name()).length();
                chars += StrUtil.nullToEmpty(toolCall.arguments()).length();
            }
        }
        return chars;
    }

    /**
     * 工具 Schema 统一估算入口。
     */
    public int estimateToolSchema(String schemaText) {
        return estimate(schemaText);
    }

    private int estimateMedia(List<Media> media) {
        if (media == null || media.isEmpty()) {
            return 0;
        }
        int perImage = config.getImageTokenEstimate() > 0
                ? config.getImageTokenEstimate() : 1024;
        return media.size() * perImage;
    }

    private boolean isCjk(char c) {
        return (c >= 0x4E00 && c <= 0x9FFF)
                || (c >= 0x3400 && c <= 0x4DBF)
                || (c >= 0x3000 && c <= 0x303F)
                || (c >= 0xFF00 && c <= 0xFFEF);
    }
}
