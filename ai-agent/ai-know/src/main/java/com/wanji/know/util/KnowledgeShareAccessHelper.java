package com.wanji.know.util;

import com.wanji.know.domain.AiKnowledge;

import java.util.Collection;

/**
 * 知识库共享访问判定：本部门自有库始终可访问；
 * 他部门库需 shared=1，且（无部门范围=全部其他部门，或当前部门在范围内）。
 */
public final class KnowledgeShareAccessHelper {

    private KnowledgeShareAccessHelper() {
    }

    public static boolean isSharedEnabled(AiKnowledge knowledge) {
        return knowledge != null && Integer.valueOf(1).equals(knowledge.getShared());
    }

    /**
     * @param scopedDeptIds 共享部门范围；null/空 表示全部其他部门
     */
    public static boolean isSharedToDept(AiKnowledge knowledge, Long userDeptId, Collection<Long> scopedDeptIds) {
        if (!isSharedEnabled(knowledge)) {
            return false;
        }
        if (scopedDeptIds == null || scopedDeptIds.isEmpty()) {
            return true;
        }
        return userDeptId != null && scopedDeptIds.contains(userDeptId);
    }

    /** 智能体检索：本部门绑定库或他部门已共享二级库（且在范围内） */
    public static boolean isRetrievable(AiKnowledge knowledge, Long ownerDeptId, Collection<Long> scopedDeptIds) {
        if (knowledge == null) {
            return false;
        }
        if (ownerDeptId != null && ownerDeptId.equals(knowledge.getDeptId())) {
            return true;
        }
        return Integer.valueOf(2).equals(knowledge.getLevel())
                && isSharedToDept(knowledge, ownerDeptId, scopedDeptIds);
    }

    /** 兼容旧调用：视为无范围限制（全部共享） */
    public static boolean isRetrievable(AiKnowledge knowledge, Long ownerDeptId) {
        return isRetrievable(knowledge, ownerDeptId, null);
    }

    /**
     * 智能体 ES 检索准入：库须在绑定/勾选范围内；他部门库还须 {@link #isRetrievable}（shared 实时生效，取消共享立刻失效）。
     */
    public static boolean allowsAgentRetrieval(
            AiKnowledge knowledge,
            Long agentDeptId,
            Collection<Long> scopedDeptIds,
            boolean inSelectionScope) {
        if (!inSelectionScope || knowledge == null) {
            return false;
        }
        return isRetrievable(knowledge, agentDeptId, scopedDeptIds);
    }

    /** 文档管理只读：本部门库或他部门已共享且在范围内 */
    public static boolean isReadableByDept(AiKnowledge knowledge, Long userDeptId, Collection<Long> scopedDeptIds) {
        if (knowledge == null) {
            return false;
        }
        if (userDeptId != null && userDeptId.equals(knowledge.getDeptId())) {
            return true;
        }
        return isSharedToDept(knowledge, userDeptId, scopedDeptIds);
    }

    /** 兼容旧调用：视为无范围限制（全部共享） */
    public static boolean isReadableByDept(AiKnowledge knowledge, Long userDeptId) {
        return isReadableByDept(knowledge, userDeptId, null);
    }
}
