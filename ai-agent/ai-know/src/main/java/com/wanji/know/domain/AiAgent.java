package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.annotation.Excel;
import com.wanji.common.core.domain.BaseEntity;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;
import java.util.List;

/**
 * 智能体管理对象 ai_agent
 *
 * @author wanji
 * @date 2026-01-07
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_agent")
public class AiAgent extends BaseEntity {

    /**
     * $column.columnComment
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 智能体名称
     */
    @Excel(name = "智能体名称")
    @Size(max = 50, message = "智能体名称长度不能超过50个字符")
    @TableField(value = "name")
    private String name;
    /**
     * 唯一标识
     */
    /**
     * 唯一标识
     */
    @Excel(name = "唯一标识")
    @TableField(value = "unique_key")
    private String uniqueKey;

    /**
     * 绑定知识库列表
     */
    @Excel(name = "绑定知识库列表")
    @TableField(value = "know_ids")
    private String knowIds;

    /**
     * 发布链接
     */
    @Excel(name = "发布链接")
    @TableField(value = "url")
    private String url;


    /**
     * 状态：发布（open）、未发布(close)
     */
    @Excel(name = "状态：发布（open）、未发布(close) ", readConverterExp = "open")
    @TableField(value = "status")
    private String status;

    /**
     * 智能体类型：NORMAL-普通 GENERAL-通用
     */
    @Excel(name = "智能体类型")
    @TableField(value = "agent_type")
    private String agentType;

    /**
     * 运营阶段：trial-试运营，official-正式
     */
    @Excel(name = "运营阶段")
    @TableField(value = "stage")
    private String stage;

    /**
     * 聊天页是否展示知识库开关（0隐藏 1展示）
     */
    @Excel(name = "知识库开关显示")
    @TableField(value = "kb_visible")
    private Boolean kbVisible;

    /**
     * 聊天页知识库开关默认状态（0默认关 1默认开）
     */
    @Excel(name = "知识库默认状态")
    @TableField(value = "kb_default_enabled")
    private Boolean kbDefaultEnabled;

    /**
     * 聊天页是否开放「任务模式」（0关闭 1开放）
     */
    @Excel(name = "任务模式")
    @TableField(value = "task_mode_enabled")
    private Boolean taskModeEnabled;

    /**
     * 回答单句后是否附知识库原文（0关闭 1开启；仅创建时可设置，创建后不可改）
     */
    @Excel(name = "句子溯源")
    @TableField(value = "sentence_cite_enabled")
    private Boolean sentenceCiteEnabled;

    /** 发布页按钮名称 */
    private String publishButtonText;

    /** 发布页按钮跳转地址（完整 http/https 链接） */
    private String publishButtonUrl;

    /** 发布页按钮是否显示 */
    private Boolean publishButtonVisible;

    /**
     * 知识库范围模式：FIXED 固定，DYNAMIC 动态
     */
    @TableField(value = "scope_mode")
    private String scopeMode;

    /**
     * 描述
     */
    @Excel(name = "描述")
    @Size(max = 100, message = "描述长度不能超过100个字符")
    @TableField(value = "description")
    private String description;

    /**
     * 智能体 Logo（相对路径，如 /profile/upload/2026/...；为空时前端使用默认图标）
     */
    @Size(max = 255, message = "Logo 地址长度不能超过255个字符")
    @TableField(value = "logo")
    private String logo;

    @TableField(exist = false)
    private List<AiKnowledge> knowList;

    /**
     * 部门 ID 用于数据权限控制
     */
    @TableField(value = "dept_id")
    private Long deptId;

    @TableField("create_time")
    private Date createTime;

    @TableField("update_time")
    private Date updateTime;

    @TableField("create_by")
    private String createBy;

    @TableField("update_by")
    private String updateBy;
}
