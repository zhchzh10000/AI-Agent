package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台产物索引 ai_agent_artifact
 */
@Data
@TableName("ai_agent_artifact")
public class AiAgentArtifact implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String runKey;

    private Long sessionId;

    private Long messageId;

    private String name;

    /** 相对会话工作区的路径 */
    private String relPath;

    private String mime;

    private Long size;

    /** created / overwritten / edited */
    private String action;

    private Date createTime;
}
