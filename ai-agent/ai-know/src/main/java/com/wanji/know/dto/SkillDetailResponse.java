package com.wanji.know.dto;

import com.wanji.know.domain.AiSkill;
import com.wanji.know.domain.AiSkillFile;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.List;

@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class SkillDetailResponse extends AiSkill {
    private List<AiSkillFile> files;
    /**
     * 当前用户是否可编辑元数据/文件
     */
    private Boolean editable;

    /**
     * 当前用户是否可发布/对外发布/下线（所有者即可，公开技能也允许）
     */
    private Boolean canManagePublish;
}
