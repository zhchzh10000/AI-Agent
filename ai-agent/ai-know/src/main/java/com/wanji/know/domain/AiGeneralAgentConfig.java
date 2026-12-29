package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 通用智能体配置对象 ai_general_agent_config。
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_general_agent_config")
public class AiGeneralAgentConfig implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 通用智能体 ID，关联 ai_agent.id */
    @TableField(value = "agent_id")
    private Long agentId;

    /** 是否启用：0 停用，1 启用 */
    @TableField(value = "enabled")
    private Boolean enabled;

    /** 默认对话模型 ai_model.id */
    @TableField(value = "default_model_id")
    private Long defaultModelId;

    /** 追加系统提示词 */
    @TableField(value = "system_prompt")
    private String systemPrompt;

    /** 联网检索：0 关闭且不展示，1 开放并展示 */
    @TableField(value = "web_search_enabled")
    private Boolean webSearchEnabled;

    /** 联网检索默认状态：0 关，1 开 */
    @TableField(value = "web_search_default")
    private Boolean webSearchDefault;

    /** 是否包含共享给本部门的知识库：0 否，1 是 */
    @TableField(value = "include_shared")
    private Boolean includeShared;

    /** 单次最多选择知识库数 */
    @TableField(value = "max_kb_ids")
    private Integer maxKbIds;

    /** 是否开放工作模式：0 否，1 是 */
    @TableField(value = "work_mode_enabled")
    private Boolean workModeEnabled;

    /** 是否允许通用智能体定时任务：0 否，1 是 */
    @TableField(value = "schedule_enabled")
    private Boolean scheduleEnabled;

    /** 工作模式工具策略：REMOTE_SANDBOX/DISABLED */
    @TableField(value = "work_mode_tool_policy")
    private String workModeToolPolicy;

    /** 是否强制远程执行器（本期只允许 1） */
    @TableField(value = "work_mode_require_remote_executor")
    private Boolean workModeRequireRemoteExecutor;

    /** 单用户工作模式并发上限 */
    @TableField(value = "work_mode_max_concurrent_runs")
    private Integer workModeMaxConcurrentRuns;

    /** 工作模式全局并发上限 */
    @TableField(value = "work_mode_global_max_concurrent_runs")
    private Integer workModeGlobalMaxConcurrentRuns;

    /** 工作模式单会话磁盘配额（字节） */
    @TableField(value = "work_mode_max_session_disk_bytes")
    private Long workModeMaxSessionDiskBytes;

    /** 工作模式单用户磁盘配额（字节） */
    @TableField(value = "work_mode_max_user_disk_bytes")
    private Long workModeMaxUserDiskBytes;

    @TableField(value = "create_time")
    private Date createTime;

    @TableField(value = "update_time")
    private Date updateTime;

    @TableField(value = "update_by")
    private String updateBy;
}
