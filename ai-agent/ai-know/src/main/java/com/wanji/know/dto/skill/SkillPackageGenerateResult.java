package com.wanji.know.dto.skill;

import java.util.ArrayList;
import java.util.List;

/**
 * 一键生成技能包草稿：主文档 SKILL.md，及按需生成的 scripts/references/assets 等工作区文件。
 */
public class SkillPackageGenerateResult {

    private String skillMd;
    private List<SkillFileItem> relatedFiles = new ArrayList<>();

    public String getSkillMd() {
        return skillMd;
    }

    public void setSkillMd(String skillMd) {
        this.skillMd = skillMd;
    }

    public List<SkillFileItem> getRelatedFiles() {
        return relatedFiles;
    }

    public void setRelatedFiles(List<SkillFileItem> relatedFiles) {
        this.relatedFiles = relatedFiles != null ? relatedFiles : new ArrayList<>();
    }
}
