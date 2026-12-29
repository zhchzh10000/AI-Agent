package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 重新生成回答接口请求体
 *
 * @author wanji
 */
@Data
@Schema(description = "重新生成回答请求参数")
public class RegenerateRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "会话ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long sessionId;

    @Schema(description = "是否启用联网检索，可选")
    private Boolean enableWebSearch;

    @Schema(description = "包装后的用户提问（如：请重新回答xxx，不要参考之前回答），优先使用，为空时用会话中上条用户消息")
    private String message;
}
