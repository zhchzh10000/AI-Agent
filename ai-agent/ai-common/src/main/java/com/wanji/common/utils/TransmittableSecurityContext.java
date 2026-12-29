package com.wanji.common.utils;

import com.alibaba.ttl.TransmittableThreadLocal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 支持跨线程传递的 SecurityContext 工具
 */
public class TransmittableSecurityContext {

    private static final TransmittableThreadLocal<SecurityContext> CONTEXT_HOLDER =
            new TransmittableThreadLocal<>();

    /**
     * 从当前线程捕获 SecurityContext 并存入 TTL
     */
    public static void capture() {
        SecurityContext context = SecurityContextHolder.getContext();
        if (context.getAuthentication() != null) {
            CONTEXT_HOLDER.set(context);
        }
    }

    /**
     * 在子线程中恢复 SecurityContext
     */
    public static void restore() {
        SecurityContext context = CONTEXT_HOLDER.get();
        if (context != null) {
            SecurityContextHolder.setContext(context);
        }
    }

    /**
     * 清理当前线程的上下文（防止内存泄漏）
     */
    public static void clear() {
        CONTEXT_HOLDER.remove();
    }
}