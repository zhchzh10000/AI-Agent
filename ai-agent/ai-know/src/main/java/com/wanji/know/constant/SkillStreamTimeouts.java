package com.wanji.know.constant;

import java.time.Duration;

/**
 * 技能「立即使用」mock-stream SSE 与上游模型 HTTP 超时（须一致，避免 emitter 未断而上游先断）。
 */
public final class SkillStreamTimeouts {

    /** 30 分钟 */
    public static final long SSE_EMITTER_MS = 30L * 60 * 1000;

    public static final Duration UPSTREAM_HTTP_TIMEOUT = Duration.ofMinutes(30);

    private SkillStreamTimeouts() {
    }
}
