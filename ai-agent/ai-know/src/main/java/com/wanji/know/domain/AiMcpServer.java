package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台 MCP 服务配置。
 */
@Data
@TableName("ai_mcp_server")
public class AiMcpServer implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String name;

    private String displayName;

    private String description;

    /** streamable-http / sse */
    private String transport;

    private String url;

    private String authHeaderName;

    private String authHeaderValue;

    /** 逗号分隔；空表示全部工具 */
    private String toolsInclude;

    private Integer enabled;

    @TableLogic(value = "0", delval = "1")
    private String delFlag;

    private String createBy;

    private Date createTime;

    private String updateBy;

    private Date updateTime;
}
