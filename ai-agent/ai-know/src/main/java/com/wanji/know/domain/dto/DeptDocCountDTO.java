package com.wanji.know.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 部门文档数统计 DTO：按部门聚合知识库下的可用文档数，供统计首页「按部门统计知识库文档」展示。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DeptDocCountDTO {
    /** 部门 id（ai_knowledge.dept_id） */
    private Long deptId;
    /** 部门名称（sys_dept.dept_name） */
    private String deptName;
    /** 该部门下所有知识库的可用文档数之和 */
    private Integer docCount;
}
