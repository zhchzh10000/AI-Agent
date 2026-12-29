package com.wanji.know.model.rerank;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class Rerank {


    /**
     * 搜索词。
     */
    private String query;

    /**
     * 目前仅支持字符串列表。文档对象将在未来得到支持。
     * 最小数组长度：1
     */
    private List<String> documents;

    /**
     * 对重新排序者的指令，仅支持。 Qwen/Qwen3-Reranker-8B, Qwen/Qwen3-Reranker-4B,Qwen/Qwen3-Reranker-0.6B.
     */
    private String instruction;

    /**
     * 最相关的文件或索引数量。
     */
    private Integer topN;

    /**
     * 如果错误，则该响应不包含文档文本;如果属实，则包含输入文档文本。
     */
    private Boolean returnDocuments;

    /**
     * 文档内生成的最大区块数。
     * 长文档被划分为多个区块以便计算，
     * 只有 BAAI/bge-reranker-v2-m3, Pro/BAAI/bge-reranker-v2-m3, netease-youdao/bce-reranker-base_v1 支持该字段。
     */
    private Integer maxChunksPerDoc;

    /**
     * 当文档被分块时，相邻区块之间的令牌数量会重叠。
     * only BAAI/bge-reranker-v2-m3, Pro/BAAI/bge-reranker-v2-m3, netease-youdao/bce-reranker-base_v1 support this field.
     */
    private Integer overlapTokens;

}
