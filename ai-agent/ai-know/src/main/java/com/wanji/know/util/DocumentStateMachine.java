package com.wanji.know.util;

import com.wanji.know.constant.DocumentStatus;

import java.util.Set;

// DocumentStateMachine.java
public class DocumentStateMachine {

    // 合法转换集合：Set<(from, to)>
    private static final Set<Transition> ALLOWED_TRANSITIONS = Set.of(
            // 解析完成 → 待审核 或 免审直接启用
            transition(DocumentStatus.PROCESSING, DocumentStatus.PENDING),
            transition(DocumentStatus.PROCESSING, DocumentStatus.ENABLED),
            transition(DocumentStatus.PROCESSING, DocumentStatus.FAILED),

            // 审核通过/驳回/撤回
            transition(DocumentStatus.PENDING, DocumentStatus.ENABLED),
            transition(DocumentStatus.PENDING, DocumentStatus.REJECTED),
            transition(DocumentStatus.PENDING, DocumentStatus.WITHDRAWN),
            // 重新提交
            transition(DocumentStatus.REJECTED, DocumentStatus.PENDING),
            transition(DocumentStatus.WITHDRAWN, DocumentStatus.PENDING),

            transition(DocumentStatus.ENABLED, DocumentStatus.DISABLED),
            transition(DocumentStatus.DISABLED, DocumentStatus.ENABLED),

            // 编辑申请、删除申请：enabled/disabled → pending（新文档审核流程）
            transition(DocumentStatus.ENABLED, DocumentStatus.PENDING),
            transition(DocumentStatus.DISABLED, DocumentStatus.PENDING),
            // 编辑/删除审核驳回：enabled → rejected（文档保持 enabled 时，审核驳回可将状态设为 rejected）
            transition(DocumentStatus.ENABLED, DocumentStatus.REJECTED),
            transition(DocumentStatus.DISABLED, DocumentStatus.REJECTED),

            // 重新处理：失败、可用、禁用 均可回到 PROCESSING 重跑解析（清 chunks+ES 后重试）
            transition(DocumentStatus.FAILED, DocumentStatus.PROCESSING),
            transition(DocumentStatus.ENABLED, DocumentStatus.PROCESSING),
            transition(DocumentStatus.DISABLED, DocumentStatus.PROCESSING),

            // 免审：重新上传/编辑后直接生效
            transition(DocumentStatus.REJECTED, DocumentStatus.ENABLED),
            transition(DocumentStatus.WITHDRAWN, DocumentStatus.ENABLED)
    );

    private static Transition transition(DocumentStatus from, DocumentStatus to) {
        return new Transition(from, to);
    }

    /**
     * 校验状态是否可以转换
     */
    public static boolean canTransition(DocumentStatus current, DocumentStatus target) {
        if (current == null) {
            // 新建文档：只允许设为 PROCESSING
            return DocumentStatus.PROCESSING.equals(target);
        }
        if (current.equals(target)) {
            return true; // 允许相同状态（幂等）
        }
        return ALLOWED_TRANSITIONS.contains(new Transition(current, target));
    }

    /**
     * 强制转换（带异常）
     */
    public static void requireTransition(DocumentStatus current, DocumentStatus target) {
        if (!canTransition(current, target)) {
            throw new IllegalStateException(
                    String.format("非法状态转换: %s -> %s",
                            current != null ? current.getStatus() : "null",
                            target.getStatus())
            );
        }
    }

    // 内部静态类表示一次转换
    private record Transition(DocumentStatus from, DocumentStatus to) {
    }
}
