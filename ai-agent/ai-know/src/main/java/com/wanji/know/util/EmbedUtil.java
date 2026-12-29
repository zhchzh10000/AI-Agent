package com.wanji.know.util;

import cn.hutool.core.util.StrUtil;

public class EmbedUtil {


    /**
     * 对content 进行转换，去掉特殊符号如：▲
     *
     * @return
     */
    public static String clean(String content) {
        if (StrUtil.isBlank(content)) {
            return "";
        }
        // 只移除像 ▲、▼、■、◆ 等几何符号（U+25B2, U+25BC, U+25A0, U+25C6...）
        return content
                .replaceAll("[\\u25B2\\u25BC\\u25A0\\u25C6\\u25CF\\u25A1\\u25CB]", "")
                .trim();

        // 只移除已知会触发 Ollama tokenizer 异常的非常规符号（如 ▲、■、● 等）
        // 保留中文标点、英文标点、数字、字母、常见符号（如 %、℃、-、_）
        /*return content
                .replaceAll("[^\\u4e00-\\u9fa5a-zA-Z0-9\\s\\p{Punct}℃%‰€$¥·•…—–]", "") // 保留常用符号
                .replaceAll("\\s+", " ") // 多个空白合并为单空格
                .trim();*/
    }

    public static void main(String[] args) {
        String content = "▲、▼、■、◆中国报告大厅权威发布的《2020年中国激光上市公司利润规模排行榜（一季度）》中排名第二";
        System.out.println(clean(content));
    }
}
