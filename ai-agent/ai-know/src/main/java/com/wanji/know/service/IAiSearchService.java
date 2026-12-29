package com.wanji.know.service;

import com.wanji.know.chat.retrieval.RetrievalStageStats;
import com.wanji.know.chat.retrieval.StageEvent;
import com.wanji.know.domain.KbDocument;

import java.util.List;
import java.util.function.Consumer;


/**
 * 搜索服务，不能使用ElasticsearchTemplate，因为搜索不兼容
 *
 */
public interface IAiSearchService {

    List<KbDocument> search(List<String> indexNames, String question);

    /**
     * 带检索分段统计 sink 的重载：实现可在检索过程中写入 {@link RetrievalStageStats}
     * （ES 命中数、rerank 输入/保留数等），供上层 SSE 事件回显。默认忽略 sink，行为与 {@link #search(List, String)} 一致。
     */
    default List<KbDocument> search(List<String> indexNames, String question, RetrievalStageStats statsSink) {
        return search(indexNames, question, statsSink, null);
    }

    /**
     * 带分段统计 sink + 实时进度回调的重载：实现在 ES 命中后、rerank 前后通过 {@code progressSink}
     * emit {@link StageEvent}（kb_retrieved/kb_filtering/kb_filtered），由上层推入 SSE 流，
     * 边检索边给前端推进度。默认忽略 sink/progressSink，行为与 {@link #search(List, String)} 一致。
     */
    default List<KbDocument> search(List<String> indexNames, String question, RetrievalStageStats statsSink,
                                    Consumer<StageEvent> progressSink) {
        return search(indexNames, question, statsSink);
    }
}


