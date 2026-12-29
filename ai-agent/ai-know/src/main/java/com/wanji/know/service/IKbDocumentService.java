package com.wanji.know.service;

import com.wanji.know.domain.KbDocument;

import java.util.List;
import java.util.Optional;

public interface IKbDocumentService {
    KbDocument saveDocument(Long kbId, KbDocument doc);

    /**
     * 批量写入 ES：按批向量化并以 bulk 索引；顺序与入参一致，成功后回写每条 {@link KbDocument#getId()}。
     * 不在此方法内 {@link #refreshIndex(Long)}，由调用方在整文档或整批结束后调用一次，避免重复 refresh。
     */
    void saveDocumentsBulk(Long kbId, List<KbDocument> documents);

    // ========== 查 ==========
    Optional<KbDocument> findById(Long kbId, String docId);

    List<KbDocument> findAll(Long kbId);

    // ========== 删 ==========
    void deleteById(Long kbId, String docId);

    void deleteByIds(Long kbId, List<String> docIds);

    void updateDocument(Long kbId, KbDocument doc);

    /**
     * 刷新指定知识库索引，使刚写入的文档立即可被检索（ES 默认约 1 秒后才可搜）
     */
    void refreshIndex(Long kbId);

    List<String> getTokens(List<String> indexNameList, String customAnalyzerName, String text);
}
