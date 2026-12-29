package com.wanji.know.dto.response;

import cn.hutool.core.util.HexUtil;
import com.wanji.know.domain.KbDocument;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@EqualsAndHashCode(callSuper = true)
@Data
@NoArgsConstructor
@Schema(description = "知识库文档响应")
public class KbDocumentResponse extends KbDocument {

    public KbDocumentResponse(KbDocument kbDocument) {
        if (kbDocument == null) {
            return;
        }
        this.setId(kbDocument.getId());
        this.setContent(kbDocument.getContent());
        this.setPageNumber(kbDocument.getPageNumber());
        if (kbDocument.getPageNumber() != null) {
            this.setHexPageNumber(HexUtil.toHex(kbDocument.getPageNumber()));
        }
        this.setStatus(kbDocument.getStatus());
        this.setEmbedding(kbDocument.getEmbedding());
    }

    @Schema(description = "文档标题")
    private String title;


    @Schema(description = "文档id")
    private Long documentId;


    @Schema(description = "16进制页码")
    private String hexPageNumber;

}
