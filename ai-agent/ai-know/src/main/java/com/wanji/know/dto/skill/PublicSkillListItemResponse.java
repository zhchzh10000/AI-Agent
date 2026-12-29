package com.wanji.know.dto.skill;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 公开端技能列表条目：仅暴露展示所需字段，供 agentChat 公开页选择已发布技能。
 */
@Data
@Schema(description = "已发布技能列表条目")
public class PublicSkillListItemResponse {

    @Schema(description = "发布 key（公开页技能选择主键）")
    private String publishKey;

    @Schema(description = "技能目录主键")
    private Long skillId;

    @Schema(description = "展示名")
    private String displayName;

    @Schema(description = "英文名")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "图标地址")
    private String iconUrl;
}
