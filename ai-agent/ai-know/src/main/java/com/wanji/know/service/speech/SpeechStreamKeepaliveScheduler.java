package com.wanji.know.service.speech;

import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Component
public class SpeechStreamKeepaliveScheduler {

    private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(
            2,
            r -> {
                Thread t = new Thread(r, "speech-stream-keepalive");
                t.setDaemon(true);
                return t;
            });

    public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, long initialDelayMs, long periodMs) {
        return executor.scheduleAtFixedRate(task, initialDelayMs, periodMs, TimeUnit.MILLISECONDS);
    }

    public ScheduledFuture<?> schedule(Runnable task, long delayMs) {
        return executor.schedule(task, delayMs, TimeUnit.MILLISECONDS);
    }
}
