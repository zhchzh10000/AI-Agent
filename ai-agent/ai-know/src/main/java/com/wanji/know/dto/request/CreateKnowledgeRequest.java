package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "创建知识请求")
public class CreateKnowledgeRequest {


    /**
     * 父节点 ID 一级传 null，二级传一级ID
     */
    @Schema(description = "父节点 ID")
    private Long parentId;

    @NotBlank(message = "名称不能为空")
    @Size(max = 100, message = "名称长度不能超过100")
    @Schema(description = "名称")
    private String name;

    @Size(max = 500, message = "描述长度不能超过500")
    @Schema(description = "描述")
    private String description;

    @NotNull(message = "所属部门 ID不能为空")
    @Schema(description = "所属部门 ID")
    private Long deptId;
}
