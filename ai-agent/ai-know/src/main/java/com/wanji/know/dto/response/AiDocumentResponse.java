package com.wanji.know.dto.response;

import com.baomidou.mybatisplus.annotation.Version;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Schema(description = "AI 文档")
@AllArgsConstructor
@NoArgsConstructor
@Data
public class AiDocumentResponse implements Serializable {


    @Serial
    private static final long serialVersionUID = 1L;


    public AiDocumentResponse(AiDocuments documents) {
        this.id = documents.getId();
        this.knowledgeId = documents.getKnowledgeId();
        this.title = documents.getTitle();
        this.docType = documents.getDocType();
        this.filePath = documents.getFilePath();
        this.totalPages = documents.getTotalPages();
        this.fileSize = documents.getFileSize();
        this.attachments = documents.getAttachments();
        this.status = documents.getStatus();
        this.tags = documents.getTags();
        this.htmlPath = documents.getHtmlPath();
        this.previewStatus = documents.getPreviewStatus();
        this.previewError = documents.getPreviewError();
        this.processError = documents.getProcessError();
        this.version = documents.getVersion();
    }

    /**
     * 文档 ID
     */
    @Schema(description = "文档 ID")
    private Long id;

    /**
     * 所属知识库ID（必须为 level=2）
     */
    @Schema(description = "所属知识库ID（必须为 level=2）")
    private Long knowledgeId;

    /**
     * 文档标题
     */
    @Schema(description = "文档标题")
    private String title;

    /**
     * 文档类型：text=纯文本，pdf=PDF文件
     */
    @Schema(description = "文档类型：text=纯文本，pdf=PDF文件")
    private String docType;

    /**
     * 原始文件存储路径（如 OSS/S3）
     */
    @Schema(description = "原始文件存储路径（如 OSS/S3）")
    private String filePath;


    /**
     * pdf 转 html后的路径
     */
    @Schema(description = "pdf 转 html后的路径")
    private String htmlPath;

    @Schema(description = "预览子流程状态：none/pending/success/failed")
    private String previewStatus;

    @Schema(description = "预览失败原因摘要")
    private String previewError;

    /**
     * PDF总页数；text 类型可为1或NULL
     */
    @Schema(description = "PDF总页数；text 类型可为1或NULL")
    private Integer totalPages;

    /**
     * 主文件大小（单位：字节），用于统计与限流
     */
    @Schema(description = "主文件大小（单位：字节），用于统计与限流")
    private Long fileSize;

    /**
     * 附件列表
     */
    @Schema(description = "附件列表")
    private String attachments;


    /**
     * 文档标签列表
     */
    @Schema(description = "文档标签列表")
    private List<String> tags;

    /**
     * 文档状态：见
     * {@link DocumentStatus}
     */
    @Schema(description = "文档状态: 见DocumentStatus枚举")
    private String status;


    /**
     * 文档处理错误信息
     */
    @Schema(description = "文档处理错误信息")
    private String processError;


    /**
     * 文档分块
     */
    @Schema(description = "文档分块")
    private List<AiChunks> chunks;


    @Version
    @Schema(description = "版本号")
    private Integer version;
}
