package com.wanji.know.exception;

/**
 * 通用智能体专用业务异常。
 *
 * <p>与平台通用 {@link com.wanji.common.exception.ServiceException} 区分：
 * 该异常由专用 Handler 映射为真实 HTTP 状态，满足 GENERAL 的 401/403/400 契约。</p>
 */
public class GeneralAgentException extends RuntimeException {

    private final int httpStatus;

    public GeneralAgentException(String message, int httpStatus) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
