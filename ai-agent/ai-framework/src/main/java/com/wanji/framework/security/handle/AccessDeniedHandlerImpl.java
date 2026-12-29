package com.wanji.framework.security.handle;

import java.io.IOException;
import java.io.Serializable;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import com.alibaba.fastjson2.JSON;
import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.utils.ServletUtils;
import com.wanji.common.utils.StringUtils;

/**
 * 授权失败处理类 返回 403
 *
 * @author wanji
 */
@Component
public class AccessDeniedHandlerImpl implements AccessDeniedHandler, Serializable {

    private static final long serialVersionUID = 1L;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        int code = HttpStatus.FORBIDDEN;
        String msg = StringUtils.format("请求访问：{}，授权失败，没有访问权限", request.getRequestURI());
        ServletUtils.renderString(response, JSON.toJSONString(AjaxResult.error(code, msg)));
    }
}
