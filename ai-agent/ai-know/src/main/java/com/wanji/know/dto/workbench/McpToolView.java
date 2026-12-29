package com.wanji.know.dto.workbench;

import lombok.Builder;
import lombok.Value;

/**
 * MCP 工具视图。
 */
@Value
@Builder
public class McpToolView {

    String name;

    String prefixedName;

    String description;

    Boolean enabled;
}
