package com.wanji.know.dto.response;

import com.wanji.know.domain.AiKnowledge;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
@Schema(description = "知识库树响应")
public class TreeKnowledgeResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public TreeKnowledgeResponse(AiKnowledge aiKnowledge) {
        this.setId(aiKnowledge.getId());
        this.setParentId(aiKnowledge.getParentId());
        this.setName(aiKnowledge.getName());
        this.setDescription(aiKnowledge.getDescription());
        this.setLevel(aiKnowledge.getLevel());
        this.setDeptId(aiKnowledge.getDeptId());
        this.setShared(aiKnowledge.getShared());
        this.setDeptName(aiKnowledge.getDeptName());
    }


    /**
     * 主键 ID
     */
    @Schema(description = "主键 ID")
    private Long id;

    /**
     * 父节点ID，NULL表示一级知识库
     */
    @Schema(description = "父节点ID，NULL表示一级知识库")
    private Long parentId;

    /**
     * 知识库名称
     */
    @Schema(description = "知识库名称")
    private String name;


    /**
     * 描述信息
     */
    @Schema(description = "描述信息")
    private String description;

    /**
     * 层级：1=一级知识库，2=二级知识库
     */
    @Schema(description = "层级：1=一级知识库，2=二级知识库")
    private Integer level;

    /**
     * 所属部门ID，用于数据权限
     */
    @Schema(description = "所属部门ID，用于数据权限")
    private Long deptId;

    @Schema(description = "是否共享：0=否，1=是（仅level=2）")
    private Integer shared;

    @Schema(description = "归属部门名称")
    private String deptName;

    /**
     * 子节点
     */
    @Schema(description = "子节点")
    private List<TreeKnowledgeResponse> children;
}
