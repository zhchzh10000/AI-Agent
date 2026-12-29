package com.wanji.know.model.speech;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.nio.file.Files;

/**
 * 调用 OpenAI 兼容格式的 {@code POST /v1/audio/transcriptions}（multipart：file + model）。
 */
@Slf4j
@RequiredArgsConstructor
public class OpenAiCompatibleSpeechToTextModel implements SpeechToTextModel {

    private final String apiKey;
    private final String baseUrl;
    private final String modelName;
    private final String language;

    @Override
    public String transcribe(byte[] audioBytes, String filename) throws Exception {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new IllegalArgumentException("音频为空");
        }
        String name = StrUtil.blankToDefault(filename, "audio.m4a");
        File tmp = File.createTempFile("stt-", "-" + name);
        try {
            Files.write(tmp.toPath(), audioBytes);
            String url = normalizeBaseUrl(baseUrl) + "/audio/transcriptions";
            HttpRequest req = HttpRequest.post(url)
                    .header("Authorization", "Bearer " + apiKey)
                    .timeout(120_000)
                    .form("model", modelName)
                    .form("file", tmp);
            if (StrUtil.isNotBlank(language)) {
                req.form("language", language);
            }
            HttpResponse resp = req.execute();
            String body = resp.body();
            if (!resp.isOk()) {
                log.warn("speech2text HTTP {} : {}", resp.getStatus(), body);
                throw new IllegalStateException("语音转写请求失败: HTTP " + resp.getStatus());
            }
            JSONObject o = JSONUtil.parseObj(body);
            String text = o.getStr("text");
            if (StrUtil.isBlank(text)) {
                throw new IllegalStateException("语音转写返回无 text 字段: " + body);
            }
            return text.trim();
        } finally {
            try {
                Files.deleteIfExists(tmp.toPath());
            } catch (Exception ignored) {
            }
        }
    }

    static String normalizeBaseUrl(String apiUrl) {
        String u = StrUtil.blankToDefault(apiUrl, "https://api.openai.com/v1").trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        if (u.matches("(?i).*/v\\d+$")) {
            return u;
        }
        return u + "/v1";
    }
}
