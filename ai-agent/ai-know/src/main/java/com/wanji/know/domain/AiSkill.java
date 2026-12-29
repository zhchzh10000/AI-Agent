package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 技能中心 — 技能元数据
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_skill")
public class AiSkill extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 技能目录名（小写+数字+连字符），全局唯一
     */
    private String name;

    private String displayName;

    private String description;

    private String iconUrl;

    /**
     * 英文逗号分隔
     */
    private String tags;

    /**
     * 0 私有 1 公开
     */
    private Integer isPublic;

    /**
     * pending / active
     */
    private String status;

    /**
     * 对外发布标识（首次对外发布时生成）
     */
    private String publishKey;

    /**
     * close=未发布或已下线 open=已对外发布
     */
    private String publishStatus;

    /**
     * 页面访问路径快照
     */
    private String publishUrl;

    /**
     * 技能类型：skill=技能型（走技能模型 + SKILL.md），tool=工具型（走流模型，仅基本信息+绑模型）
     */
    private String skillType;

    /**
     * 绑定的模型 id：skill 型绑 skill 模型，tool 型绑 flow 模型
     */
    private Long modelId;

    private Long usageCount;

    private Long productCount;

    @TableLogic(value = "0", delval = "1")
    private String delFlag;

    @JsonIgnore
    @TableField(exist = false)
    private String searchKeyword;

    /** 列表查询：仅当前用户创建的技能（智能伙伴「我的技能」） */
    @JsonIgnore
    @TableField(exist = false)
    private Boolean onlyMine;

    /**
     * 列表：库中 SKILL.md 的前若干行（非表字段），避免下发全文。
     */
    @TableField(exist = false)
    private String skillMdPreview;
}
