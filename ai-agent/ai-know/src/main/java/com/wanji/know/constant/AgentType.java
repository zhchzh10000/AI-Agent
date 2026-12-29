package com.wanji.know.constant;

/**
 * 智能体类型常量。
 *
 * <p>普通智能体按 know_ids 固定绑定知识库；通用智能体按用户权限动态解析知识库。</p>
 */
public final class AgentType {

    /** 普通智能体 */
    public static final String NORMAL = "NORMAL";

    /** 通用智能体 */
    public static final String GENERAL = "GENERAL";

    private AgentType() {
    }
}
