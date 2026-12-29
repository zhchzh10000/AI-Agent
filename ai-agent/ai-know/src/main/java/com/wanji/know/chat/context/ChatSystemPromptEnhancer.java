package com.wanji.know.chat.context;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.constant.AiChatMarkdownSystemAugment;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.integration.feishu.FeishuContentLimits;
import org.springframework.stereotype.Component;

/**
 * 系统提示词渠道增强（飞书约束 / Markdown 说明）。
 */
@Component
public class ChatSystemPromptEnhancer {

    private static final double FEISHU_CHINESE_UTF8_BYTES = 3.0;
    private static final double FEISHU_BODY_CHAR_BUDGET_FACTOR = 0.35;

    public String enhance(ChatRequest request, String systemPrompt) {
        String base = systemPrompt != null ? systemPrompt : "";
        // 通用智能体管理员追加提示词：追加在平台基础规则之后，平台引用/禁止编造规则不可被覆盖
        if (request != null && StrUtil.isNotBlank(request.getGeneralSystemPrompt())) {
            base = base + "\n\n【通用智能体补充规则】\n" + request.getGeneralSystemPrompt().trim();
        }
        if (request != null && StrUtil.isNotBlank(request.getExternalChannelType())
                && "feishu".equalsIgnoreCase(request.getExternalChannelType().trim())) {
            return base + feishuChannelSuffix() + feishuMaxReplyLengthHint();
        }
        return AiChatMarkdownSystemAugment.appendToAgentSystemPrompt(base);
    }

    private static int feishuBodyCharLimitByRenderBudget() {
        int bodyTargetBytes = FeishuContentLimits.cardMarkdownModelBodyTargetMaxUtf8Bytes();
        int cap = (int) Math.floor(bodyTargetBytes * FEISHU_BODY_CHAR_BUDGET_FACTOR / FEISHU_CHINESE_UTF8_BYTES);
        return Math.max(300, cap);
    }

    private static String feishuChannelSuffix() {
        return "\n\n【飞书渠道输出约束】当前对话通过飞书 IM/卡片推送，请严格遵守：\n"
                + "- 不要使用 Markdown 表格（不要用竖线 | 构成的表格）。\n"
                + "- 不要输出代码图：禁止用 Markdown 代码块（```...```）书写 Mermaid、PlantUML、Graphviz、流程图、思维导图等任何图表类语法；也不要用字符/符号拼 ASCII 示意图、框图、时序图、架构图。\n"
                + "- 不要输出图片、截图或图床链接；若需说明请用文字描述。\n"
                + "- 需要结构化信息时，用分段、短句、无序列表（• 或 -）即可。\n"
                + "- 正文长度上限：默认不超过 " + feishuBodyCharLimitByRenderBudget()
                + " 个中文字符（按飞书渲染预算动态计算）；先给 1 句结论 + 3~5 条要点，非用户明确要求时不要展开长篇背景、原理推导或大段示例。\n"
                + "- 为便于流式展示，正文优先纯文本与少量 **加粗**，少用复杂嵌套标题与代码块；除必要的一行命令/参数外不要用代码块承载「图解」类内容。\n";
    }

    private static String feishuMaxReplyLengthHint() {
        int cardMax = FeishuContentLimits.CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES;
        int reserved = FeishuContentLimits.CARD_MARKDOWN_RESERVED_FOR_REFERENCE_FOOTER_UTF8_BYTES;
        int bodyTarget = FeishuContentLimits.cardMarkdownModelBodyTargetMaxUtf8Bytes();
        int bodyChars = feishuBodyCharLimitByRenderBudget();
        return "- **飞书单卡 Markdown 总 UTF-8 约 " + cardMax
                + " 字节为硬上限（超出会截断）。系统会在你正文之后自动追加「参考文献」可点击链接（知识库/联网时可能较长），并非由你写出。**\n"
                + "- **请你输出的正文部分控制在约 " + bodyTarget + " UTF-8 字节以内，为上述参考文献预留约 " + reserved
                + " 字节；命中知识库或开启联网时尤需精炼：先结论与要点，再分条，避免冗长。**\n"
                + "- **正文字符数硬约束：默认上限 " + bodyChars
                + " 个中文字符（按可渲染字节预算换算）；超出时请自动压缩成“结论 + 3~5 条关键点”，并提示用户“回复继续查看详细版”。**\n";
    }
}
