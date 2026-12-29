package com.wanji.know.constant;


import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 状态流转（文档审核流程）：
 * 任意 → PROCESSING	❌	只有新建文档才能设为 PROCESSING
 * PROCESSING → PENDING	✅	解析完成，进入待审核
 * PROCESSING → FAILED	✅	处理失败
 * PENDING → ENABLED	✅	审核通过
 * PENDING → REJECTED	✅	审核驳回
 * REJECTED → PENDING	✅	重新提交审核
 * WITHDRAWN → PENDING	✅	重新提交审核（撤回后可重新提交）
 * ENABLED → DISABLED	✅	用户手动禁用
 * DISABLED → ENABLED	✅	用户重新启用
 * FAILED → PROCESSING	✅	重新处理（重试）
 * ENABLED → PROCESSING	✅	重新处理（可用文档重跑解析）
 * DISABLED → PROCESSING	✅	重新处理（禁用文档重跑解析）
 * 其他	❌	非法转换
 */
@Getter
@AllArgsConstructor
public enum DocumentStatus {

    /**
     * 正在处理
     */
    PROCESSING("processing"),

    /**
     * 待审核
     */
    PENDING("pending"),

    /**
     * 已驳回
     */
    REJECTED("rejected"),

    /**
     * 启用
     */
    ENABLED("enabled"),

    /**
     * 禁用
     */
    DISABLED("disabled"),

    /**
     * 处理失败
     */
    FAILED("failed"),

    /**
     * 已撤回
     */
    WITHDRAWN("withdrawn"),

    ;


    private final String status;

    public static DocumentStatus fromStatus(String status) {
        for (DocumentStatus value : values()) {
            if (value.status.equals(status)) {
                return value;
            }
        }
        throw new IllegalArgumentException("无效的文档状态：" + status);
    }
}
