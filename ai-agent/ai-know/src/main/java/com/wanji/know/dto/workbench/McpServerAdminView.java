package com.wanji.know.dto.workbench;

import lombok.Builder;
import lombok.Value;

import java.util.Date;
import java.util.List;

/**
 * 管理端 MCP 服务视图。
 */
@Value
@Builder
public class McpServerAdminView {

    Long id;

    String name;

    String displayName;

    String description;

    String transport;

    String url;

    String authHeaderName;

    String authHeaderMasked;

    List<String> toolsInclude;

    Boolean enabled;

    Boolean userEnabled;

    String status;

    String lastError;

    List<McpToolView> tools;

    Date updateTime;
}
