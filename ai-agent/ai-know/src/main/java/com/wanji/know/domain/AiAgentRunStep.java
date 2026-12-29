package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台运行步骤审计。
 */
@Data
@TableName("ai_agent_run_step")
public class AiAgentRunStep implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String runId;

    private Long sessionId;

    private Long messageId;

    private Integer seq;

    private String stepType;

    private String toolName;

    private String status;

    private String inputSummary;

    private String outputSummary;

    private String detailJson;

    private Date startedAt;

    private Date finishedAt;

    private Long elapsedMs;

    private Date createTime;
}
