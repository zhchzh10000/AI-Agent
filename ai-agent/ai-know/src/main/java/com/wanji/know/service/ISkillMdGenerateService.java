package com.wanji.know.service;

import com.wanji.know.dto.skill.SkillPackageGenerateResult;

/**
 * 调用模型工厂默认 Chat 模型生成技能包草稿（SKILL.md，及按需生成的 scripts/references 等工作区文件）。
 */
public interface ISkillMdGenerateService {

    SkillPackageGenerateResult generateSkillPackage(String skillName, String displayName, String description, String tags);
}
