package com.wanji.know.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 聊天响应DTO
 *
 * @author wanji
 * @date 2026-02-03
 */
@Data
@Schema(description = "聊天响应")
public class ChatResponseRsult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "会话ID")
    private Long sessionId;

    @Schema(description = "会话标题")
    private String title;

    @Schema(description = "AI回复内容")
    private String reply;

    @Schema(description = "本次 AI 助手消息 ID（用于反馈）")
    private Long messageId;

    @Schema(description = "本次用户提问消息 ID")
    private Long userMessageId;

    @Schema(description = "关联的文档列表")
    private List<DocumentReference> documents;

    /**
     * 文档引用
     */
    @Data
    @Schema(description = "文档引用")
    public static class DocumentReference implements Serializable {

        private static final long serialVersionUID = 1L;

        @Schema(description = "文档ID")
        private Long documentId;

        @Schema(description = "文档标题")
        private String title;

        @Schema(description = "文档内容片段")
        private String content;
    }
}
