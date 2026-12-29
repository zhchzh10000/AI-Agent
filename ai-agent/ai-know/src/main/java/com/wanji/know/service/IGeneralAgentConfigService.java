package com.wanji.know.service;

import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.dto.general.GeneralAgentConfigSnapshot;
import com.wanji.know.dto.request.GeneralAgentConfigRequest;

/**
 * 通用智能体配置服务。
 */
public interface IGeneralAgentConfigService {

    /** 获取内置通用智能体，记录缺失或类型不符时失败关闭 */
    AiAgent getGeneralAgent();

    /** 获取通用智能体配置，缺失时失败关闭 */
    AiGeneralAgentConfig getConfig();

    /** Web/API 总开关：仅 config.enabled */
    boolean isEnabled();

    /** 公开发布/API 可用：enabled=1 且 agent.status=open */
    boolean isApiAvailable();

    /** 工作模式是否开放：enabled=1 且 work_mode_enabled=1 */
    boolean isWorkModeEnabled();

    /** 通用智能体定时任务是否开放：enabled + 工作模式 + schedule_enabled */
    boolean isScheduleEnabled();

    /** 平台可访问库硬上限，默认 200，仅保护 null=全部 */
    int getAccessibleKbHardLimit();

    /** 创建会话时取最新配置快照 */
    GeneralAgentConfigSnapshot createSnapshot();

    /** 读取会话配置快照；无快照时回退当前配置 */
    GeneralAgentConfigSnapshot getSnapshot(Long sessionId);

    /** 更新配置与智能体展示字段，同一事务内完成 */
    void updateConfig(GeneralAgentConfigRequest request);
}
