package com.wanji.know.service.speech;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.model.speech.VolcanoSpeechStreamConfig;
import com.wanji.know.model.speech.VolcanoStreamingAsrClient;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
public class SpeechStreamSession {

    /** 16kHz mono 16bit，约 200ms 静音 */
    private static final byte[] SILENCE_200MS = new byte[6400];
    private static final long KEEPALIVE_INTERVAL_MS = 3_000;
    private static final long KEEPALIVE_IDLE_MS = 3_500;

    @Getter
    private final String sessionId;
    private final VolcanoSpeechStreamConfig config;
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final AtomicBoolean finished = new AtomicBoolean(false);
    private final Runnable onClosed;
    private final SpeechStreamKeepaliveScheduler keepaliveScheduler;

    private volatile VolcanoStreamingAsrClient client;
    private volatile long lastAudioSentAt;
    private volatile ScheduledFuture<?> keepaliveTask;
    /** 飞书 wav 分片首包可能带 44 字节 RIFF 头，仅需剥离一次 */
    private volatile boolean wavHeaderStripped;

    @Getter
    private volatile String latestText = "";

    public SpeechStreamSession(String sessionId,
                               VolcanoSpeechStreamConfig config,
                               Runnable onClosed,
                               SpeechStreamKeepaliveScheduler keepaliveScheduler) {
        this.sessionId = sessionId;
        this.config = config;
        this.onClosed = onClosed;
        this.keepaliveScheduler = keepaliveScheduler;
    }

    public void registerEmitter(SseEmitter emitter) {
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        safeSend(emitter, "ready", sessionId);
        if (StrUtil.isNotBlank(latestText)) {
            safeSend(emitter, "partial", latestText);
        }
    }

    /** 创建会话后预连火山 ASR，减少首包识别延迟 */
    public void preconnectAsync() {
        keepaliveScheduler.schedule(() -> {
            if (finished.get()) {
                return;
            }
            try {
                ensureConnected();
            } catch (Exception e) {
                log.warn("speech stream preconnect failed sessionId={}: {}", sessionId, e.getMessage());
            }
        }, 0);
    }

    public void sendChunk(byte[] pcm) throws Exception {
        if (finished.get()) {
            return;
        }
        ensureConnected();
        if (pcm == null || pcm.length == 0) {
            return;
        }
        byte[] normalized = normalizeAudioChunk(pcm);
        if (normalized.length == 0) {
            return;
        }
        client.sendPcmChunk(normalized, false);
        lastAudioSentAt = System.currentTimeMillis();
    }

    private byte[] normalizeAudioChunk(byte[] chunk) {
        if (chunk == null || chunk.length == 0) {
            return new byte[0];
        }
        if (!wavHeaderStripped && chunk.length >= 44
                && chunk[0] == 'R' && chunk[1] == 'I' && chunk[2] == 'F' && chunk[3] == 'F') {
            wavHeaderStripped = true;
            byte[] pcm = new byte[chunk.length - 44];
            System.arraycopy(chunk, 44, pcm, 0, pcm.length);
            return pcm;
        }
        return chunk;
    }

    public void finish() throws Exception {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        stopKeepalive();
        try {
            ensureConnected();
            client.finish();
        } catch (Exception e) {
            log.warn("speech stream finish failed sessionId={}: {}", sessionId, e.getMessage());
            broadcastEvent("complete", latestText);
            closeClientOnly();
            notifyClosed();
        }
    }

    public void cancel() {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        stopKeepalive();
        closeClientOnly();
        notifyClosed();
    }

    public void close() {
        finished.set(true);
        stopKeepalive();
        closeClientOnly();
        emitters.clear();
    }

    private synchronized void ensureConnected() throws Exception {
        if (client != null && client.isOpen()) {
            return;
        }
        closeClientOnly();
        client = new VolcanoStreamingAsrClient(
                config,
                this::handlePartial,
                this::handleVolcanoError,
                this::handleComplete);
        client.connectAndInit();
        lastAudioSentAt = System.currentTimeMillis();
        startKeepalive();
    }

    private void startKeepalive() {
        stopKeepalive();
        keepaliveTask = keepaliveScheduler.scheduleAtFixedRate(() -> {
            if (finished.get()) {
                stopKeepalive();
                return;
            }
            VolcanoStreamingAsrClient c = client;
            if (c == null || !c.isOpen()) {
                return;
            }
            long idle = System.currentTimeMillis() - lastAudioSentAt;
            if (idle >= KEEPALIVE_IDLE_MS) {
                try {
                    c.sendPcmChunk(SILENCE_200MS, false);
                    lastAudioSentAt = System.currentTimeMillis();
                } catch (Exception e) {
                    log.debug("speech stream keepalive failed: {}", e.getMessage());
                }
            }
        }, KEEPALIVE_INTERVAL_MS, KEEPALIVE_INTERVAL_MS);
    }

    private void stopKeepalive() {
        if (keepaliveTask != null) {
            keepaliveTask.cancel(false);
            keepaliveTask = null;
        }
    }

    private void closeClientOnly() {
        if (client != null) {
            client.closeQuietly();
            client = null;
        }
    }

    private void handlePartial(String text) {
        latestText = text;
        broadcastEvent("partial", text);
    }

    private void handleComplete() {
        broadcastEvent("complete", latestText);
        finished.set(true);
        stopKeepalive();
        closeClientOnly();
        notifyClosed();
    }

    private void handleVolcanoError(String msg) {
        log.warn("volcano stream error sessionId={}: {}", sessionId, msg);
        closeClientOnly();
        if (finished.get()) {
            return;
        }
        if (isRecoverableVolcanoError(msg)) {
            broadcastEvent("warn", "识别连接已重建，请继续说话");
            return;
        }
        broadcastEvent("error", StrUtil.blankToDefault(msg, "语音识别失败"));
    }

    private static boolean isRecoverableVolcanoError(String msg) {
        if (StrUtil.isBlank(msg)) {
            return true;
        }
        String lower = msg.toLowerCase();
        return lower.contains("timeout") || lower.contains("waiting next packet");
    }

    private void notifyClosed() {
        emitters.clear();
        if (onClosed != null) {
            onClosed.run();
        }
    }

    private void broadcastEvent(String event, String data) {
        for (SseEmitter emitter : emitters) {
            safeSend(emitter, event, data);
        }
    }

    private static void safeSend(SseEmitter emitter, String event, String data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(StrUtil.blankToDefault(data, "")));
        } catch (IOException e) {
            log.debug("speech stream sse send failed: {}", e.getMessage());
        }
    }
}
