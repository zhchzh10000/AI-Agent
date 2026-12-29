package com.wanji.know.dto.workbench;

import lombok.Data;

import java.util.List;

/**
 * 管理端新增/修改 MCP 服务请求。
 */
@Data
public class McpServerUpsertRequest {

    private String name;

    private String displayName;

    private String description;

    /** streamable-http / sse */
    private String transport;

    private String url;

    private String authHeaderName;

    private String authHeaderValue;

    private List<String> toolsInclude;

    private Boolean enabled;
}
