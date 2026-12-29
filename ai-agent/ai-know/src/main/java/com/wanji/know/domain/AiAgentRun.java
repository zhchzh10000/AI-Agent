package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

/**
 * 工作台运行审计。
 */
@Data
@TableName("ai_agent_run")
public class AiAgentRun implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String runId;

    private Long sessionId;

    private Long messageId;

    private String userKey;

    private Long agentId;

    private String modelName;

    private String status;

    private String phase;

    private Integer cancelRequested;

    private Integer toolCalls;

    private String contextUsageJson;

    private String errorCode;

    private String errorMessage;

    private Date startedAt;

    private Date finishedAt;

    private Long elapsedMs;

    private Date createTime;

    private Date updateTime;

    /** 会话标题（非数据库字段，审计列表展示） */
    @TableField(exist = false)
    private String sessionTitle;

    /** 智能体名称（非数据库字段，审计列表展示） */
    @TableField(exist = false)
    private String agentName;

    /** 运行步骤（非数据库字段，详情展示） */
    @TableField(exist = false)
    private List<AiAgentRunStep> steps;

    /** assistant 正文预览（非数据库字段，详情展示，已截断） */
    @TableField(exist = false)
    private String assistantContentPreview;
}
