package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.wanji.common.annotation.Excel;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

/**
 * 外部渠道配置
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_external_channel")
public class AiExternalChannel extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @Excel(name = "渠道名称")
    @TableField("channel_name")
    private String channelName;

    @Excel(name = "渠道类型")
    @TableField("channel_type")
    private String channelType;

    /** 接入方式：im_bot 聊天框机器人，h5_app 应用跳转 H5 */
    @Excel(name = "接入方式")
    @TableField("access_mode")
    private String accessMode;

    @TableField("agent_id")
    private Long agentId;

    @Excel(name = "联网检索")
    @TableField("web_search_enabled")
    private String webSearchEnabled;

    @Excel(name = "状态")
    @TableField("status")
    private String status;

    @TableField("config")
    private String config;

    /** 当前持有飞书 WS 的实例标识（K8s Pod 名等） */
    @TableField("ws_holder")
    private String wsHolder;

    /** 飞书 WS 租约过期时间 */
    @TableField("ws_lease_until")
    private Date wsLeaseUntil;

    /** 备注（表字段 remark） */
    @JsonProperty("remark")
    @TableField("remark")
    private String channelRemark;

    @TableLogic(value = "0", delval = "2")
    @TableField("del_flag")
    private String delFlag;

    @TableField("create_time")
    private Date createTime;

    @TableField("update_time")
    private Date updateTime;

    @TableField("create_by")
    private String createBy;

    @TableField("update_by")
    private String updateBy;

    @TableField(exist = false)
    private String agentName;
}
