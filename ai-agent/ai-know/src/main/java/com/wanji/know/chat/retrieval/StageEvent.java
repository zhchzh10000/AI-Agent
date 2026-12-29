package com.wanji.know.chat.retrieval;

import java.util.Collections;
import java.util.Map;

/**
 * 检索过程单条进度事件：step 标识阶段，label 供前端直接展示，data 携带计数（esHits/rerankKept 等）。
 * <p>
 * 由 {@code AiSearchHybridServiceImpl.doSearch} 在各段边界（ES 命中、rerank 开始/完成）emit 进
 * {@code Sinks.Many} 进度通道，经 {@link ChatPipelineResult} 透传到 SSE flux，边检索边推给前端，
 * 填补「知识库搜索中 → 检索完成」之间的静默黑洞。
 * <p>
 * 不可变，线程安全（检索线程构造、flux 订阅线程消费）。
 */
public final class StageEvent {

    private final String step;
    private final String label;
    private final Map<String, Object> data;

    public StageEvent(String step, String label, Map<String, Object> data) {
        this.step = step;
        this.label = label;
        this.data = data == null ? Collections.emptyMap() : Collections.unmodifiableMap(data);
    }

    public static StageEvent of(String step, String label) {
        return new StageEvent(step, label, null);
    }

    public static StageEvent of(String step, String label, Map<String, Object> data) {
        return new StageEvent(step, label, data);
    }

    public String getStep() {
        return step;
    }

    public String getLabel() {
        return label;
    }

    public Map<String, Object> getData() {
        return data;
    }
}
