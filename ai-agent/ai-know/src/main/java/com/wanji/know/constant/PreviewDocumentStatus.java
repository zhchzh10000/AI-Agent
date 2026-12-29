package com.wanji.know.constant;

/**
 * 文件类文档「预览子流程」状态（PDF/HTML 等），与 {@link DocumentStatus} 主状态独立。
 */
public final class PreviewDocumentStatus {

    private PreviewDocumentStatus() {
    }

    /** 未走预览或历史数据无该字段 */
    public static final String NONE = "none";

    /** 预览任务已排队或进行中 */
    public static final String PENDING = "pending";

    public static final String SUCCESS = "success";

    public static final String FAILED = "failed";
}
