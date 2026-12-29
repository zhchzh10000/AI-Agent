package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.annotation.Excel;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

/**
 * AI 模型管理对象 ai_model
 *
 * @author wanji
 * @date 2026-02-11
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_model")
public class AiModel extends BaseEntity {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 模型名称 */
    @Excel(name = "模型名称")
    @TableField("model_name")
    private String modelName;

    /** 模型API地址 */
    @Excel(name = "模型API地址")
    @TableField("model_url")
    private String modelUrl;

    /** API密钥 */
    @Excel(name = "API密钥")
    @TableField("api_key")
    private String apiKey;

    /** 模型描述 */
    @Excel(name = "模型描述")
    @TableField("model_desc")
    private String modelDesc;

    /** 服务商标识(openai/ollama等) */
    @Excel(name = "服务商")
    @TableField("provider_name")
    private String providerName;

    /** 模型类型(embedding/chat) */
    @Excel(name = "模型类型")
    @TableField("model_type")
    private String modelType;

    /** 对话模型是否支持多模态图片输入（0否 1是） */
    @TableField("is_multimodal")
    private Boolean multimodal;

    /** 状态(0关闭 1开启) */
    @Excel(name = "状态", readConverterExp = "0=关闭,1=开启")
    @TableField("status")
    private String status;

    /** 额外配置JSON */
    @TableField("config")
    private String config;

    /** 创建时间 */
    @TableField("create_time")
    private Date createTime;

    /** 更新时间 */
    @TableField("update_time")
    private Date updateTime;

    /** 创建人 */
    @TableField("create_by")
    private String createBy;

    /** 更新人 */
    @TableField("update_by")
    private String updateBy;

    /** 删除标志(0存在 2删除) */
    @TableLogic(value = "0", delval = "2")
    @TableField("del_flag")
    private String delFlag;
}
