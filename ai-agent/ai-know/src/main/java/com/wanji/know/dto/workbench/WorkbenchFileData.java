package com.wanji.know.dto.workbench;

import lombok.Data;

/**
 * 单个文件下载数据。
 */
@Data
public class WorkbenchFileData {

    private String path;

    private String mime;

    private byte[] bytes;
}
