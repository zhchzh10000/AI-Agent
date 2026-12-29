package com.wanji.web.controller.know;

import com.wanji.common.core.domain.AjaxResult;
import com.wanji.know.exception.GeneralAgentException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 通用智能体异常映射：把业务异常转换为真实 HTTP 状态 + 数字 body.code。
 *
 * <p>普通智能体继续走平台原有全局异常处理，不受影响。</p>
 */
@RestControllerAdvice
public class GeneralAgentExceptionHandler {

    @ExceptionHandler(GeneralAgentException.class)
    public ResponseEntity<AjaxResult> handleGeneralAgentException(GeneralAgentException e) {
        int status = e.getHttpStatus() > 0 ? e.getHttpStatus() : 500;
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(AjaxResult.error(status, e.getMessage()));
    }
}
