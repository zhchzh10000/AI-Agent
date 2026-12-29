package com.wanji.know.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 智能体通用编辑请求（白名单 DTO）。
 *
 * <p>只允许修改业务字段；agent_type 等敏感字段不在本 DTO 中，避免通用编辑接口被用于提权。</p>
 */
@Data
public class AiAgentUpdateRequest {

    @NotNull(message = "智能体 id 不能为空")
    private Long id;

    @Size(max = 50, message = "智能体名称长度不能超过50个字符")
    private String name;

    /** 绑定的二级知识库 ID，逗号分隔 */
    private String knowIds;

    private String uniqueKey;

    private String url;

    /** 发布状态：open/close */
    private String status;

    /** 运营阶段：trial/official */
    private String stage;

    @Size(max = 100, message = "描述长度不能超过100个字符")
    private String description;

    /** 智能体 Logo 相对路径；传空串表示恢复默认图标 */
    @Size(max = 255, message = "Logo 地址长度不能超过255个字符")
    private String logo;

    private Long deptId;

    private Boolean kbVisible;

    private Boolean kbDefaultEnabled;

    private Boolean taskModeEnabled;

    @Size(max = 32, message = "发布页按钮名称长度不能超过32个字符")
    private String publishButtonText;

    @Size(max = 500, message = "发布页按钮跳转地址长度不能超过500个字符")
    private String publishButtonUrl;

    private Boolean publishButtonVisible;
}
