package com.wanji.know.chat.turn;

/**
 * 附件场景意图：决定附件正文与 KB 检索的预算/检索策略。
 * <p>
 * 由 {@link AttachmentIntentDetector} 识别（LLM 优先，规则回退），塞入 {@link ChatTurnPlan}，
 * 驱动 {@link com.wanji.know.chat.ChatTurnPipelineService} 的分流：
 * <ul>
 *   <li>{@link #PURE_ATTACHMENT} / {@link #IMAGE_EXTRACT}：强制跳过 KB 检索，附件独占预算。</li>
 *   <li>{@link #TEMPLATE_FILL}：走模板字段级 KB 检索 + 骨架注入专属链路。</li>
 *   <li>{@link #ATTACHMENT_KB_JOINT}：附件 + KB 双预算通道（默认）。</li>
 * </ul>
 */
public enum AttachmentIntent {
    /** 纯附件问答/总结：「附件内容有啥」「总结附件」——附件独占预算，跳过 KB */
    PURE_ATTACHMENT,
    /** 提取附件图片内容：跳过 KB，OCR 文本进 prompt */
    IMAGE_EXTRACT,
    /** 模板填表：按附件模板从知识库逐字段抽取填入 */
    TEMPLATE_FILL,
    /** 附件 + 知识库联合作答（默认） */
    ATTACHMENT_KB_JOINT
}
