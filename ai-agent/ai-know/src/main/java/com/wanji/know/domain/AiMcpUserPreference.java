package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台 MCP 用户偏好。
 */
@Data
@TableName("ai_mcp_user_preference")
public class AiMcpUserPreference implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String userKey;

    private Long serverId;

    /** 0 停用 1 启用 */
    private Integer enabled;

    /** 用户禁用的工具名，逗号分隔 */
    private String disabledTools;

    private Date createTime;

    private Date updateTime;
}
