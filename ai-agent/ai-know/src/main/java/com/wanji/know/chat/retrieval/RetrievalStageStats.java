package com.wanji.know.chat.retrieval;

/**
 * 检索分段统计的载体：供 {@code AiSearchHybridServiceImpl.search} 在执行过程中
 * 写入中间计数（ES 命中数、rerank 输入/保留数、是否短路），由上层经 {@link ChatPipelineResult}
 * 透传到 SSE {@code retrieval_done} 事件，回显「检索 N 条 → 筛出 M 条」。
 * <p>
 * 这是 2.9 进度回显的「低风险子集」：不改动流式架构，仅在检索完成后把已有计数塞进 retrieval_done 事件。
 * 真正的「检索进行中」实时进度事件（kb_retrieved/kb_filtering）需在阶段 1 原生 SSE 重写后，把
 * 同步 search 改为可边跑边 emit 才能实现。
 * <p>
 * 线程模型：实例由 {@code ChatKnowledgeSearchService} 持有，search 在异步检索线程写入，
 * pipeline 在 join 完成后读取——此时检索已结束，写读存在 happens-before（CompletableFuture.get/join
 * 保证可见性），无需额外同步。每轮检索开始前 reset。
 */
public final class RetrievalStageStats {

    private volatile int esHits;
    private volatile int rerankIn;
    private volatile int rerankKept;
    private volatile boolean rerankUsed;
    private volatile boolean shortCircuited;

    /** 检索开始前重置，确保不读到上一轮残留。 */
    public void reset() {
        esHits = 0;
        rerankIn = 0;
        rerankKept = 0;
        rerankUsed = false;
        shortCircuited = false;
    }

    public void setEsHits(int esHits) {
        this.esHits = esHits;
    }

    public void setRerank(int in, int kept, boolean used) {
        this.rerankIn = in;
        this.rerankKept = kept;
        this.rerankUsed = used;
    }

    public void setShortCircuited(boolean shortCircuited) {
        this.shortCircuited = shortCircuited;
    }

    public int getEsHits() {
        return esHits;
    }

    public int getRerankIn() {
        return rerankIn;
    }

    public int getRerankKept() {
        return rerankKept;
    }

    public boolean isRerankUsed() {
        return rerankUsed;
    }

    public boolean isShortCircuited() {
        return shortCircuited;
    }
}
