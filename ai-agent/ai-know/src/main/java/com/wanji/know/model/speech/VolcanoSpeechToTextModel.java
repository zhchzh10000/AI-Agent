package com.wanji.know.model.speech;

import cn.hutool.core.codec.Base64;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.Arrays;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 火山引擎豆包语音 ASR。
 * <ul>
 *   <li>极速版 flash：{@code volc.bigasr.auc_turbo} → {@code POST .../recognize/flash}</li>
 *   <li>流式 WebSocket：{@code volc.seedasr.sauc.duration} → {@code wss .../sauc/bigmodel_async}</li>
 *   <li>录音文件识别 1.0/2.0：{@code volc.bigasr.auc} / {@code volc.seedasr.auc} → submit + query</li>
 * </ul>
 */
@Slf4j
public class VolcanoSpeechToTextModel implements SpeechToTextModel {

    private static final int PCM_CHUNK_BYTES = 6400;

    private static final String FLASH_ENDPOINT =
            "https://openspeech.bytedance.com/api/v3/auc/bigmodel/recognize/flash";
    private static final String SUBMIT_ENDPOINT =
            "https://openspeech.bytedance.com/api/v3/auc/bigmodel/submit";
    private static final String QUERY_ENDPOINT =
            "https://openspeech.bytedance.com/api/v3/auc/bigmodel/query";

    private static final String DEFAULT_RESOURCE_ID = "volc.seedasr.auc";
    private static final String TURBO_RESOURCE_ID = "volc.bigasr.auc_turbo";

    private static final String SUCCESS_STATUS = "20000000";
    private static final String STATUS_PROCESSING = "20000001";
    private static final String STATUS_QUEUED = "20000002";
    private static final String STATUS_SILENT = "20000003";

    private final String appKey;
    private final String accessKey;
    private final String resourceId;
    private final String endpoint;
    private final String modelName;
    /** 新版控制台：仅 {@code X-Api-Key}；旧版：{@code X-Api-App-Key} + {@code X-Api-Access-Key} */
    private final boolean newConsoleAuth;
    private final boolean streamMode;
    @Getter
    private final VolcanoSpeechStreamConfig streamConfig;

    public VolcanoSpeechToTextModel(String appKey, String accessKey, String resourceId, String endpoint,
                                      String modelName, boolean newConsoleAuth,
                                      boolean streamMode, VolcanoSpeechStreamConfig streamConfig) {
        this.appKey = appKey;
        this.accessKey = accessKey;
        this.resourceId = resourceId;
        this.endpoint = endpoint;
        this.modelName = modelName;
        this.newConsoleAuth = newConsoleAuth;
        this.streamMode = streamMode;
        this.streamConfig = streamConfig;
    }

    @Override
    public String transcribe(byte[] audioBytes, String filename) throws Exception {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new IllegalArgumentException("音频为空");
        }
        String rid = StrUtil.blankToDefault(resourceId, DEFAULT_RESOURCE_ID);
        String fmt = detectAudioFormat(audioBytes, filename);
        log.info("volcano speech2text begin streamMode={} resourceId={} format={} bytes={}",
                streamMode, rid, fmt, audioBytes.length);
        if (streamMode && streamConfig != null && canStreamFormat(fmt)) {
            return transcribeStreaming(audioBytes, fmt);
        }
        if (useFlashApi(rid)) {
            return transcribeFlash(audioBytes, fmt, rid);
        }
        return transcribeSubmitQuery(audioBytes, fmt, rid);
    }

    /** flash 仅支持 turbo 资源；2.0 的 seedasr.auc 会报 45000000 not allowed */
    static boolean useFlashApi(String resourceId) {
        return TURBO_RESOURCE_ID.equalsIgnoreCase(resourceId);
    }

    static boolean canStreamFormat(String format) {
        return "pcm".equals(format) || "wav".equals(format);
    }

    private String transcribeStreaming(byte[] audioBytes, String format) throws Exception {
        byte[] pcm = toPcm16Le(audioBytes, format);
        if (pcm.length == 0) {
            throw new IllegalStateException("未检测到人声，请靠近麦克风重试");
        }
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> latest = new AtomicReference<>("");
        AtomicReference<Exception> error = new AtomicReference<>();
        VolcanoStreamingAsrClient client = new VolcanoStreamingAsrClient(
                streamConfig,
                latest::set,
                msg -> error.set(new IllegalStateException(msg)),
                done::countDown);
        try {
            client.connectAndInit();
            for (int i = 0; i < pcm.length; i += PCM_CHUNK_BYTES) {
                if (error.get() != null) {
                    break;
                }
                int end = Math.min(i + PCM_CHUNK_BYTES, pcm.length);
                boolean last = end >= pcm.length;
                client.sendPcmChunk(Arrays.copyOfRange(pcm, i, end), last);
                if (!last) {
                    Thread.sleep(20);
                }
            }
            if (pcm.length == 0) {
                client.finish();
            }
            if (!done.await(120, TimeUnit.SECONDS) && StrUtil.isBlank(latest.get())) {
                throw new IllegalStateException("火山流式语音转写超时");
            }
            if (error.get() != null) {
                throw error.get();
            }
            String text = StrUtil.blankToDefault(latest.get(), client.getLatestText()).trim();
            if (StrUtil.isBlank(text)) {
                throw new IllegalStateException("未检测到人声，请靠近麦克风重试");
            }
            return text;
        } finally {
            client.closeQuietly();
        }
    }

    static byte[] toPcm16Le(byte[] audioBytes, String format) {
        if (audioBytes == null || audioBytes.length == 0) {
            return new byte[0];
        }
        if ("pcm".equals(format)) {
            return audioBytes;
        }
        if ("wav".equals(format) && audioBytes.length > 44
                && audioBytes[0] == 'R' && audioBytes[1] == 'I') {
            return extractWavPcm(audioBytes);
        }
        return audioBytes;
    }

    private static byte[] extractWavPcm(byte[] wav) {
        int offset = 12;
        while (offset + 8 <= wav.length) {
            String id = new String(wav, offset, 4);
            int size = ByteBuffer.wrap(wav, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            offset += 8;
            if ("data".equals(id) && offset + size <= wav.length) {
                return Arrays.copyOfRange(wav, offset, offset + size);
            }
            offset += size;
        }
        return Arrays.copyOfRange(wav, 44, wav.length);
    }

    private String transcribeFlash(byte[] audioBytes, String format, String rid) throws Exception {
        String url = StrUtil.blankToDefault(endpoint, FLASH_ENDPOINT);
        String body = buildAudioRequestBody(audioBytes, format, false);
        HttpResponse resp = postVolcano(url, rid, IdUtil.fastSimpleUUID(), body);
        return parseSuccessResponse(resp);
    }

    private String transcribeSubmitQuery(byte[] audioBytes, String format, String rid) throws Exception {
        String taskId = IdUtil.fastSimpleUUID();
        String body = buildAudioRequestBody(audioBytes, format, true);
        HttpResponse submitResp = postVolcano(SUBMIT_ENDPOINT, rid, taskId, body);
        String submitStatus = apiStatus(submitResp);
        if (!SUCCESS_STATUS.equals(submitStatus)) {
            throw volcanoError("火山语音提交失败", submitStatus, submitResp);
        }
        String logId = submitResp.header("X-Tt-Logid");
        long deadline = System.currentTimeMillis() + 120_000;
        while (System.currentTimeMillis() < deadline) {
            HttpResponse queryResp = queryVolcano(rid, taskId, logId);
            String status = apiStatus(queryResp);
            if (SUCCESS_STATUS.equals(status)) {
                return parseSuccessResponse(queryResp);
            }
            if (STATUS_PROCESSING.equals(status) || STATUS_QUEUED.equals(status)) {
                Thread.sleep(800);
                continue;
            }
            if (STATUS_SILENT.equals(status)) {
                throw new IllegalStateException("未检测到人声，请靠近麦克风重试");
            }
            throw volcanoError("火山语音转写失败", status, queryResp);
        }
        throw new IllegalStateException("火山语音转写超时，请稍后重试");
    }

    private HttpResponse postVolcano(String url, String rid, String requestId, String body) {
        return applyAuthHeaders(HttpRequest.post(url), rid, requestId)
                .header("Content-Type", "application/json")
                .timeout(120_000)
                .body(body)
                .execute();
    }

    private HttpResponse queryVolcano(String rid, String requestId, String logId) {
        HttpRequest req = applyAuthHeaders(HttpRequest.post(QUERY_ENDPOINT), rid, requestId)
                .header("Content-Type", "application/json")
                .timeout(60_000)
                .body("{}");
        if (StrUtil.isNotBlank(logId)) {
            req.header("X-Tt-Logid", logId);
        }
        return req.execute();
    }

    private HttpRequest applyAuthHeaders(HttpRequest req, String rid, String requestId) {
        req.header("X-Api-Resource-Id", rid)
                .header("X-Api-Request-Id", requestId)
                .header("X-Api-Sequence", "-1");
        if (newConsoleAuth) {
            req.header("X-Api-Key", accessKey);
        } else {
            req.header("X-Api-App-Key", appKey)
                    .header("X-Api-Access-Key", accessKey);
        }
        return req;
    }

    private String buildAudioRequestBody(byte[] audioBytes, String format, boolean asyncExtra) {
        JSONObject request = JSONUtil.createObj()
                .set("model_name", StrUtil.blankToDefault(modelName, "bigmodel"));
        if (asyncExtra) {
            request.set("enable_itn", true).set("enable_punc", true);
        }
        String uid = StrUtil.blankToDefault(appKey, "default");
        return JSONUtil.createObj()
                .set("user", JSONUtil.createObj().set("uid", uid))
                .set("audio", JSONUtil.createObj()
                        .set("data", Base64.encode(audioBytes))
                        .set("format", format))
                .set("request", request)
                .toString();
    }

    private String parseSuccessResponse(HttpResponse resp) throws Exception {
        String statusCode = apiStatus(resp);
        String respBody = resp.body();
        if (!SUCCESS_STATUS.equals(statusCode)) {
            throw volcanoError("火山语音转写失败", statusCode, resp);
        }
        String text = extractText(respBody);
        if (StrUtil.isBlank(text)) {
            throw new IllegalStateException("火山语音转写返回无文本: " + StrUtil.subPre(respBody, 300));
        }
        return text.trim();
    }

    private static IllegalStateException volcanoError(String prefix, String status, HttpResponse resp) {
        String msg = resp.header("X-Api-Message");
        String body = StrUtil.subPre(resp.body(), 500);
        log.warn("{} status={} message={} body={}", prefix, status, msg, body);
        String detail = StrUtil.blankToDefault(msg, body);
        if (StrUtil.isNotBlank(status)) {
            return new IllegalStateException(prefix + ": " + status
                    + (StrUtil.isNotBlank(detail) ? " " + detail : ""));
        }
        return new IllegalStateException(prefix + (StrUtil.isNotBlank(detail) ? ": " + detail : ""));
    }

    private static String apiStatus(HttpResponse resp) {
        String s = resp.header("X-Api-Status-Code");
        if (StrUtil.isBlank(s)) {
            s = resp.header("x-api-status-code");
        }
        return s;
    }

    /**
     * 按文件头识别格式。飞书 Android 实际为 wav，iOS aac 容器多为 m4a。
     */
    static String detectAudioFormat(byte[] audioBytes, String filename) {
        if (audioBytes != null && audioBytes.length >= 12) {
            if (audioBytes[0] == 'R' && audioBytes[1] == 'I' && audioBytes[2] == 'F' && audioBytes[3] == 'F') {
                return "wav";
            }
            if (audioBytes[4] == 'f' && audioBytes[5] == 't' && audioBytes[6] == 'y' && audioBytes[7] == 'p') {
                return "m4a";
            }
            if ((audioBytes[0] & 0xFF) == 0xFF && ((audioBytes[1] & 0xF0) == 0xF0)) {
                return "aac";
            }
        }
        return inferAudioFormatFromName(filename);
    }

    static String inferAudioFormatFromName(String filename) {
        if (StrUtil.isBlank(filename) || !filename.contains(".")) {
            return "wav";
        }
        String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
        return switch (ext) {
            case "mp3", "wav", "ogg", "m4a", "amr" -> ext;
            case "aac" -> "m4a";
            case "webm" -> "ogg";
            default -> "wav";
        };
    }

    static String extractText(String respBody) {
        if (StrUtil.isBlank(respBody)) {
            return null;
        }
        JSONObject o = JSONUtil.parseObj(respBody);
        String text = o.getByPath("result.text", String.class);
        if (StrUtil.isNotBlank(text)) {
            return text;
        }
        text = o.getByPath("result.additions.text", String.class);
        if (StrUtil.isNotBlank(text)) {
            return text;
        }
        JSONObject result = o.getJSONObject("result");
        if (result != null) {
            Object utterances = result.get("utterances");
            if (utterances instanceof JSONArray arr && !arr.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (Object item : arr) {
                    if (item instanceof JSONObject u) {
                        String uText = u.getStr("text");
                        if (StrUtil.isNotBlank(uText)) {
                            sb.append(uText);
                        }
                    }
                }
                if (!sb.isEmpty()) {
                    return sb.toString();
                }
            }
        }
        return o.getStr("text");
    }
}
