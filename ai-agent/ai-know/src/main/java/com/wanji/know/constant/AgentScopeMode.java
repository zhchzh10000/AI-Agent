package com.wanji.know.constant;

/**
 * 知识库范围模式常量。
 *
 * <p>FIXED 使用 AgentKnowledgeIdResolver 按 know_ids 解析；DYNAMIC 使用
 * AccessibleKnowledgeResolver 按当前用户权限解析。</p>
 */
public final class AgentScopeMode {

    /** 固定绑定 */
    public static final String FIXED = "FIXED";

    /** 动态解析 */
    public static final String DYNAMIC = "DYNAMIC";

    private AgentScopeMode() {
    }
}
