package com.wanji.know.dto.workbench;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 用户侧 MCP 服务视图。
 */
@Value
@Builder
public class McpServerUserView {

    Long id;

    String name;

    String displayName;

    String description;

    String status;

    String lastError;

    Boolean enabled;

    List<McpToolView> tools;
}
