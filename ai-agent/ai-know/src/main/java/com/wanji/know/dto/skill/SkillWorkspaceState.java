package com.wanji.know.dto.skill;

import java.util.ArrayList;
import java.util.List;

/**
 * 技能创建阶段磁盘工作区与前端树同步的结构。
 */
public class SkillWorkspaceState {
    private String skillMd;
    private List<SkillFileItem> refFiles = new ArrayList<>();
    private List<SkillFileItem> scriptFiles = new ArrayList<>();
    /** 与 references、scripts 同级目录 assets/ 下的资源文件（图标、图片等） */
    private List<SkillFileItem> assetFiles = new ArrayList<>();

    /**
     * 解压 zip 或非标准目录结构时：相对工作区根的全部文件（递归，不含 SKILL.md，正文由 skillMd 字段承载）。
     * 为空且 refFiles / scriptFiles / assetFiles 有值时走「自定义创建」三目录树。
     */
    private List<SkillFileItem> workspaceFiles = new ArrayList<>();

    /** 工作区内目录虚拟路径（以 / 开头），用于展示空文件夹 */
    private List<String> workspaceFolders = new ArrayList<>();

    private String rootAbsPath;

    /**
     * 创建流程中的草稿技能 id（{@code ai_skill.status=pending}），用于会话 mock-stream。
     */
    private Long skillId;

    public String getSkillMd() {
        return skillMd;
    }

    public void setSkillMd(String skillMd) {
        this.skillMd = skillMd;
    }

    public List<SkillFileItem> getRefFiles() {
        return refFiles;
    }

    public void setRefFiles(List<SkillFileItem> refFiles) {
        this.refFiles = refFiles;
    }

    public List<SkillFileItem> getScriptFiles() {
        return scriptFiles;
    }

    public void setScriptFiles(List<SkillFileItem> scriptFiles) {
        this.scriptFiles = scriptFiles;
    }

    public List<SkillFileItem> getAssetFiles() {
        return assetFiles;
    }

    public void setAssetFiles(List<SkillFileItem> assetFiles) {
        this.assetFiles = assetFiles;
    }

    public List<SkillFileItem> getWorkspaceFiles() {
        return workspaceFiles;
    }

    public void setWorkspaceFiles(List<SkillFileItem> workspaceFiles) {
        this.workspaceFiles = workspaceFiles;
    }

    public List<String> getWorkspaceFolders() {
        return workspaceFolders;
    }

    public void setWorkspaceFolders(List<String> workspaceFolders) {
        this.workspaceFolders = workspaceFolders;
    }

    public String getRootAbsPath() {
        return rootAbsPath;
    }

    public void setRootAbsPath(String rootAbsPath) {
        this.rootAbsPath = rootAbsPath;
    }

    public Long getSkillId() {
        return skillId;
    }

    public void setSkillId(Long skillId) {
        this.skillId = skillId;
    }
}
