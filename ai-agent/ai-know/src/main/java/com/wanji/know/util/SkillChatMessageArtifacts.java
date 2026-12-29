package com.wanji.know.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 助手消息中 SimpleClaw 产出文件的持久化后缀（与用户 {@code <<<skill-chat-attachments>>>} 对称）。
 */
public final class SkillChatMessageArtifacts {

    public static final String MARKER = "\n<<<skill-chat-artifacts>>>\n";

    private static final Pattern MARKER_PATTERN = Pattern.compile("\n<<<skill-chat-artifacts>>>[\\s\\S]*$");

    private SkillChatMessageArtifacts() {
    }

    public static String formatAssistantContentForStorage(String visibleContent,
            List<SimpleClawResponseParser.ArtifactEntry> artifacts) {
        String visible = StrUtil.nullToEmpty(visibleContent);
        if (CollUtil.isEmpty(artifacts)) {
            return visible;
        }
        JSONArray arr = new JSONArray();
        for (SimpleClawResponseParser.ArtifactEntry entry : artifacts) {
            if (entry == null || StrUtil.isBlank(entry.accessUrl())) {
                continue;
            }
            JSONObject row = new JSONObject();
            row.set("name", StrUtil.blankToDefault(entry.name(), "file"));
            row.set("accessUrl", entry.accessUrl());
            row.set("type", StrUtil.blankToDefault(entry.type(), "file"));
            if (StrUtil.isNotBlank(entry.action())) {
                row.set("action", entry.action());
            }
            if (StrUtil.isNotBlank(entry.tool())) {
                row.set("tool", entry.tool());
            }
            arr.add(row);
        }
        if (arr.isEmpty()) {
            return visible;
        }
        return visible + MARKER + arr.toString();
    }

    public static String stripMarkerFromContent(String storedContent) {
        if (StrUtil.isBlank(storedContent)) {
            return "";
        }
        return MARKER_PATTERN.matcher(storedContent).replaceAll("").trim();
    }
}
