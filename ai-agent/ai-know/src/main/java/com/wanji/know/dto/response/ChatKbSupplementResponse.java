package com.wanji.know.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
@Schema(description = "聊天问答知识库补充记录")
public class ChatKbSupplementResponse {

    private Long id;
    private Long sessionId;
    private Long messageId;
    private Integer versionOrder;
    private Long documentId;
    private Long knowledgeId;
    private String knowledgeName;
    private String parentKnowledgeName;
    private String title;
    private String questionText;
    private String documentStatus;
    private String documentStatusLabel;
    @Schema(description = "最近一次驳回原因（documentStatus=rejected 时）")
    private String rejectReason;
    private Boolean canWithdraw;
    /** 已驳回或已撤回时可修改内容重新提交 */
    private Boolean canResubmit;
    private Boolean submitted;
    private Date createTime;

    private String contentFormatted;
    private String contentPlain;
    private List<String> tags;
}
