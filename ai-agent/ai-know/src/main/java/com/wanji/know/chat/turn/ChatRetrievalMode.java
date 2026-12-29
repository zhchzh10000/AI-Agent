package com.wanji.know.chat.turn;

/**
 * 知识库检索档位（保守自适应 RAG）。
 */
public enum ChatRetrievalMode {
    /** 全库 Hybrid 检索（单路 ES）+ Working Set 合并 */
    FULL
}
