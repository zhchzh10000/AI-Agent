package com.wanji.know.batchqa;

/**
 * 批量评测状态常量
 */
public final class BatchQaConstants {

    private BatchQaConstants() {
    }

    public static final String TASK_STATUS_READY = "ready";

    public static final String RUN_QUEUED = "queued";
    public static final String RUN_RUNNING = "running";
    public static final String RUN_SUCCEEDED = "succeeded";
    public static final String RUN_PARTIAL_FAILED = "partial_failed";
    public static final String RUN_TIMEOUT = "timeout";
    public static final String RUN_ABORTED = "aborted";

    public static final String ITEM_PENDING = "pending";
    public static final String ITEM_SUCCESS = "success";
    public static final String ITEM_FAILED = "failed";
    public static final String ITEM_SKIPPED = "skipped";
    public static final String ITEM_CANCELLED = "cancelled";
    public static final String ITEM_TIMEOUT = "timeout";
}
