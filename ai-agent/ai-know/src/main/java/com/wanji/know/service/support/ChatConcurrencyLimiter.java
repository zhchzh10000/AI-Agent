package com.wanji.know.service.support;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单用户会话并发限制器。
 *
 * <p>同一个用户最多同时发起 {@code ai.chat.max-concurrent-per-user}（默认 2）个会话请求，
 * 超出后直接返回 {@code CHAT_BUSY} 错误事件，避免单个用户占满大模型与检索资源。
 *
 * <p>计数保存在当前 JVM 内，多副本部署时每个副本独立计数，限制粒度为「每副本每用户」。
 *
 * @author wanji
 * @date 2026-10-30
 */
@Slf4j
@Component
public class ChatConcurrencyLimiter {

    /** 默认单用户最大并发会话数 */
    private static final int DEFAULT_MAX_PER_USER = 2;

    /** userKey -> 当前进行中的会话数 */
    private final ConcurrentHashMap<String, AtomicInteger> activeCounts = new ConcurrentHashMap<>();

    /** 单用户最大并发会话数，可通过 ai.chat.max-concurrent-per-user 配置 */
    @Value("${ai.chat.max-concurrent-per-user:2}")
    private int maxPerUser = DEFAULT_MAX_PER_USER;

    public int getMaxPerUser() {
        return maxPerUser;
    }

    /**
     * 尝试占用一个并发名额。
     *
     * @param userKey 用户标识（登录用户名 / 外部渠道用户 / 游客 IP）
     * @return true=占用成功；false=已达并发上限
     */
    public boolean tryAcquire(String userKey) {
        String key = normalize(userKey);
        boolean[] acquired = {false};
        activeCounts.compute(key, (k, counter) -> {
            int current = counter == null ? 0 : counter.get();
            if (current >= maxPerUser) {
                return counter;
            }
            acquired[0] = true;
            return new AtomicInteger(current + 1);
        });
        if (!acquired[0]) {
            log.warn("用户并发会话已达上限，拒绝新请求 userKey={} max={}", key, maxPerUser);
        }
        return acquired[0];
    }

    /**
     * 释放一个并发名额。与 {@link #tryAcquire(String)} 成对调用，不可重复释放。
     */
    public void release(String userKey) {
        String key = normalize(userKey);
        activeCounts.computeIfPresent(key, (k, counter) ->
                counter.get() <= 1 ? null : new AtomicInteger(counter.get() - 1));
    }

    /**
     * 查询用户当前进行中的会话数（监控 / 单元测试用）。
     */
    public int currentCount(String userKey) {
        AtomicInteger counter = activeCounts.get(normalize(userKey));
        return counter == null ? 0 : counter.get();
    }

    /**
     * 为流式会话加并发限制：未超限时才订阅上游 Flux，并在流正常结束、异常或客户端断开（取消）时自动释放名额。
     *
     * <p>超限时返回一条 {@code error} 事件（code=CHAT_BUSY），由 SSE 端点原样推送并结束。
     *
     * @param userKey 用户标识
     * @param source  上游事件流
     * @return 受限后的事件流
     */
    public Flux<Map<String, String>> limit(String userKey, Flux<Map<String, String>> source) {
        String key = normalize(userKey);
        return Flux.defer(() -> {
            if (!tryAcquire(key)) {
                return Flux.just(busyEvent());
            }
            return source.doFinally(signal -> release(key));
        });
    }

    /**
     * 超限提示文案。
     */
    public String busyMessage() {
        return "当前有多个会话正在处理中，请等待回答完成后重试（单个用户最多同时发起 " + maxPerUser + " 个会话请求）";
    }

    /**
     * 构造超限错误事件，事件格式与现有流式端点保持一致。
     */
    public Map<String, String> busyEvent() {
        String data = String.format("{\"code\":\"CHAT_BUSY\",\"message\":\"%s\"}", busyMessage());
        return Map.of("eventType", "error", "data", data);
    }

    private static String normalize(String userKey) {
        return userKey == null || userKey.isBlank() ? "anonymous" : userKey.trim();
    }
}
