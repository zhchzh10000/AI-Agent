package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "聊天问答补充录入知识库")
public class ChatKbSupplementSubmitRequest {

    @NotNull
    private Long agentId;

    @NotNull
    private Long sessionId;

    @NotNull
    private Long messageId;

    private Integer versionOrder;

    private String questionText;

    @NotNull
    private Long knowledgeId;

    @NotBlank
    private String title;

    @NotBlank
    private String docType;

    private String contentFormatted;

    private String contentPlain;

    private String attachments;

    private List<String> tags;
}
