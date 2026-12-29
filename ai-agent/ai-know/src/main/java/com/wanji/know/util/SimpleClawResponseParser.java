package com.wanji.know.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.constant.Constants;
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 解析技能模型（SimpleClaw）OpenAI 兼容响应中的正文与 {@code simpleclaw_artifacts}。
 */
@Slf4j
public final class SimpleClawResponseParser {

    private SimpleClawResponseParser() {
    }

    public record ArtifactEntry(String name, String accessUrl, String tool, String action, String type) {
    }

    public record ParsedSkillModelResponse(String assistantContent, List<ArtifactEntry> artifacts) {
    }

    /**
     * OpenAI 兼容响应若仅含 {@code error} 字段（无 choices），视为上游失败。
     */
    public static void throwIfErrorPayload(String body) {
        if (StrUtil.isBlank(body)) {
            return;
        }
        try {
            JSONObject root = JSONUtil.parseObj(body);
            if (!root.containsKey("error")) {
                return;
            }
            if (root.containsKey("choices")) {
                JSONArray choices = root.getJSONArray("choices");
                if (choices != null && !choices.isEmpty()) {
                    return;
                }
            }
            JSONObject err = root.getJSONObject("error");
            String msg = err != null
                    ? StrUtil.blankToDefault(err.getStr("message"), err.toString())
                    : body.trim();
            throw new ServiceException("技能模型返回错误：" + StrUtil.nullToEmpty(msg));
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            log.debug("throwIfErrorPayload 跳过: {}", e.toString());
        }
    }

    public static ParsedSkillModelResponse parse(String body) {
        if (StrUtil.isBlank(body)) {
            return new ParsedSkillModelResponse("", List.of());
        }
        try {
            JSONObject root = JSONUtil.parseObj(body);
            String content = extractAssistantText(root);
            List<ArtifactEntry> artifacts = extractArtifacts(root);
            return new ParsedSkillModelResponse(content, artifacts);
        } catch (Exception e) {
            log.warn("解析技能模型响应失败: {}", e.toString());
            return new ParsedSkillModelResponse(body.trim(), List.of());
        }
    }

    /**
     * 将磁盘绝对路径或 {@code /profile/…} 转为前端可访问的 {@code /profile/…} Web 路径。
     */
    public static String toProfileWebPath(String rawPath) {
        if (StrUtil.isBlank(rawPath)) {
            return "";
        }
        String input = rawPath.trim().replace('\\', '/');
        if (input.startsWith("http://") || input.startsWith("https://")) {
            return input;
        }
        String profilePrefix = Constants.RESOURCE_PREFIX_LEGACY;
        if (input.startsWith(profilePrefix + "/") || profilePrefix.equals(input)) {
            return input;
        }
        String configuredPrefix = WanjiConfig.getResourcePrefix();
        if (StrUtil.isNotBlank(configuredPrefix)
                && (input.startsWith(configuredPrefix + "/") || configuredPrefix.equals(input))) {
            if (configuredPrefix.equals(profilePrefix)) {
                return input;
            }
            String suffix = input.equals(configuredPrefix) ? "" : input.substring(configuredPrefix.length());
            if (!suffix.startsWith("/")) {
                suffix = "/" + suffix;
            }
            return profilePrefix + suffix;
        }
        try {
            Path profileBase = Paths.get(WanjiConfig.getProfile()).toAbsolutePath().normalize();
            Path candidate = Paths.get(input);
            if (candidate.isAbsolute()) {
                Path norm = candidate.normalize();
                if (norm.startsWith(profileBase)) {
                    String rel = profileBase.relativize(norm).toString().replace('\\', '/');
                    return profilePrefix + "/" + rel;
                }
            }
        } catch (Exception e) {
            log.debug("toProfileWebPath 失败 raw={}: {}", rawPath, e.toString());
        }
        if (input.startsWith("/")) {
            return profilePrefix + input;
        }
        return profilePrefix + "/" + input;
    }

    private static String extractAssistantText(JSONObject root) {
        if (root.containsKey("choices")) {
            JSONArray choices = root.getJSONArray("choices");
            if (choices != null && !choices.isEmpty()) {
                JSONObject first = choices.getJSONObject(0);
                if (first != null) {
                    JSONObject message = first.getJSONObject("message");
                    if (message != null && message.containsKey("content")) {
                        return StrUtil.nullToEmpty(message.getStr("content"));
                    }
                    String text = first.getStr("text");
                    if (StrUtil.isNotBlank(text)) {
                        return text;
                    }
                }
            }
        }
        if (root.containsKey("content")) {
            return StrUtil.nullToEmpty(root.getStr("content"));
        }
        return "";
    }

    private static List<ArtifactEntry> extractArtifacts(JSONObject root) {
        JSONObject artifactsRoot = root.getJSONObject("simpleclaw_artifacts");
        if (artifactsRoot == null) {
            return List.of();
        }
        Map<String, JSONObject> byPath = new LinkedHashMap<>();
        mergeArtifactArray(artifactsRoot.getJSONArray("files"), byPath);
        mergeArtifactArray(artifactsRoot.getJSONArray("created_files"), byPath);
        mergeArtifactArray(artifactsRoot.getJSONArray("edited_files"), byPath);
        if (byPath.isEmpty()) {
            return List.of();
        }
        List<ArtifactEntry> out = new ArrayList<>();
        for (JSONObject item : byPath.values()) {
            ArtifactEntry entry = toArtifactEntry(item);
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }

    private static void mergeArtifactArray(JSONArray arr, Map<String, JSONObject> byPath) {
        if (arr == null || arr.isEmpty()) {
            return;
        }
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String path = StrUtil.trimToNull(item.getStr("path"));
            if (path == null) {
                continue;
            }
            byPath.put(path, item);
        }
    }

    private static ArtifactEntry toArtifactEntry(JSONObject item) {
        String rawPath = StrUtil.trimToNull(item.getStr("path"));
        if (rawPath == null) {
            return null;
        }
        String fileName = Paths.get(rawPath.replace('\\', '/')).getFileName().toString();
        if (StrUtil.isBlank(fileName)) {
            fileName = "file";
        }
        String accessUrl = toProfileWebPath(rawPath);
        String tool = StrUtil.trimToNull(item.getStr("tool"));
        String action = StrUtil.trimToNull(item.getStr("action"));
        String type = inferAttachmentType(fileName);
        return new ArtifactEntry(fileName, accessUrl, tool, action, type);
    }

    private static String inferAttachmentType(String fileName) {
        String lower = StrUtil.nullToEmpty(fileName).toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        if (dot < 0) {
            return "file";
        }
        String ext = lower.substring(dot + 1);
        if (CollUtil.newArrayList("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg").contains(ext)) {
            return "image";
        }
        return "file";
    }
}
