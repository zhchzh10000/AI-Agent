package com.wanji.know.dto.response;

import com.wanji.know.domain.AiChatAttachment;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 附件详情响应
 *
 * @author wanji
 * @date 2026-02-03
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "附件详情响应")
public class AttachmentDetailResponse extends AiChatAttachment {
    @Serial
    private static final long serialVersionUID = 1L;
}
