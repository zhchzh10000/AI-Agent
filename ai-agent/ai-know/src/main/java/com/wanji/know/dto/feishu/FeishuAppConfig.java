package com.wanji.know.dto.feishu;

import lombok.Data;

/**
 * 飞书渠道 config 字段 JSON 结构
 */
@Data
public class FeishuAppConfig {
    private String appId;
    private String appSecret;

    /**
     * 可选。群聊中用于判断 @ 是否指向本机器人；不填则启动后通过 bot/v3/info 自动拉取并缓存。
     */
    private String botOpenId;

    /**
     * 是否以飞书 post 富文本发送模型回复（默认真）。为 false 时仍使用 text，并走纯文本清洗。
     */
    private Boolean richTextEnabled;

    /**
     * 是否通过流式方式输出模型回复（默认 true）。为 false 时仍一次性回复（post/text）。
     */
    private Boolean streamReplyEnabled;

    /**
     * 流式实现方式（在 {@link #streamReplyEnabled} 为 true 时生效）：
     * <ul>
     *     <li>{@code cardkit}（默认）— CardKit 流式卡片：创建卡片实体 + 更新元素内容 + 结束流式，与飞书文档一致；</li>
     *     <li>{@code im_message} — 先发 text 再 PUT 编辑同一条 IM 消息，单条最多编辑约 20 次，需节流。</li>
     * </ul>
     */
    private String streamReplyMode;

    /**
     * 知识库文档在 Web 编辑器的地址前缀，用于飞书「参考来源」拼可点击链接，如 {@code http://106.120.201.126:14961/editor}（实际跳转 {@code ?id=文档id}）。
     */
    private String editorBaseUrl;
}
