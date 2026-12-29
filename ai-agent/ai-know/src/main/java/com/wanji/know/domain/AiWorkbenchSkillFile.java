package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 工作台技能包文件 ai_workbench_skill_file
 */
@Data
@TableName("ai_workbench_skill_file")
public class AiWorkbenchSkillFile implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long skillId;

    /** 虚拟路径，如 /SKILL.md、/references/a.md */
    private String filePath;

    /** 文本文件内容，如 SKILL.md、脚本、参考文档 */
    private String fileContent;

    /** 二进制文件内容，如 docx 模板；文本文件为 null */
    private byte[] fileData;
}
