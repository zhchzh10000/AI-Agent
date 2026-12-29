package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.*;
import com.wanji.common.core.domain.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 知识库节点表
 */
@EqualsAndHashCode(callSuper = false)
@Schema(description = "AI 知识库节点表")
@Data
@AllArgsConstructor
@NoArgsConstructor
@Accessors(chain = true)
@TableName(value = "ai_knowledge")
public class AiKnowledge extends BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键 ID
     */
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    @Schema(description = "主键 ID")
    private Long id;

    /**
     * 父节点ID，NULL表示一级知识库
     */
    @TableField(value = "parent_id")
    @Schema(description = "父节点ID，NULL表示一级知识库")
    private Long parentId;

    /**
     * 知识库名称
     */
    @TableField(value = "`name`")
    @Schema(description = "知识库名称")
    private String name;

    /**
     * 描述信息
     */
    @TableField(value = "description")
    @Schema(description = "描述信息")
    private String description;

    /**
     * 层级：1=一级知识库，2=二级知识库
     */
    @TableField(value = "`level`")
    @Schema(description = "层级：1=一级知识库，2=二级知识库")
    private Integer level;

    /**
     * 所属部门ID，用于数据权限
     */
    @TableField(value = "dept_id")
    @Schema(description = "所属部门ID，用于数据权限")
    private Long deptId;

    /**
     * 是否共享：0=否，1=是（仅 level=2 有效，共享后其他部门只读可见）
     */
    @TableField(value = "shared")
    @Schema(description = "是否共享：0=否，1=是（仅level=2）")
    private Integer shared;

    /**
     * 逻辑删除字段：deleted_at（时间戳，单位：毫秒）
     * - 未删除：0
     * - 已删除：当前时间戳（如 UNIX_TIMESTAMP() * 1000）
     */
    @TableLogic(
            value = "0",
            delval = "UNIX_TIMESTAMP(NOW(3)) * 1000"
    )
    @TableField(value = "deleted")
    @Schema(description = "逻辑删除标志：0=未删除，1=已删除")
    private Long deleted;

    /**
     * 可用文档数（仅用于列表展示，非数据库字段）
     */
    @TableField(exist = false)
    @Schema(description = "可用文档数（status=enabled）")
    private Integer docCount;

    /**
     * 归属部门名称（列表展示，非数据库字段）
     */
    @TableField(exist = false)
    @Schema(description = "归属部门名称")
    private String deptName;

    /**
     * 共享文档总数（共享 Tab 卡片展示，仅统计已共享二级目录下的可用文档）
     */
    @TableField(exist = false)
    @Schema(description = "共享文档总数")
    private Integer sharedDocCount;

    /**
     * 创建人昵称（列表展示用，非数据库字段；由 service 按 createBy 批量回填）
     */
    @TableField(exist = false)
    @Schema(description = "创建人昵称")
    private String createByName;
}