package com.wanji.know.dto.response;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 定时任务表单选项：可见智能体（含只读知识库提示）与已启用对话模型。
 *
 * <p>知识库仅用于展示，不参与任务提交；执行时按智能体当前绑定解析。</p>
 */
@Data
public class ScheduleOptionsResponse {

    private List<AgentOption> agents = new ArrayList<>();
    private List<ModelOption> models = new ArrayList<>();

    /** 调度工作开关与工作台开关同时开启 */
    private boolean workbenchEnabled;
    /** 当前登录用户是否可用工作模式（开关 + know:workbench:use） */
    private boolean canUseWorkbench;
    /** 当前用户启用的工作技能实例数，用于表单只读提示 */
    private int enabledWorkSkillCount;

    /** 通用智能体调度总开关 */
    private boolean generalScheduleEnabled;

    /** 通用智能体选项；开关关闭时为空 */
    private GeneralAgentOption generalAgent;

    /** 单用户未删除任务上限（wanji.schedule.max-tasks-per-user） */
    private int maxTotal;
    /** 单用户同时启用任务上限（wanji.schedule.max-enabled-per-user） */
    private int maxEnabled;
    /** 单用户同时启用工作模式任务上限（wanji.schedule.max-work-enabled-per-user） */
    private int maxWorkEnabled;

    @Data
    public static class GeneralAgentOption {
        private Long id;
        private String name;
        private String uniqueKey;
        private boolean enabled;
        /** 通用工作模式是否可用（通用开关 + 工作模式 + 工作台） */
        private boolean workAvailable;
        /** 当前用户是否可使用通用工作模式（含 know:general:work） */
        private boolean canUseGeneralWork;
        /** 当前用户可访问的二级知识库数量 */
        private int accessibleKbCount;
        /** 平台可访问库硬上限 */
        private Integer accessibleKbHardLimit;
        /** 知识库数量是否在上限内 */
        private boolean knowledgeScopeOk;
        /** 通用工作可用技能数（过滤 MCP 与 skill-crafter） */
        private int enabledWorkSkillCount;
    }

    @Data
    public static class AgentOption {
        private Long id;
        private String name;
        private String uniqueKey;
        private String stage;
        /** 只读展示：该智能体当前绑定的二级知识库 */
        private List<LibraryOption> libraries = new ArrayList<>();
    }

    @Data
    public static class LibraryOption {
        private Long id;
        private String name;
    }

    @Data
    public static class ModelOption {
        private Long id;
        private String name;
    }
}
