package com.wanji.know.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 联网检索额度响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WebSearchQuotaResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 部门是否启用联网检索 */
    private Boolean enabled;
    /** 当前是否可使用（已启用且未超限） */
    private Boolean canUse;
    /** 本月已使用次数 */
    private Integer used;
    /** 每人每月额度，0 表示不限制 */
    private Integer quota;
    /** 剩余次数，quota=0 时返回 -1 表示不限制 */
    private Integer remaining;
    /** 不可用时的提示文案 */
    private String message;
}
