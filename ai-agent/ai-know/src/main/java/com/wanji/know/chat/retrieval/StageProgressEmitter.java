package com.wanji.know.chat.retrieval;

import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Sinks;

import java.util.function.Consumer;

/**
 * 检索进度 {@link Sinks.Many} 的安全 emit：处理并发 tryEmitNext 的 FAIL_NON_SERIALIZED，
 * 避免 kb/web 并行检索时丢事件或攒到 complete 后一次性 replay。
 */
@Slf4j
public final class StageProgressEmitter {

    private static final int MAX_SPIN = 32;

    private StageProgressEmitter() {
    }

    public static Consumer<StageEvent> consumer(Sinks.Many<StageEvent> sink) {
        return ev -> emitNext(sink, ev);
    }

    public static void emitNext(Sinks.Many<StageEvent> sink, StageEvent event) {
        if (sink == null || event == null) {
            return;
        }
        Sinks.EmitResult result;
        int spins = 0;
        do {
            result = sink.tryEmitNext(event);
            if (result == Sinks.EmitResult.FAIL_NON_SERIALIZED && spins++ < MAX_SPIN) {
                Thread.onSpinWait();
                continue;
            }
            break;
        } while (true);
        if (result.isFailure() && result != Sinks.EmitResult.FAIL_ZERO_SUBSCRIBER) {
            log.warn("[Stage] emit failed step={} result={}", event.getStep(), result);
        }
    }

    public static void complete(Sinks.Many<StageEvent> sink) {
        if (sink == null) {
            return;
        }
        Sinks.EmitResult result = sink.tryEmitComplete();
        if (result.isFailure() && result != Sinks.EmitResult.FAIL_TERMINATED) {
            log.warn("[Stage] complete failed result={}", result);
        }
    }
}
