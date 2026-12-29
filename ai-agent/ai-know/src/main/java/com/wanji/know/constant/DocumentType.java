package com.wanji.know.constant;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
@JsonFormat(shape = JsonFormat.Shape.OBJECT)
public enum DocumentType {

    /**
     * 纯文本
     */
    TEXT("text"),

    /**
     * PDF
     */
    PDF("pdf"),

    /**
     * doc
     */
    DOC("doc"),

    /**
     * docx
     */
    DOCX("docx"),

    /**
     * xls
     */
    XLS("xls"),

    /**
     * xlsx
     */
    XLSX("xlsx"),

    /**
     * ppt
     */
    PPT("ppt"),


    /**
     * pptx
     */
    PPTX("pptx"),

    /**
     * 图片（jpg/png/bmp/gif 等，通过 OCR 解析文字）
     */
    IMAGE("image"),
    ;

    private final String type;

    /** 图片扩展名统一映射到 IMAGE */
    private static final java.util.Set<String> IMAGE_EXTENSIONS = java.util.Set.of(
            "jpg", "jpeg", "png", "bmp", "gif");

    /**
     * 是否为图片扩展名；兼容 {@code image/png} 等 MIME 输入。
     */
    public static boolean isImageType(String type) {
        String normalized = normalize(type);
        return normalized != null && IMAGE_EXTENSIONS.contains(normalized);
    }

    public static DocumentType fromType(String type) {
        String lower = normalize(type);
        if (lower == null) {
            throw new IllegalArgumentException("文档类型不能为空");
        }
        if (IMAGE_EXTENSIONS.contains(lower)) {
            return IMAGE;
        }
        for (DocumentType value : values()) {
            if (value.type.equals(lower)) {
                return value;
            }
        }
        throw new IllegalArgumentException("无效的文档类型：" + type);
    }

    private static String normalize(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        String lower = type.trim().toLowerCase();
        if (lower.startsWith("image/")) {
            lower = lower.substring("image/".length());
        }
        return lower;
    }
}
