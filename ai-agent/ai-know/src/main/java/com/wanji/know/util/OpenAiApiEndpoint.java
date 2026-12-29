package com.wanji.know.util;

import cn.hutool.core.util.StrUtil;
import org.springframework.ai.openai.api.OpenAiApi;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 将模型管理中的 API 地址拆成 Spring AI {@link OpenAiApi} 的 {@code baseUrl} + 路径。
 *
 * <p>Spring AI 默认在 baseUrl 后拼接 {@code /v1/chat/completions}。地址若已带版本段
 * （如 OpenAI {@code .../v1}、智谱 {@code .../api/paas/v4}），则只再拼 {@code /chat/completions}，
 * 避免变成 {@code .../v4/v1/chat/completions}。
 */
public final class OpenAiApiEndpoint {

    public static final String DEFAULT_BASE_URL = "https://api.openai.com";
    public static final String DEFAULT_COMPLETIONS_PATH = "/v1/chat/completions";
    public static final String DEFAULT_EMBEDDINGS_PATH = "/v1/embeddings";

    private static final Pattern VERSION_SUFFIX = Pattern.compile("(?i)/v\\d+$");
    private static final Pattern CHAT_COMPLETIONS_SUFFIX = Pattern.compile("(?i)/chat/completions?$");

    private final String baseUrl;
    private final String completionsPath;
    private final String embeddingsPath;

    private OpenAiApiEndpoint(String baseUrl, String completionsPath, String embeddingsPath) {
        this.baseUrl = baseUrl;
        this.completionsPath = completionsPath;
        this.embeddingsPath = embeddingsPath;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public String completionsPath() {
        return completionsPath;
    }

    public String embeddingsPath() {
        return embeddingsPath;
    }

    public String chatCompletionsUrl() {
        return trimTrailingSlash(baseUrl) + completionsPath;
    }

    public static OpenAiApiEndpoint parse(String modelUrl) {
        String u = StrUtil.nullToEmpty(modelUrl).trim();
        if (StrUtil.isBlank(u)) {
            return new OpenAiApiEndpoint(DEFAULT_BASE_URL, DEFAULT_COMPLETIONS_PATH, DEFAULT_EMBEDDINGS_PATH);
        }
        u = trimTrailingSlash(u);

        Matcher chat = CHAT_COMPLETIONS_SUFFIX.matcher(u);
        if (chat.find()) {
            String prefix = trimTrailingSlash(u.substring(0, chat.start()));
            return fromBasePossiblyVersioned(prefix);
        }
        return fromBasePossiblyVersioned(u);
    }

    /**
     * 把解析结果写到 Spring AI builder：已带 /v1、/v4 时 completionsPath 为 {@code /chat/completions}。
     */
    public static void applyTo(OpenAiApi.Builder builder, String modelUrl) {
        if (builder == null || StrUtil.isBlank(modelUrl)) {
            return;
        }
        OpenAiApiEndpoint ep = parse(modelUrl);
        builder.baseUrl(ep.baseUrl());
        builder.completionsPath(ep.completionsPath());
        builder.embeddingsPath(ep.embeddingsPath());
    }

    private static OpenAiApiEndpoint fromBasePossiblyVersioned(String base) {
        String b = trimTrailingSlash(base);
        if (VERSION_SUFFIX.matcher(b).find()) {
            return new OpenAiApiEndpoint(b, "/chat/completions", "/embeddings");
        }
        return new OpenAiApiEndpoint(b, DEFAULT_COMPLETIONS_PATH, DEFAULT_EMBEDDINGS_PATH);
    }

    static String trimTrailingSlash(String u) {
        if (u == null) {
            return "";
        }
        String s = u.trim();
        while (s.endsWith("/") && s.length() > 1) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
