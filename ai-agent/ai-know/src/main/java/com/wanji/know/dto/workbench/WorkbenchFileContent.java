package com.wanji.know.dto.workbench;

import lombok.Data;

/**
 * 单个文件内容读取结果。
 */
@Data
public class WorkbenchFileContent {

    private String path;

    private String content;

    private String sha256;

    private Boolean binary;

    private Boolean truncated;
}
