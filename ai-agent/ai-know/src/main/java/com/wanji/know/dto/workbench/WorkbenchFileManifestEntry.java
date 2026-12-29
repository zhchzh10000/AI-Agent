package com.wanji.know.dto.workbench;

import lombok.Data;

/**
 * 审核快照中的单文件条目。
 */
@Data
public class WorkbenchFileManifestEntry {

    private String path;

    private Long size;

    private String sha256;

    private Boolean binary;

    private String mime;
}
