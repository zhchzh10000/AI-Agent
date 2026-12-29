package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 通用智能体配置更新请求。
 */
@Data
@Schema(description = "通用智能体配置更新请求")
public class GeneralAgentConfigRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "智能体名称")
    private String name;

    @Schema(description = "智能体描述")
    private String description;

    @Schema(description = "是否启用")
    private Boolean enabled;

    @Schema(description = "发布状态：open 已发布，close 未发布")
    private String status;

    @Schema(description = "默认对话模型 ai_model.id")
    private Long defaultModelId;

    @Schema(description = "追加系统提示词")
    private String systemPrompt;

    @Schema(description = "是否开放联网检索")
    private Boolean webSearchEnabled;

    @Schema(description = "联网检索默认状态")
    private Boolean webSearchDefault;

    @Schema(description = "是否包含共享给本部门的知识库")
    private Boolean includeShared;

    @Schema(description = "单次最多选择知识库数")
    private Integer maxKbIds;

    @Schema(description = "是否开放工作模式")
    private Boolean workModeEnabled;

    @Schema(description = "是否允许通用智能体定时任务")
    private Boolean scheduleEnabled;

    @Schema(description = "工作模式工具策略：REMOTE_SANDBOX/DISABLED")
    private String workModeToolPolicy;

    @Schema(description = "是否强制远程执行器（本期只允许 true）")
    private Boolean workModeRequireRemoteExecutor;

    @Schema(description = "工作模式单用户并发上限")
    private Integer workModeMaxConcurrentRuns;

    @Schema(description = "工作模式全局并发上限")
    private Integer workModeGlobalMaxConcurrentRuns;

    @Schema(description = "工作模式单会话磁盘配额（字节）")
    private Long workModeMaxSessionDiskBytes;

    @Schema(description = "工作模式单用户磁盘配额（字节）")
    private Long workModeMaxUserDiskBytes;
}
