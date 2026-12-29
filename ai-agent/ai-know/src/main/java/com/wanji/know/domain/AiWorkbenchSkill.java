package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台技能目录 ai_workbench_skill
 */
@Data
@TableName("ai_workbench_skill")
public class AiWorkbenchSkill implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 技能目录名，全局唯一 */
    private String name;

    private String displayName;

    private String description;

    /** BUILTIN / IMPORTED / GENERATED / EXTERNAL */
    private String source;

    /** PUBLIC / PRIVATE */
    private String visibility;

    /** 原始所有者/创建者；内置与外部技能为空串；公开后仍保留 */
    private String ownerUserKey;

    /** 命名空间键：公开为空串，私有为 ownerUserKey；数据库生成列，应用不写入 */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String scopeKey;

    /** NONE / PENDING / APPROVED / REJECTED / OFFLINE */
    private String publishStatus;

    /** 最近一次公开时间 */
    private Date publishedAt;

    /** 最近一次审核通过/下架操作人 */
    private String publishedBy;

    /** 外部技能绝对目录，仅 EXTERNAL 使用 */
    private String externalPath;

    private String version;

    /** 依赖的 MCP 服务，逗号分隔 */
    private String requiresMcp;

    /** 是否产出文件：0 否 1 是 */
    private Integer producesFiles;

    /** active / disabled */
    private String status;

    @TableLogic(value = "0", delval = "1")
    private String delFlag;

    private String createBy;

    private Date createTime;

    private String updateBy;

    private Date updateTime;
}
