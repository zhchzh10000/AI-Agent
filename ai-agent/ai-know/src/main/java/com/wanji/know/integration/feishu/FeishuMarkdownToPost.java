package com.wanji.know.integration.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 将模型输出的 Markdown 转为飞书 IM「富文本」消息（msg_type=post）所需的 content JSON 字符串。
 * 参见飞书开放平台「发送消息」文档中 post 类型说明。
 */
public final class FeishuMarkdownToPost {

    private static final int MAX_ROWS = 400;
    private static final int MAX_LINE_CHARS = 6_000;

    /** 行内代码优先于加粗，避免 `**` 在反引号内被当成粗体 */
    private static final Pattern PAT_INLINE = Pattern.compile(
            "(`([^`]+)`)|(\\*\\*(.+?)\\*\\*)|(!\\[([^\\]]*)\\]\\([^)]*\\))|(\\[([^\\]]+)\\]\\(([^)]*)\\))");

    private FeishuMarkdownToPost() {}

    /**
     * @return 可直接作为 create/reply 消息 body 中 content 字段的 JSON 字符串（post 类型）
     */
    public static String toPostContentJson(String markdown) {
        if (markdown == null) {
            markdown = "";
        }
        markdown = markdown.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "");
        String[] lines = markdown.split("\n", -1);
        JSONArray content = new JSONArray();
        int rows = 0;
        for (String line : lines) {
            if (rows >= MAX_ROWS) {
                content.add(rowOf(textSeg("...(内容过长，以下省略)")));
                break;
            }
            if (line.length() > MAX_LINE_CHARS) {
                line = line.substring(0, MAX_LINE_CHARS) + "…";
            }
            line = stripHeaderPrefix(line);
            content.add(parseLineToRow(line));
            rows++;
        }
        if (content.isEmpty()) {
            content.add(rowOf(textSeg("")));
        }
        JSONObject zhCn = JSONUtil.createObj()
                .set("title", "")
                .set("content", content);
        return JSONUtil.createObj().set("zh_cn", zhCn).toString();
    }

    private static String stripHeaderPrefix(String line) {
        if (line.startsWith("#")) {
            return line.replaceFirst("^#{1,6}\\s*", "");
        }
        if (line.startsWith(">")) {
            return line.replaceFirst("^>\\s*", "");
        }
        return line;
    }

    private static JSONArray parseLineToRow(String line) {
        JSONArray row = new JSONArray();
        if (line.isEmpty()) {
            row.add(textSeg(""));
            return row;
        }
        Matcher m = PAT_INLINE.matcher(line);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) {
                appendPlain(row, line.substring(last, m.start()));
            }
            if (m.group(2) != null) {
                row.add(codeSeg(m.group(2)));
            } else if (m.group(4) != null) {
                row.add(boldSeg(m.group(4)));
            } else if (m.group(5) != null) {
                String alt = m.group(6);
                row.add(textSeg(StrUtil.isBlank(alt) ? "[图片]" : alt.trim()));
            } else if (m.group(7) != null) {
                String href = m.group(9) == null ? "" : m.group(9).trim();
                row.add(linkSeg(m.group(8), href));
            }
            last = m.end();
        }
        if (last < line.length()) {
            appendPlain(row, line.substring(last));
        }
        if (row.isEmpty()) {
            row.add(textSeg(""));
        }
        return row;
    }

    private static void appendPlain(JSONArray row, String s) {
        if (s == null || s.isEmpty()) {
            return;
        }
        row.add(textSeg(s));
    }

    private static JSONArray rowOf(JSONObject one) {
        JSONArray row = new JSONArray();
        row.add(one);
        return row;
    }

    private static JSONObject textSeg(String text) {
        return JSONUtil.createObj().set("tag", "text").set("text", text == null ? "" : text);
    }

    private static JSONObject boldSeg(String text) {
        // 注意：JSONArray.add 返回 boolean，不能链式 .add("bold") 传给 set，否则 style 会变成 true
        JSONArray style = JSONUtil.createArray();
        style.add("bold");
        return JSONUtil.createObj()
                .set("tag", "text")
                .set("text", text == null ? "" : text)
                .set("style", style);
    }

    private static JSONObject codeSeg(String text) {
        JSONArray style = JSONUtil.createArray();
        style.add("code");
        return JSONUtil.createObj()
                .set("tag", "text")
                .set("text", text == null ? "" : text)
                .set("style", style);
    }

    private static JSONObject linkSeg(String text, String href) {
        JSONObject o = JSONUtil.createObj()
                .set("tag", "a")
                .set("text", text == null ? "" : text);
        if (href != null && !href.isEmpty()) {
            o.set("href", href);
        }
        return o;
    }
}
