package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch.indices.AnalyzeRequest;
import co.elastic.clients.elasticsearch.indices.AnalyzeResponse;
import co.elastic.clients.elasticsearch.indices.RefreshRequest;
import co.elastic.clients.elasticsearch.indices.analyze.AnalyzeToken;
import com.wanji.common.exception.base.BaseException;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.exception.EmbedException;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IKbDocumentService;
import com.wanji.know.util.EmbedUtil;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchTemplate;
import org.springframework.data.elasticsearch.client.elc.NativeQueryBuilder;
import org.springframework.data.elasticsearch.core.IndexedObjectInformation;
import org.springframework.data.elasticsearch.core.RefreshPolicy;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;
import org.springframework.data.elasticsearch.core.query.BulkOptions;
import org.springframework.data.elasticsearch.core.query.DeleteQuery;
import org.springframework.data.elasticsearch.core.query.IndexQuery;
import org.springframework.data.elasticsearch.core.query.IndexQueryBuilder;
import org.springframework.data.elasticsearch.core.query.types.ConflictsType;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;


@Primary
@Service
@RequiredArgsConstructor
@Slf4j
public class KbDocumentServiceImpl implements IKbDocumentService {

    private final ElasticsearchTemplate elasticsearchTemplate;
    private final ElasticsearchClient client;
    private final ModelManager modelManager;

    @Value("${ai.kb.es.bulk-size:50}")
    private int kbEsBulkSize;

    @Value("${ai.kb.es.embed-batch-size:50}")
    private int kbEsEmbedBatchSize;

    // ========== 增 ==========

    /**
     * 保存文档到指定知识库
     *
     * @param kbId 知识库ID，用于确定文档存储的索引
     * @param doc  要保存的文档对象
     * @return 保存成功后的文档 ID
     */
    @Override
    @Valid
    public KbDocument saveDocument(@NotNull(message = "知识库 ID不能为空") Long kbId, KbDocument doc) {
        if (kbId == null) {
            log.error("保存文档失败：知识库ID为null");
            throw new IllegalArgumentException("知识库 ID不能为空");
        }
        if (doc == null) {
            log.error("保存文档失败：待保存文档为null，知识库ID：{}", kbId);
            throw new IllegalArgumentException("待保存文档不能为空");
        }
        // 根据知识库 ID生成索引别名
        String alias = kbId.toString();
        IndexCoordinates indexCoordinates = IndexCoordinates.of(alias);

        // 处理文档内容，清除特殊符号（content 已在调用方拼接标题，格式为 "标题：xxx\nchunk内容"）
        String content = EmbedUtil.clean(doc.getContent());
        if (StrUtil.isBlank(content)) {
            throw new IllegalArgumentException("文档内容不能为空");
        }

        try {
            float[] embed = modelManager.getEmbeddingModel().embed(content);
            doc.setEmbedding(embed);
        } catch (Exception e) {
            log.error("获取嵌入向量失败：{},内容：{}", e.getMessage(), content);
            throw new EmbedException("调用嵌入式模型向量化失败", content, e);
        }

        try {
            // 将文档保存到 Elasticsearch指定索引
            KbDocument document = elasticsearchTemplate.save(doc, indexCoordinates);
            doc.setId(document.getId());
            log.debug("文档已保存至知识库 [{}], ID: {}", kbId, doc.getId());
            return document;
        } catch (Exception e) {
            log.error("保存文档失败，知识库ID：{}，文档内容：{}", kbId, doc, e);
            throw new BaseException("文档保存至 Elasticsearch失败");
        }
    }

    @Override
    public void saveDocumentsBulk(Long kbId, List<KbDocument> documents) {
        if (kbId == null) {
            throw new IllegalArgumentException("知识库 ID不能为空");
        }
        if (CollUtil.isEmpty(documents)) {
            return;
        }
        int bulkSize = Math.max(1, kbEsBulkSize);
        int embedBatch = Math.max(1, kbEsEmbedBatchSize);
        IndexCoordinates indexCoordinates = IndexCoordinates.of(kbId.toString());
        BulkOptions bulkOptions = BulkOptions.builder().withRefreshPolicy(RefreshPolicy.NONE).build();

        for (int start = 0; start < documents.size(); start += bulkSize) {
            int end = Math.min(start + bulkSize, documents.size());
            List<KbDocument> slice = documents.subList(start, end);
            List<String> cleaned = new ArrayList<>(slice.size());
            for (KbDocument doc : slice) {
                if (doc == null) {
                    throw new IllegalArgumentException("批量保存存在 null 文档");
                }
                String content = EmbedUtil.clean(doc.getContent());
                if (StrUtil.isBlank(content)) {
                    throw new IllegalArgumentException("文档内容不能为空");
                }
                cleaned.add(content);
            }

            List<float[]> embeddings = new ArrayList<>(cleaned.size());
            for (int e0 = 0; e0 < cleaned.size(); e0 += embedBatch) {
                int e1 = Math.min(e0 + embedBatch, cleaned.size());
                List<String> textBatch = new ArrayList<>(cleaned.subList(e0, e1));
                try {
                    List<float[]> part = modelManager.getEmbeddingModel().embed(textBatch);
                    if (part == null || part.size() != textBatch.size()) {
                        throw new IllegalStateException("嵌入模型返回条数与请求不一致");
                    }
                    embeddings.addAll(part);
                } catch (EmbedException e) {
                    throw e;
                } catch (Exception e) {
                    log.error("批量向量化失败 batchOffset={} size={}", e0, textBatch.size(), e);
                    throw new EmbedException("调用嵌入式模型向量化失败", String.join("\n", textBatch), e);
                }
            }

            List<IndexQuery> queries = new ArrayList<>(slice.size());
            for (int i = 0; i < slice.size(); i++) {
                KbDocument doc = slice.get(i);
                doc.setEmbedding(embeddings.get(i));
                queries.add(new IndexQueryBuilder().withObject(doc).build());
            }

            try {
                List<IndexedObjectInformation> infos = elasticsearchTemplate.bulkIndex(queries, bulkOptions,
                        indexCoordinates);
                if (infos == null || infos.size() != slice.size()) {
                    throw new BaseException("Elasticsearch bulk 返回条数与请求不一致");
                }
                for (int i = 0; i < slice.size(); i++) {
                    String id = infos.get(i).id();
                    if (StrUtil.isBlank(id)) {
                        throw new BaseException("Elasticsearch bulk 未返回文档 id");
                    }
                    slice.get(i).setId(id);
                }
            } catch (BaseException e) {
                throw e;
            } catch (Exception e) {
                log.error("批量保存至 Elasticsearch 失败，知识库ID：{}", kbId, e);
                throw new BaseException("文档批量保存至 Elasticsearch失败");
            }
        }
        log.debug("知识库 {} 批量写入 ES 完成，共 {} 条", kbId, documents.size());
    }

    // ========== 删 ==========
    @Override
    public void deleteById(Long kbId, String docId) {
        String alias = kbId.toString();
        IndexCoordinates indexCoordinates = IndexCoordinates.of(alias);
        elasticsearchTemplate.delete(docId, indexCoordinates);
        log.debug("文档已删除，知识库 [{}], ID: {}", kbId, docId);
    }

    @Override
    public void deleteByIds(Long kbId, List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) return;
        String alias = kbId.toString();
        IndexCoordinates indexCoordinates = IndexCoordinates.of(alias);
        org.springframework.data.elasticsearch.core.query.Query query = new NativeQueryBuilder().withQuery(q -> q.ids(ids -> ids.values(docIds))).build();

        DeleteQuery deleteQuery = DeleteQuery.builder(query).withConflicts(ConflictsType.Proceed).withRefresh(true).build();
        elasticsearchTemplate.delete(deleteQuery, KbDocument.class, indexCoordinates);
    }

    @Override
    public void refreshIndex(Long kbId) {
        if (kbId == null) return;
        try {
            String alias = kbId.toString();
            client.indices().refresh(RefreshRequest.of(r -> r.index(alias)));
            log.debug("已刷新索引 [{}]", alias);
        } catch (IOException e) {
            log.warn("刷新索引 [{}] 失败: {}", kbId, e.getMessage());
        }
    }

    // ========== 改 ==========

    /**
     * 更新文档（先查后存，或使用 partial update）
     * 注意：Elasticsearch 的更新通常通过 save() 覆盖实现（除非用 UpdateQuery）
     */
    @Override
    public void updateDocument(Long kbId, KbDocument doc) {
        // 简单覆盖更新（要求 doc.id 不为空）
        if (doc.getId() == null) {
            throw new IllegalArgumentException("更新文档时 ID 不能为空");
        }
        saveDocument(kbId, doc);
    }

    // ========== 查 ==========
    @Override
    public Optional<KbDocument> findById(Long kbId, String docId) {
        String alias = kbId.toString();
        IndexCoordinates indexCoordinates = IndexCoordinates.of(alias);
        KbDocument doc = elasticsearchTemplate.get(docId, KbDocument.class, indexCoordinates);
        return Optional.ofNullable(doc);
    }

    @Override
    public List<KbDocument> findAll(Long kbId) {
        String alias = kbId.toString();
        org.springframework.data.elasticsearch.core.query.Query query = new NativeQueryBuilder().withMaxResults(1000).build();
        SearchHits<KbDocument> hits = elasticsearchTemplate.search(query, KbDocument.class, IndexCoordinates.of(alias));
        return hits.getSearchHits().stream().map(SearchHit::getContent).toList();
    }

    @Override
    public List<String> getTokens(List<String> indexNameList, String customAnalyzerName, String text) {
        // 前置校验：避免空参数导致无效请求
        if (StrUtil.isBlank(text)) {
            return Collections.emptyList();
        }
        if (CollUtil.isNotEmpty(indexNameList)) {
            return indexNameList.stream()
                    .filter(StrUtil::isNotBlank)
                    .filter(indexName -> {
                        // 检查索引是否存在，如果不存在则跳过
                        try {
                            boolean exists = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName)).exists();
                            if (!exists) {
                                log.warn("索引[{}]不存在，跳过分词操作", indexName);
                            }
                            return exists;
                        } catch (Exception e) {
                            log.warn("检查索引[{}]是否存在时出错，跳过分词操作: {}", indexName, e.getMessage());
                            return false;
                        }
                    })
                    .map(indexName -> {
                        AnalyzeRequest request = AnalyzeRequest.of(a -> a.analyzer(customAnalyzerName).index(indexName).text(text.trim()));
                        try {
                            AnalyzeResponse response = client.indices().analyze(request);
                            return response.tokens().stream()
                                    .map(AnalyzeToken::token)
                                    .filter(StrUtil::isNotBlank)
                                    .distinct()
                                    .collect(Collectors.toList());
                        } catch (ElasticsearchException e) {
                            // 捕获Elasticsearch异常，检查是否是索引不存在
                            if (e.response() != null && e.response().status() == 404) {
                                log.warn("索引[{}]不存在（404），跳过分词", indexName);
                                return Collections.<String>emptyList();
                            }
                            if (e.getMessage() != null && (e.getMessage().contains("index_not_found_exception")
                                    || e.getMessage().contains("no such index"))) {
                                log.warn("索引[{}]不存在，跳过分词", indexName);
                                return Collections.<String>emptyList();
                            }
                            log.error("针对索引[{}]，分词器：{}，分词文本[{}]失败", indexName, customAnalyzerName, text, e);
                            throw new BaseException("多知识库分词失败: " + e.getMessage());
                        } catch (IOException e) {
                            // 如果索引不存在，返回空列表而不是抛出异常
                            if (e.getMessage() != null && (e.getMessage().contains("index_not_found_exception")
                                    || e.getMessage().contains("no such index"))) {
                                log.warn("索引[{}]不存在，跳过分词", indexName);
                                return Collections.<String>emptyList();
                            }
                            log.error("针对索引[{}]，分词器：{}，分词文本[{}]失败", indexName, customAnalyzerName, text, e);
                            throw new BaseException("多知识库分词失败: " + e.getMessage());
                        } catch (Exception e) {
                            // 捕获其他异常
                            if (e.getMessage() != null && (e.getMessage().contains("index_not_found_exception")
                                    || e.getMessage().contains("no such index"))) {
                                log.warn("索引[{}]不存在，跳过分词", indexName);
                                return Collections.<String>emptyList();
                            }
                            log.error("针对索引[{}]，分词器：{}，分词文本[{}]失败", indexName, customAnalyzerName, text, e);
                            throw new BaseException("多知识库分词失败: " + e.getMessage());
                        }
                    })
                    .flatMap(List::stream)
                    .distinct()
                    .filter(token -> token.length() > 1)
                    .toList();
        } else {
            AnalyzeRequest request = AnalyzeRequest.of(a -> a.analyzer(customAnalyzerName).text(text.trim()));
            try {
                AnalyzeResponse response = client.indices().analyze(request);
                return response.tokens().stream().map(AnalyzeToken::token).filter(StrUtil::isNotBlank)
                        // 忽略单个字符
                        .filter(token -> token.length() > 1).distinct().collect(Collectors.toList());
            } catch (IOException e) {
                log.error("针对分词器[{}]分词文本[{}]失败", customAnalyzerName, text, e);
                throw new RuntimeException("分词失败", e);
            }
        }
    }
}
