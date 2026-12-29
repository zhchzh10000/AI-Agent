package com.wanji.know.constant;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Elasticsearch 常量类
 * 统一管理 ES 相关的常量（如分词器名称、索引名、字段名等）
 */
public class EsConstants {

    // 私有化构造方法，防止类被实例化（常量类规范）
    private EsConstants() {
        throw new AssertionError("禁止实例化常量类 EsConstants");
    }

    /**
     * IK细粒度分词器（最大化分词，拆分粒度最细）
     */
    public static final String IK_ANALYZER_MAX_WORD = "ik_max_word";

    /**
     * IK粗粒度分词器（智能分词，拆分粒度更粗）
     */
    public static final String IK_ANALYZER_SMART = "ik_smart";


    /**
     * /* 自定义IK分词器（最大粒度）
     */
    public static final String IK_MAX_WORD_CUSTOM = "ik_max_word_custom";

    /**
     * 自定义IK分词器（粗粒度）
     */
    public static final String IK_SMART_CUSTOM = "ik_smart_custom";



    public static final int EMBEDDING_DIMS = 1024;

    /**
     * 默认分页页数
     */
    public static final int DEFAULT_PAGE_NUM = 1;

    /**
     * 默认分页大小
     */
    public static final int DEFAULT_PAGE_SIZE = 10;


    /**
     * 词条类型枚举：扩展词 / 停用词
     */
    @Getter
    @AllArgsConstructor
    public enum DictWordType {

        /**
         * 扩展词（ext）
         */
        EXT(1, "ext"),

        /**
         * 停用词（stop）
         */
        STOP(2, "stop");

        private final int code;
        private final String name;

        /**
         * 根据 code 获取枚举
         */
        public static DictWordType fromCode(Integer code) {
            if (code == null) {
                return DictWordType.EXT;
            }
            for (DictWordType type : DictWordType.values()) {
                if (type.code == code) {
                    return type;
                }
            }
            throw new IllegalArgumentException("无效的词条类型 code: " + code);
        }

        /**
         * 根据 name（如 "ext"）获取枚举
         */
        public static DictWordType fromName(String name) {
            if (name == null) {
                return DictWordType.EXT;

            }
            for (DictWordType type : DictWordType.values()) {
                if (type.name.equalsIgnoreCase(name)) {
                    return type;
                }
            }
            throw new IllegalArgumentException("无效的词条类型 name: " + name);
        }
    }
}
