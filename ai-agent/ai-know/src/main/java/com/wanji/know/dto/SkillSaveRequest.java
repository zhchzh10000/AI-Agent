package com.wanji.know.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

import java.util.List;

/**
 * 创建/更新技能及文件
 */
@Data
public class SkillSaveRequest {

    private String name;
    private String displayName;
    private String description;
    private String iconUrl;
    private String tags;
    @JsonAlias("isPublic")
    private Boolean isPublic;

    /** 技能类型：skill=技能型（两步创建+SKILL.md），tool=工具型（仅基本信息+绑模型）。缺省按 skill 处理 */
    @JsonAlias({"skill_type", "skillType"})
    private String skillType;

    /** 绑定的模型 id：skill 型绑 skill 模型，tool 型绑 flow 模型 */
    @JsonAlias({"model_id", "modelId"})
    private Long modelId;

    /** 可选：与工作区草稿对应的 ai_skill.id，完成创建时改为更新草稿而非新开记录 */
    @JsonAlias({"draft_skill_id", "draftSkillId"})
    private Long draftSkillId;

    private List<SkillFileItem> files;

    @Data
    public static class SkillFileItem {
        private String path;
        /**
         * 文本文件正文；省略或 {@code null} 表示不随请求传输，服务端落盘时保留工作区该路径已有内容（如 zip 导入的二进制）。
         */
        private String content;
    }
}
