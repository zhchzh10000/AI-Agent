package com.wanji.know.dto.skill;

/**
 * 技能包内文件的虚拟路径（以 / 开头）与内容，与详情接口中 AiSkillFile 字段对齐。
 * <p>
 * {@code content == null} 在 {@code replaceAllWorkspaceFiles} 中表示不在请求中携带正文；配合「完成创建」时的
 * {@code preserveNonSkillOnEmptyBody=true}，可与「空串」一样从清空前工作区快照恢复磁盘字节（zip / 二进制）。
 * {@code content} 非 null 时按 UTF-8 文本写入（可为空字符串；详情页保存时非 SKILL 路径的空串表示清空该文件）。
 */
public class SkillFilePayload {
    private String path;
    private String content;

    public SkillFilePayload() {
    }

    public SkillFilePayload(String path, String content) {
        this.path = path;
        this.content = content;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}
