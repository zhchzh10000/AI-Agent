package com.wanji.know.dto.skill;

/**
 * 与前端 create.vue 中 refFiles/scriptFiles 单条结构对齐。
 */
public class SkillFileItem {
    private String name;
    /** 虚拟包内路径，如 /references/xxx */
    private String path;
    /** 磁盘上相对 profile 的存储路径，可选 */
    private String serverPath;
    private String content;

    public SkillFileItem() {
    }

    public SkillFileItem(String name, String path, String serverPath, String content) {
        this.name = name;
        this.path = path;
        this.serverPath = serverPath;
        this.content = content;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getServerPath() {
        return serverPath;
    }

    public void setServerPath(String serverPath) {
        this.serverPath = serverPath;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}
