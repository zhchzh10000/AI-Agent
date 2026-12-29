package com.wanji.know.constant;

/**
 * 智能体 / 技能对话：服务端统一的 Markdown 输出格式约束（唯一入口，勿在其它处重复拼接）。
 *
 * <p>在编排层组装 system prompt 后调用 {@link #appendToAgentSystemPrompt(String)}；
 * 飞书等外部渠道若禁止表格，应跳过本追加（见 {@code AiChatServiceImpl#finalizeAgentSystemPrompt}）。</p>
 */
public final class AiChatMarkdownSystemAugment {

    /**
     * 输出格式（GFM 表格、图表、路径/代码块）——全项目仅此一处维护。
     */
    private static final String MARKDOWN_OUTPUT_FORMAT_HINT =
            "【输出格式要求】请使用正确的 GitHub Flavored Markdown（GFM）：\n"
                    + "1) 表格：须为管道表，表头行、分隔行、每条数据各占一行；禁止多行粘在同一行。"
                    + "分隔行列数必须与表头一致（禁止多列表头只写 |---------| 单列分隔）。示例：\n"
                    + "| 列A | 列B | 列C |\n"
                    + "| --- | --- | --- |\n"
                    + "| 值1 | 值2 | 值3 |\n"
                    + "每行以 | 开头并以 | 结尾；表头不得拆成多行；表格前后各空一行。\n"
                    + "2) 图表：流程图、时序图、甘特图、状态图等须用 Mermaid，放在 ```mermaid 代码块中；"
                    + "禁止纯文本、ASCII 或竖线横线拼伪流程图。\n"
                    + "3) 路径与目录树：展示 references/scripts/assets 或缓存路径时，禁止用 ```references/… 当围栏语言；"
                    + "请用列表、缩进纯文本或行内 `路径`。\n"
                    + "4) 代码块：须写明语言（如 ```json、```bash）；语言名后换行再写命令；"
                    + "引用块（>）与表格/代码块之间须空一行。\n"
                    + "5) 标题层级与编号（重点）：\n"
                    + "  - 用 # / ## / ### 表示一/二/三级标题，从 # 开始逐级递进，禁止跳级（如 # 后直接 ###）；"
                    + "同一级标题前须保持相同的 # 数量，标题文字与 # 之间留一个空格，如 `## 二级标题`。\n"
                    + "  - 正文中的章节若需编号，统一使用阿拉伯数字多级编号：一级用 `1.` `2.` `3.`，"
                    + "二级用 `1.1` `1.2`，三级用 `1.1.1`；编号必须按出现顺序连续递增，"
                    + "不得出现 `1. → 1. → 3.`、`1.1` 后接 `2.` 等跳号/重号；同级编号用完再回到上级。\n"
                    + "  - 禁止混用多种编号体系：不要把 `一、` `（一）` `1.` `①` 等混排在同一文档中；"
                    + "如无明确层级需求，章节标题用纯 `## 标题`（不带编号）即可。\n"
                    + "  - 区分「有序标题」与「有序列表」：步骤型短列表用 `1. ` `2. ` 列表语法（每项一行，不嵌套标题）；"
                    + "带子内容的章节用 `## 1. 章节名` 形式，章节名后换行再写正文。\n"
                    + "  - 标题行前后各空一行，标题内不要塞整段正文；不要把正文句子写成伪标题（如把普通陈述句加 `##`）。\n"
                    + "6) 视频与网页内嵌（仅在需要直接展示时使用）：视频用 ```video 代码块，首行写 mp4/webm/ogg 直链；"
                    + "网页用 ```webpage 代码块，首行写网页 URL。只能使用用户提供或工具返回的真实地址，禁止编造。";

    private AiChatMarkdownSystemAugment() {
    }

    /**
     * @param configuredSystemPrompt 智能体/技能配置的 system 文案（可为 null 或空）
     */
    public static String appendToAgentSystemPrompt(String configuredSystemPrompt) {
        if (configuredSystemPrompt == null) {
            return MARKDOWN_OUTPUT_FORMAT_HINT;
        }
        String trimmed = configuredSystemPrompt.trim();
        if (trimmed.isEmpty()) {
            return MARKDOWN_OUTPUT_FORMAT_HINT;
        }
        return trimmed + "\n\n" + MARKDOWN_OUTPUT_FORMAT_HINT;
    }

    /** @deprecated 请使用 {@link #appendToAgentSystemPrompt(String)}，语义相同 */
    public static String appendToSkillSystemPrompt(String configuredSystemPrompt) {
        return appendToAgentSystemPrompt(configuredSystemPrompt);
    }

    /** 完整输出格式约束文案（供测试或自定义拼接） */
    public static String markdownOutputFormatHint() {
        return MARKDOWN_OUTPUT_FORMAT_HINT;
    }

    /** @deprecated 请使用 {@link #markdownOutputFormatHint()} */
    public static String markdownTableHintSentence() {
        return MARKDOWN_OUTPUT_FORMAT_HINT;
    }
}
