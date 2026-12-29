package com.wanji.know.agent.workbench;

import com.wanji.common.exception.ServiceException;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Path;
import java.util.List;

/**
 * 工作台 skill-crafter 的保存工具。
 *
 * <p>每个工作台请求创建一个实例，闭包捕获 userKey 与当前会话目录。</p>
 */
public class WorkbenchSkillCrafterTools {

    private final String userKey;

    private final Path sessionDir;

    private final WorkbenchSkillService skillService;

    public WorkbenchSkillCrafterTools(String userKey, Path sessionDir, WorkbenchSkillService skillService) {
        this.userKey = userKey;
        this.sessionDir = sessionDir;
        this.skillService = skillService;
    }

    @Tool(description = "把当前会话中总结出的流程保存为新技能。仅在用户确认草案后调用。"
        + "name 为技能名（小写字母/数字/连字符），description 决定技能触发命中率，"
        + "content 为 SKILL.md 正文（Markdown，不含 frontmatter），"
        + "files 为随技能保存的会话目录内文件相对路径列表，requiresMcp 为依赖的 MCP 服务 id 列表。")
    public String saveGeneratedSkill(
            @ToolParam(description = "技能名：小写字母、数字、连字符，1-64 字符，如 csv-clean-summary") String name,
            @ToolParam(description = "技能描述：做什么、什么时候用，1-1024 字符") String description,
            @ToolParam(description = "SKILL.md 正文（Markdown，不含 frontmatter 部分）") String content,
            @ToolParam(description = "随技能保存的会话目录内文件相对路径列表，如 [\"process.py\"]，无则传空列表",
                required = false) List<String> files,
            @ToolParam(description = "流程依赖的 MCP 服务 id 列表，如 [\"kb\"]，未用到则传空列表",
                required = false) List<String> requiresMcp) {
        try {
            Long instanceId = skillService.saveGeneratedSkill(userKey, sessionDir, name, description, content,
                files, requiresMcp);
            return "技能已保存并启用：" + name + "（实例 ID: " + instanceId + "）";
        } catch (ServiceException e) {
            return "保存失败：" + e.getMessage();
        } catch (Exception e) {
            return "保存失败：" + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }
}
