package com.wanji.know.dto.workbench;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

/**
 * 工作台产物视图。
 */
@Value
@Builder
public class WorkbenchArtifactView {

    Long id;

    Long messageId;

    String name;

    String accessUrl;

    String type;

    Long size;

    String action;

    Date createTime;
}
