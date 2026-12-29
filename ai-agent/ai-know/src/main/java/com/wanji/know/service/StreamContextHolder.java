package com.wanji.know.service;

import reactor.core.Disposable;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 流式会话上下文持有者，供 /know/chat 与 /public/chat 共用，用于显式中断时 dispose 并保存。
 */
public class StreamContextHolder {

    public static final ConcurrentHashMap<Long, StreamContext> CONTEXTS = new ConcurrentHashMap<>();

    public static class StreamContext {
        public final AtomicReference<Disposable> subscriptionRef = new AtomicReference<>();
        public final AtomicReference<Long> messageIdRef = new AtomicReference<>();
        public final StringBuilder contentAccum = new StringBuilder();
    }
}
