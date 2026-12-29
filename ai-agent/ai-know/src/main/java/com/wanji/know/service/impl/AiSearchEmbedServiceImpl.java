package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.KnnSearch;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.wanji.know.constant.EsConstants;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IAiSearchService;
import com.wanji.know.service.IKbDocumentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class AiSearchEmbedServiceImpl implements IAiSearchService {


    private final ElasticsearchClient client;
    private final IKbDocumentService kbDocumentService;
    private final ModelManager modelManager;

    @Override
    public List<KbDocument> search(List<String> indexNames, String question) {
        log.info("向量搜索，索引: {}, 问题: {}", JSONUtil.toJsonStr(indexNames), question);
        if (StrUtil.isBlank(question)) {
            throw new IllegalArgumentException("关键词不能为空或空");
        }
        log.info("搜索使用的知识库：{}", JSONUtil.toJsonStr(indexNames));
        return searchByTags(indexNames, question);
    }

    private List<KbDocument> searchByTags(List<String> indexNames, String question) {
        // 参数验证
        if (CollUtil.isEmpty(indexNames)) {
            throw new IllegalArgumentException("索引名不能为空");
        }
        if (StrUtil.isBlank(question)) {
            throw new IllegalArgumentException("问题不能为空");
        }

        // 过滤掉不存在的索引，避免搜索失败
        List<String> validIndexNames = indexNames.stream()
                .filter(StrUtil::isNotBlank)
                .filter(indexName -> {
                    try {
                        boolean exists = client.indices().exists(e -> e.index(indexName)).value();
                        if (!exists) {
                            log.warn("索引[{}]不存在，跳过搜索", indexName);
                        }
                        return exists;
                    } catch (Exception e) {
                        log.warn("检查索引[{}]是否存在时出错，跳过搜索: {}", indexName, e.getMessage());
                        return false;
                    }
                })
                .collect(Collectors.toList());

        if (CollUtil.isEmpty(validIndexNames)) {
            log.warn("所有索引都不存在，返回空结果。原始索引列表: {}", indexNames);
            return Collections.emptyList();
        }

        // 1. 优化查询文本：清理和规范化问题文本，提升语义匹配效果
        String optimizedQuestion = optimizeQuestionText(question);
        log.info("原始问题: {}", question);
        log.info("优化后问题: {}", optimizedQuestion);

        // 2. 生成查询向量（基于语义）
        float[] queryVector = modelManager.getEmbeddingModel().embed(optimizedQuestion);
        log.info("查询向量维度: {}", queryVector != null ? queryVector.length : 0);

        // 3. 多阶段语义检索策略
        // 第一阶段：宽松检索，获取更多候选结果
        int initialK = EsConstants.DEFAULT_PAGE_SIZE * 2; // 初始检索50条
        float initialSimilarity = 0.5f; // 较低的相似度阈值，提高召回率
        int numCandidates = EsConstants.DEFAULT_PAGE_SIZE * 50; // 大量候选，确保覆盖

        log.info("第一阶段语义检索参数：k={}, similarity={}, numCandidates={}",
                initialK, initialSimilarity, numCandidates);

        KnnSearch initialKnnSearch = KnnSearch.of(ks -> {
            ks.field("embedding")
                    .queryVector(Convert.convert(new TypeReference<>() {
                    }, queryVector))
                    .k(initialK)
                    .similarity(initialSimilarity)
                    .numCandidates(numCandidates);
            return ks;
        });

        try {
            // 执行第一阶段检索：获取大量候选结果，仅检索 status=enabled 的文档
            Query statusFilter = Query.of(q -> q.term(t -> t.field("status").value("enabled")));
            SearchResponse<KbDocument> initialResponse = client.search(s -> s
                            .index(validIndexNames)
                            .knn(initialKnnSearch)
                            .query(statusFilter)
                            .size(initialK)
                            .source(src -> src.filter(f -> f.includes("*"))),
                    KbDocument.class
            );

            List<co.elastic.clients.elasticsearch.core.search.Hit<KbDocument>> initialHits =
                    initialResponse.hits().hits();
            log.info("第一阶段语义检索结果：{}条", initialHits.size());

            // 诊断：检查返回结果的source情况
            long validSourceCount = initialHits.stream()
                    .filter(hit -> {
                        try {
                            return hit.source() != null;
                        } catch (Exception e) {
                            return false;
                        }
                    })
                    .count();
            long validEmbeddingCount = initialHits.stream()
                    .filter(hit -> {
                        try {
                            KbDocument doc = hit.source();
                            return doc != null && doc.getEmbedding() != null;
                        } catch (Exception e) {
                            return false;
                        }
                    })
                    .count();
            log.info("检索结果诊断：总{}条，有效source: {}条，有效embedding: {}条",
                    initialHits.size(), validSourceCount, validEmbeddingCount);

            if (initialHits.isEmpty()) {
                log.warn("第一阶段未检索到任何结果，可能原因：1) 索引中无数据 2) 查询向量与文档向量差异过大");
                return Collections.emptyList();
            }

            // 4. 语义重排序：基于相似度分数进行排序和过滤
            List<KbDocument> rerankedResults = semanticRerank(initialHits, queryVector, optimizedQuestion);

            log.info("语义重排序后结果：{}条", rerankedResults.size());

            // 记录前几条结果的相似度分数，便于调试
            if (!rerankedResults.isEmpty()) {
                log.info("前{}条语义匹配结果：", Math.min(5, rerankedResults.size()));
                for (int i = 0; i < Math.min(5, rerankedResults.size()); i++) {
                    KbDocument doc = rerankedResults.get(i);
                    log.info("  结果{}: id={}, content前50字符: {}",
                            i + 1, doc.getId(),
                            doc.getContent() != null && doc.getContent().length() > 50
                                    ? doc.getContent().substring(0, 50) + "..."
                                    : doc.getContent());
                }
            }

            // 5. 返回最终结果（限制数量）
            return rerankedResults.stream()
                    .limit(EsConstants.DEFAULT_PAGE_SIZE * 2) // 返回最多20条
                    .collect(Collectors.toList());

        } catch (IOException e) {
            log.error("语义搜索失败，索引: {}, 问题: {}", JSONUtil.toJsonStr(indexNames), question, e);
            throw new RuntimeException("语义搜索失败", e);
        }
    }

    /**
     * 优化问题文本：清理、规范化、去除冗余前缀，提升语义匹配效果
     */
    private String optimizeQuestionText(String question) {
        if (StrUtil.isBlank(question)) return question;
        String optimized = question.trim();
        // 1. 规范化标点
        optimized = optimized.replace("？", "?")
                .replace("！", "!").replace("，", ",").replace("。", ".")
                .replace("；", ";").replace("：", ":");
        // 2. 去除多余空白
        optimized = optimized.replaceAll("\\s+", " ");
        // 3. 去除常见冗余前缀，保留核心问题
        String[] prefixes = {"请问", "想请问", "想问", "帮我", "帮我查", "请帮我", "能否", "可以"};
        for (String p : prefixes) {
            if (optimized.startsWith(p) && optimized.length() > p.length()) {
                optimized = optimized.substring(p.length()).trim();
                break;
            }
        }
        return optimized;
    }

    /**
     * 语义重排序：基于向量相似度对结果进行重排序和过滤
     *
     * @param hits 初始检索结果
     * @param queryVector 查询向量
     * @param question 查询问题
     * @return 重排序后的文档列表
     */
    private List<KbDocument> semanticRerank(
            List<co.elastic.clients.elasticsearch.core.search.Hit<KbDocument>> hits,
            float[] queryVector,
            String question) {

        if (CollUtil.isEmpty(hits) || queryVector == null) {
            return Collections.emptyList();
        }

        // 计算每个结果的语义相似度分数
        List<DocumentScore> scoredDocs = new ArrayList<>();
        int nullSourceCount = 0;
        int nullEmbeddingCount = 0;

        for (co.elastic.clients.elasticsearch.core.search.Hit<KbDocument> hit : hits) {
            KbDocument doc = hit.source();
            if (doc == null) {
                nullSourceCount++;
                log.debug("检索结果中source为null，id={}", hit.id());
                continue;
            }

            if (doc.getEmbedding() == null) {
                nullEmbeddingCount++;
                log.debug("检索结果中embedding为null，id={}", hit.id());
                // 即使没有embedding，也保留结果（使用ES原始分数）
                Double hitScore = hit.score();
                double originalScore = hitScore != null ? hitScore.doubleValue() : 0.0;
                scoredDocs.add(new DocumentScore(doc, originalScore, 0.0f, hit.id()));
                continue;
            }

            // 使用余弦相似度计算语义匹配分数
            float similarity = calculateCosineSimilarity(queryVector, doc.getEmbedding());

            // 结合ES的原始分数和语义相似度
            Double hitScore = hit.score();
            double originalScore = hitScore != null ? hitScore.doubleValue() : 0.0;
            double finalScore = originalScore * 0.3 + similarity * 0.7; // 语义相似度权重更高

            scoredDocs.add(new DocumentScore(doc, finalScore, similarity, hit.id()));
        }

        if (nullSourceCount > 0 || nullEmbeddingCount > 0) {
            log.warn("检索结果统计：总{}条，source为null: {}条，embedding为null: {}条",
                    hits.size(), nullSourceCount, nullEmbeddingCount);
        }

        if (scoredDocs.isEmpty()) {
            log.warn("语义重排序：所有结果都无法计算相似度，返回空列表");
            return Collections.emptyList();
        }

        // 记录前几条的相似度分数，便于调试
        if (scoredDocs.size() > 0) {
            log.info("语义重排序前{}条结果的相似度分数：", Math.min(5, scoredDocs.size()));
            for (int i = 0; i < Math.min(5, scoredDocs.size()); i++) {
                DocumentScore ds = scoredDocs.get(i);
                log.info("  结果{}: 语义相似度={:.3f}, ES分数={:.3f}, 最终分数={:.3f}",
                        i + 1, ds.semanticSimilarity,
                        ds.finalScore - ds.semanticSimilarity * 0.7,
                        ds.finalScore);
            }
        }

        // 按最终分数降序排序
        scoredDocs.sort((a, b) -> Double.compare(b.finalScore, a.finalScore));

        // 动态调整相似度阈值：如果所有结果的相似度都很低，降低阈值
        final float minSimilarity;
        if (!scoredDocs.isEmpty()) {
            float maxSimilarity = scoredDocs.stream()
                    .map(ds -> ds.semanticSimilarity)
                    .max((f1, f2) -> Float.compare(f1, f2))
                    .orElse(0.0f);

            // 如果最高相似度都低于0.4，降低阈值到最高相似度的80%
            if (maxSimilarity < 0.4f && maxSimilarity > 0.0f) {
                minSimilarity = maxSimilarity * 0.8f;
                log.info("检测到最高相似度较低({:.3f})，动态调整阈值到: {:.3f}",
                        maxSimilarity, minSimilarity);
            } else {
                minSimilarity = 0.4f;
            }
        } else {
            minSimilarity = 0.4f;
        }

        // 过滤低相似度结果
        final float finalMinSimilarity = minSimilarity;
        List<KbDocument> filteredResults = scoredDocs.stream()
                .filter(ds -> {
                    // 如果没有embedding（相似度为0），但ES分数较高，也保留
                    if (ds.semanticSimilarity == 0.0f && ds.finalScore > 0.1) {
                        return true;
                    }
                    // 否则检查语义相似度阈值
                    return ds.semanticSimilarity >= finalMinSimilarity;
                })
                .peek(ds -> {
                    // 设置文档ID
                    ds.document.setId(ds.esId);
                })
                .map(ds -> ds.document)
                .collect(Collectors.toList());

        log.info("语义重排序：原始{}条 -> 过滤后{}条 (最小相似度阈值: {:.3f})",
                scoredDocs.size(), filteredResults.size(), minSimilarity);

        return filteredResults;
    }

    /**
     * 计算余弦相似度
     *
     * @param vector1 向量1
     * @param vector2 向量2
     * @return 余弦相似度（0-1之间）
     */
    private float calculateCosineSimilarity(float[] vector1, float[] vector2) {
        if (vector1 == null || vector2 == null || vector1.length != vector2.length) {
            return 0.0f;
        }

        float dotProduct = 0.0f;
        float norm1 = 0.0f;
        float norm2 = 0.0f;

        for (int i = 0; i < vector1.length; i++) {
            dotProduct += vector1[i] * vector2[i];
            norm1 += vector1[i] * vector1[i];
            norm2 += vector2[i] * vector2[i];
        }

        float denominator = (float) (Math.sqrt(norm1) * Math.sqrt(norm2));
        if (denominator == 0.0f) {
            return 0.0f;
        }

        return dotProduct / denominator;
    }

    /**
     * 文档分数包装类
     */
    private static class DocumentScore {
        KbDocument document;
        double finalScore;
        float semanticSimilarity;
        String esId;

        DocumentScore(KbDocument document, double finalScore, float semanticSimilarity, String esId) {
            this.document = document;
            this.finalScore = finalScore;
            this.semanticSimilarity = semanticSimilarity;
            this.esId = esId;
        }
    }
}
