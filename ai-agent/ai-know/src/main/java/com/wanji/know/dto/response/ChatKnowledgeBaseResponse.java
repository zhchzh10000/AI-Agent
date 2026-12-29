package com.wanji.know.dto.response;

import com.wanji.know.domain.AiKnowledge;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 智能体聊天选择知识库时的响应，含父级目录名便于前端展示为「一级目录/二级目录」
 */
@Data
@NoArgsConstructor
@Schema(description = "智能体聊天知识库响应（含父级目录名）")
public class ChatKnowledgeBaseResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "主键 ID")
    private Long id;

    @Schema(description = "知识库名称")
    private String name;

    @Schema(description = "描述信息")
    private String description;

    @Schema(description = "父级（一级）目录名称，二级知识库时有值，一级知识库时为空")
    private String parentName;

    @Schema(description = "父节点 ID，一级知识库为空")
    private Long parentId;

    @Schema(description = "层级：1=一级，2=二级")
    private Integer level;

    public static ChatKnowledgeBaseResponse from(AiKnowledge k, String parentName) {
        ChatKnowledgeBaseResponse r = new ChatKnowledgeBaseResponse();
        r.setId(k.getId());
        r.setName(k.getName());
        r.setDescription(k.getDescription());
        r.setParentName(parentName);
        r.setParentId(k.getParentId());
        r.setLevel(k.getLevel());
        return r;
    }
}
