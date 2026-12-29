package com.wanji.know.constant;


import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 异步任务状态：RUNNING, SUCCESS, FAILED
 *
 */

@Getter
@AllArgsConstructor
public enum AsyncTaskStatus {

    /**
     * 运行中
     */
    RUNNING("RUNNING"),

    /**
     * 成功
     */
    SUCCESS("SUCCESS"),

    /**
     * 失败
     */
    FAILED("FAILED"),

    ;

    private final String status;

    public static AsyncTaskStatus fromStatus(String status) {
        for (AsyncTaskStatus value : values()) {
            if (value.status.equals(status)) {
                return value;
            }
        }
        throw new IllegalArgumentException("无效的异步任务状态：" + status);
    }

}
