package com.wanji.know.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 处理失败文档 DTO：知识库卡片页「失败文档」弹窗列表，含所属二级目录与一级目录、部门，供定位与批量处理。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FailedDocumentDTO {
    /** 文档 id */
    private Long id;
    /** 文档标题 */
    private String title;
    /** 文档类型（docx/pdf/pptx/xlsx/...） */
    private String docType;
    /** 所属二级知识库 id（用于定位跳转） */
    private Long knowledgeId;
    /** 所属二级知识库名称 */
    private String knowledgeName;
    /** 一级知识库 id */
    private Long parentId;
    /** 一级知识库名称 */
    private String parentName;
    /** 归属部门名称 */
    private String deptName;
    /** 处理失败原因 */
    private String processError;
    /** 创建人昵称 */
    private String createByName;
    /** 更新时间（处理失败时间） */
    private Date updateTime;
}
