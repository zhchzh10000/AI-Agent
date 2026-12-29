package com.wanji.framework.web.exception;

import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.text.Convert;
import com.wanji.common.exception.DemoModeException;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.StringUtils;
import com.wanji.common.utils.html.EscapeUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotWritableException;

/**
 * 全局异常处理器
 * 
 * @author wanji
 */
@RestControllerAdvice
public class GlobalExceptionHandler
{
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 权限校验异常
     */
    @ExceptionHandler(AccessDeniedException.class)
    public Object handleAccessDeniedException(AccessDeniedException e, HttpServletRequest request,
            HttpServletResponse response)
    {
        String requestURI = request.getRequestURI();
        if (isSseStreamContext(request, response))
        {
            log.debug("SSE/流式响应已提交，忽略权限异常，请求地址'{}'", requestURI);
            return null;
        }
        log.error("请求地址'{}',权限校验失败'{}'", requestURI, e.getMessage());
        return AjaxResult.error(HttpStatus.FORBIDDEN, "没有权限，请联系管理员授权");
    }

    /**
     * Spring Security 6 异步分发（SSE 超时/结束）时可能抛出；响应已提交则无法再写 JSON
     */
    @ExceptionHandler(AuthorizationDeniedException.class)
    public Object handleAuthorizationDeniedException(AuthorizationDeniedException e, HttpServletRequest request,
            HttpServletResponse response)
    {
        String requestURI = request.getRequestURI();
        if (isSseStreamContext(request, response))
        {
            log.debug("SSE/异步分发权限异常（已忽略），请求地址'{}'", requestURI);
            return null;
        }
        log.error("请求地址'{}',权限校验失败'{}'", requestURI, e.getMessage());
        return AjaxResult.error(HttpStatus.FORBIDDEN, "没有权限，请联系管理员授权");
    }

    /**
     * 请求方式不支持
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public AjaxResult handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException e,
            HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',不支持'{}'请求", requestURI, e.getMethod());
        return AjaxResult.error(e.getMessage());
    }

    /**
     * 业务异常
     */
    @ExceptionHandler(ServiceException.class)
    public AjaxResult handleServiceException(ServiceException e, HttpServletRequest request)
    {
        log.error(e.getMessage(), e);
        Integer code = e.getCode();
        return StringUtils.isNotNull(code) ? AjaxResult.error(code, e.getMessage()) : AjaxResult.error(e.getMessage());
    }

    /**
     * 请求路径中缺少必需的路径变量
     */
    @ExceptionHandler(MissingPathVariableException.class)
    public AjaxResult handleMissingPathVariableException(MissingPathVariableException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求路径中缺少必需的路径变量'{}',发生系统异常.", requestURI, e);
        return AjaxResult.error(String.format("请求路径中缺少必需的路径变量[%s]", e.getVariableName()));
    }

    /**
     * 请求参数类型不匹配
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public AjaxResult handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        String value = Convert.toStr(e.getValue());
        if (StringUtils.isNotEmpty(value))
        {
            value = EscapeUtil.clean(value);
        }
        log.error("请求参数类型不匹配'{}',发生系统异常.", requestURI, e);
        return AjaxResult.error(String.format("请求参数类型不匹配，参数[%s]要求类型为：'%s'，但输入值为：'%s'", e.getName(), e.getRequiredType().getName(), value));
    }

    /**
     * SSE 流式请求超时（如 /know/chat/stream），响应已按 text/event-stream 提交，不能再返回 JSON
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public Object handleAsyncRequestTimeout(AsyncRequestTimeoutException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.warn("SSE/异步请求超时，请求地址'{}'，响应可能已提交，忽略异常返回", requestURI);
        return null; // 响应已提交或为 SSE，不尝试写入 JSON
    }

    /**
     * 流式/SSE 场景下客户端已断开（关页、切网、超时关连接），服务端再写会触发 Broken pipe，属正常情况，勿记 ERROR
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public Object handleAsyncRequestNotUsable(AsyncRequestNotUsableException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.debug("SSE/异步流客户端已断开，请求地址'{}': {}", requestURI, e.getMessage());
        return null;
    }

    /**
     * 全局异常处理尝试写 AjaxResult 时，若响应已是 text/event-stream，会再次失败；直接吞掉并返回 null
     */
    @ExceptionHandler(HttpMessageNotWritableException.class)
    public Object handleHttpMessageNotWritable(HttpMessageNotWritableException e, HttpServletRequest request)
    {
        String msg = e.getMessage();
        if (msg != null && (msg.contains("text/event-stream") || msg.contains("event-stream")))
        {
            log.debug("SSE/流式响应已建立，无法写入 AjaxResult，请求地址'{}'", request.getRequestURI());
            return null;
        }
        log.error("请求地址'{}', HttpMessageNotWritableException", request.getRequestURI(), e);
        return null;
    }

    /**
     * 拦截未知的运行时异常
     */
    @ExceptionHandler(RuntimeException.class)
    public Object handleRuntimeException(RuntimeException e, HttpServletRequest request, HttpServletResponse response)
    {
        String requestURI = request.getRequestURI();
        if (isClientDisconnected(e))
        {
            log.debug("客户端已断开连接，请求地址'{}'", requestURI);
            return null;
        }
        if (isSseStreamContext(request, response))
        {
            log.error("流式请求发生异常，无法返回 JSON，请求地址'{}'", requestURI, e);
            return null;
        }
        log.error("请求地址'{}',发生未知异常.", requestURI, e);
        return AjaxResult.error(e.getMessage());
    }

    /**
     * 系统异常
     */
    @ExceptionHandler(Exception.class)
    public Object handleException(Exception e, HttpServletRequest request, HttpServletResponse response)
    {
        String requestURI = request.getRequestURI();
        if (isClientDisconnected(e))
        {
            log.debug("客户端已断开连接，请求地址'{}'", requestURI);
            return null;
        }
        if (isSseStreamContext(request, response))
        {
            log.error("流式请求发生系统异常，无法返回 JSON，请求地址'{}'", requestURI, e);
            return null;
        }
        log.error("请求地址'{}',发生系统异常.", requestURI, e);
        return AjaxResult.error(e.getMessage());
    }

    /**
     * 流式接口已开始输出 SSE，或响应头已为 text/event-stream，不能再按 application/json 写 AjaxResult
     */
    private static boolean isSseStreamContext(HttpServletRequest request, HttpServletResponse response)
    {
        if (response != null)
        {
            String ct = response.getContentType();
            if (ct != null && ct.contains("text/event-stream"))
            {
                return true;
            }
        }
        String uri = request.getRequestURI();
        return uri != null && (uri.contains("/stream") || uri.contains("/sse"));
    }

    /**
     * Broken pipe / Connection reset / Tomcat ClientAbortException 等：连接已死，无需再返回 JSON
     */
    private static boolean isClientDisconnected(Throwable e)
    {
        Throwable t = e;
        while (t != null)
        {
            if (t instanceof java.io.IOException)
            {
                String msg = t.getMessage();
                if (msg != null && (msg.contains("Broken pipe") || msg.contains("Connection reset")))
                {
                    return true;
                }
            }
            String cn = t.getClass().getName();
            if (cn.endsWith("ClientAbortException"))
            {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public AjaxResult handleDuplicateEntry(DataIntegrityViolationException e, HttpServletRequest request) {
        log.warn("数据库错误: {}", request.getRequestURI(), e);

        String msg = e.getMessage();
        if (msg != null && msg.contains("uk_index_type_word")) {
            return AjaxResult.error("该词条在当前索引和类型下已存在，请勿重复添加。");
        }
        return AjaxResult.error("保存失败：数据已存在。");
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(BindException.class)
    public AjaxResult handleBindException(BindException e)
    {
        log.error(e.getMessage(), e);
        String message = e.getAllErrors().get(0).getDefaultMessage();
        return AjaxResult.error(message);
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Object handleMethodArgumentNotValidException(MethodArgumentNotValidException e)
    {
        log.error(e.getMessage(), e);
        String message = e.getBindingResult().getFieldError().getDefaultMessage();
        return AjaxResult.error(message);
    }

    /**
     * 演示模式异常
     */
    @ExceptionHandler(DemoModeException.class)
    public AjaxResult handleDemoModeException(DemoModeException e)
    {
        return AjaxResult.error("演示模式，不允许操作");
    }
}
