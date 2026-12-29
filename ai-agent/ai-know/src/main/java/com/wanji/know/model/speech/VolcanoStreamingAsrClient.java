package com.wanji.know.model.speech;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 火山豆包流式 ASR WebSocket 客户端（双向流式优化版 bigmodel_async）。
 */
@Slf4j
public class VolcanoStreamingAsrClient extends WebSocketClient {

    private static final String DEFAULT_WS =
            "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async";
    private static final String DEFAULT_STREAM_RESOURCE = "volc.seedasr.sauc.duration";
    private static final int CONNECT_TIMEOUT_MS = 15_000;

    @Getter
    private final VolcanoSpeechStreamConfig config;
    private final Consumer<String> onPartial;
    private final Consumer<String> onError;
    private final Runnable onComplete;

    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final CountDownLatch connectLatch = new CountDownLatch(1);
    private int seq = 1;
    private volatile String latestText = "";

    public VolcanoStreamingAsrClient(VolcanoSpeechStreamConfig config,
                                     Consumer<String> onPartial,
                                     Consumer<String> onError,
                                     Runnable onComplete) {
        super(buildUri(config), buildHeaders(config));
        this.config = config;
        this.onPartial = onPartial;
        this.onError = onError;
        this.onComplete = onComplete;
    }

    public static VolcanoSpeechStreamConfig defaultStreamConfig(String accessKey, boolean newConsoleAuth, String appKey) {
        return VolcanoSpeechStreamConfig.builder()
                .accessKey(accessKey)
                .newConsoleAuth(newConsoleAuth)
                .uid(StrUtil.blankToDefault(appKey, "default"))
                .resourceId(DEFAULT_STREAM_RESOURCE)
                .wsUrl(DEFAULT_WS)
                .build();
    }

    public void connectAndInit() throws Exception {
        this.setConnectionLostTimeout(60);
        if (!connectBlocking(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            throw new IllegalStateException("连接火山流式 ASR 超时");
        }
        if (!connectLatch.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("火山流式 ASR 初始化超时");
        }
    }

    public synchronized void sendPcmChunk(byte[] pcm, boolean isLast) {
        if (!isOpen() || closed.get()) {
            return;
        }
        if (pcm == null) {
            pcm = new byte[0];
        }
        int currentSeq = isLast ? 0 : seq++;
        send(VolcanoSaucProtocol.buildAudioRequest(currentSeq, pcm, isLast));
    }

    public void finish() {
        sendPcmChunk(new byte[0], true);
    }

    public String getLatestText() {
        return latestText;
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        JSONObject payload = JSONUtil.createObj()
                .set("user", JSONUtil.createObj().set("uid", config.getUid()))
                .set("audio", JSONUtil.createObj()
                        .set("format", "pcm")
                        .set("codec", "raw")
                        .set("rate", 16000)
                        .set("bits", 16)
                        .set("channel", 1))
                .set("request", JSONUtil.createObj()
                        .set("model_name", StrUtil.blankToDefault(config.getModelName(), "bigmodel"))
                        .set("enable_itn", true)
                        .set("enable_punc", true)
                        .set("show_utterances", true)
                        .set("result_type", "full"));
        send(VolcanoSaucProtocol.buildFullClientRequest(seq++, payload));
        connectLatch.countDown();
    }

    @Override
    public void onMessage(String message) {
        log.debug("volcano stream unexpected text: {}", message);
    }

    @Override
    public void onMessage(ByteBuffer bytes) {
        byte[] data = new byte[bytes.remaining()];
        bytes.get(data);
        onBinaryMessage(data);
    }

    private void onBinaryMessage(byte[] bytes) {
        VolcanoSaucProtocol.ParsedResponse parsed = VolcanoSaucProtocol.parseResponse(bytes);
        if (parsed.error) {
            String msg = StrUtil.blankToDefault(parsed.errorMessage, "code=" + parsed.errorCode);
            log.warn("volcano stream error: {}", msg);
            if (onError != null) {
                onError.accept(msg);
            }
            return;
        }
        if (StrUtil.isNotBlank(parsed.text)) {
            latestText = parsed.text.trim();
            if (onPartial != null) {
                onPartial.accept(latestText);
            }
        }
        if (parsed.lastPackage) {
            if (onComplete != null) {
                onComplete.run();
            }
        }
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        closed.set(true);
        connectLatch.countDown();
        log.debug("volcano stream closed code={} reason={}", code, reason);
    }

    @Override
    public void onError(Exception ex) {
        log.warn("volcano stream ws error: {}", ex.getMessage());
        connectLatch.countDown();
        if (onError != null) {
            onError.accept(ex.getMessage());
        }
    }

    public void closeQuietly() {
        closed.set(true);
        try {
            closeBlocking();
        } catch (Exception e) {
            log.debug("close volcano stream: {}", e.getMessage());
        }
    }

    private static URI buildUri(VolcanoSpeechStreamConfig config) {
        String url = StrUtil.blankToDefault(config.getWsUrl(), DEFAULT_WS);
        return URI.create(url);
    }

    private static Map<String, String> buildHeaders(VolcanoSpeechStreamConfig config) {
        String resourceId = StrUtil.blankToDefault(config.getResourceId(), DEFAULT_STREAM_RESOURCE);
        String connectId = IdUtil.fastSimpleUUID();
        if (config.isNewConsoleAuth()) {
            return Map.of(
                    "X-Api-Key", config.getAccessKey(),
                    "X-Api-Resource-Id", resourceId,
                    "X-Api-Connect-Id", connectId);
        }
        return Map.of(
                "X-Api-App-Key", StrUtil.blankToDefault(config.getAppKey(), "default"),
                "X-Api-Access-Key", config.getAccessKey(),
                "X-Api-Resource-Id", resourceId,
                "X-Api-Connect-Id", connectId);
    }
}
