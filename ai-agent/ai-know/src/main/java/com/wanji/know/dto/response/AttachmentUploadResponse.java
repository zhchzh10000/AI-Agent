package com.wanji.know.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 附件上传响应
 *
 * @author wanji
 * @date 2026-02-03
 */
@Data
@Schema(description = "附件上传响应")
public class AttachmentUploadResponse implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "附件ID")
    private Long attachmentId;

    @Schema(description = "文件名")
    private String fileName;

    @Schema(description = "文件类型")
    private String fileType;

    @Schema(description = "文件大小")
    private Long fileSize;

    @Schema(description = "解析状态：pending, processing, success, failed, skipped（工作模式图片主动跳过 OCR）")
    private String parseStatus;

    @Schema(description = "解析进度 0-100，与上传进度展示一致")
    private Integer parseProgress;

    @Schema(description = "解析后的文本内容（图片 OCR 等）")
    private String contentText;

    @Schema(description = "解析失败时的错误信息")
    private String parseError;
}
