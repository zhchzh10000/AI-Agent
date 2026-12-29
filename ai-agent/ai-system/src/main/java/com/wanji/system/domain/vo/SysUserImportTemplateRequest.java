package com.wanji.system.domain.vo;

import lombok.Data;

/**
 * 下载用户导入模板时的批次配置（部门、岗位、角色）。
 */
@Data
public class SysUserImportTemplateRequest {

    private Long deptId;

    private Long[] postIds;

    private Long[] roleIds;
}
