package com.wanji.know.service.impl;

import cn.hutool.core.util.ReUtil;
import cn.hutool.core.util.StrUtil;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch.indices.DeleteAliasRequest;
import co.elastic.clients.elasticsearch.indices.GetAliasResponse;
import co.elastic.clients.elasticsearch.indices.get_alias.IndexAliases;
import co.elastic.clients.elasticsearch.indices.update_aliases.Action;
import co.elastic.clients.elasticsearch.indices.update_aliases.AddAction;
import co.elastic.clients.elasticsearch.indices.update_aliases.RemoveAction;
import com.wanji.common.exception.base.BaseException;
import com.wanji.know.constant.EsConstants;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IKnowledgeBaseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchTemplate;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.document.Document;
import org.springframework.data.elasticsearch.core.index.AliasAction;
import org.springframework.data.elasticsearch.core.index.AliasActionParameters;
import org.springframework.data.elasticsearch.core.index.AliasActions;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;
import org.springframework.data.elasticsearch.core.query.Query;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.wanji.know.constant.EsConstants.IK_MAX_WORD_CUSTOM;
import static com.wanji.know.constant.EsConstants.IK_SMART_CUSTOM;


@Service
@Slf4j
@RequiredArgsConstructor
public class KnowledgeBaseServiceImpl implements IKnowledgeBaseService {

    private final ElasticsearchTemplate elasticsearchTemplate;
    private final ElasticsearchClient elasticsearchClient;
    private final ModelManager modelManager;


    @Override
    public void createKnowledgeBase(Long kbId) {
        String alias = kbId.toString();
        String indexName = alias + "_v1";

        // 创建 ES 物理索引
        createIndexIfNotExists(indexName, alias);
    }

    @Override
    public void deleteKnowledgeBase(Long kbId) {
        // 1. 定义别名和索引名（保持原有命名规则）
        String alias = kbId.toString();
        String indexName = alias + "_v1";

        try {
            // 步骤1：删除索引
            boolean indexExists = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName)).exists();
            if (indexExists) {
                boolean isIndexDeleted = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName)).delete();
                if (isIndexDeleted) {
                    log.info("成功删除索引：{}", indexName);
                }
            } else {
                log.warn("索引 {} 不存在，跳过索引删除步骤", indexName);
            }

            // 步骤2：删除别名
            deleteAlias(alias);

        } catch (Exception e) {
            log.error("删除知识库（索引+别名）失败，kbId={}", kbId, e);
            throw new RuntimeException("删除ES索引和别名失败：" + e.getMessage(), e);
        }
    }


    @Override
    public void rebuildIndex(String aliasName) throws IOException {
        if (StrUtil.isBlank(aliasName)) {
            throw new BaseException("别名不能为空");
        }
        GetAliasResponse getAliasResponse = elasticsearchClient.indices().getAlias(b -> b.name(aliasName));
        if (getAliasResponse.aliases().isEmpty()) {
            throw new IllegalStateException("别名 [" + aliasName + "] 不关联任何索引.");
        }

        String oldIndex = getAliasResponse.aliases().keySet().iterator().next();
        String newIndex = generateNewIndexName(oldIndex);

        log.info("开始重建索引: {} -> {}", oldIndex, newIndex);

        try {
            // 1. 创建新索引（确保 mapping 包含 embedding 字段）
            generateNewIndex(aliasName, newIndex);

            // 2. 从旧索引全量拉取
            List<KbDocument> docList = fetchAllDocumentsWithPit(oldIndex, KbDocument.class);
            log.info("共加载 {} 条文档", docList.size());

            // 3. 生成 embedding
            for (KbDocument doc : docList) {
                String content = doc.getContent();
                if (StrUtil.isNotBlank(content)) {
                    float[] embed = modelManager.getEmbeddingModel().embed(content);
                    doc.setEmbedding(embed);
                } else {
                    log.warn("文档 {} 的内容是空的，无法生成嵌入向量。", doc.getId());
                }
            }

            // 4. 写入新索引
            elasticsearchTemplate.save(docList, IndexCoordinates.of(newIndex));

            // 5. 原子切换别名
            elasticsearchClient.indices().updateAliases(
                    u -> u.actions(
                            Action.of(a -> a.remove(RemoveAction.of(r -> r.index(oldIndex).alias(aliasName)))),
                            Action.of(a -> a.add(AddAction.of(a2 -> a2.index(newIndex).alias(aliasName))))
                    )
            );

            log.info("索引重建完成，已切换别名至 {}", newIndex);

            // 6. 删除旧索引
            elasticsearchClient.indices().delete(d -> d.index(oldIndex));
            log.info("旧索引 {} 已删除", oldIndex);

        } catch (Exception e) {
            log.error("重建索引失败，尝试清理临时索引 {}", newIndex, e);
            try {
                elasticsearchClient.indices().delete(d -> d.index(newIndex));
            } catch (Exception cleanupEx) {
                log.warn("清理临时索引 {} 失败", newIndex, cleanupEx);
            }
            throw new RuntimeException("索引重建失败", e);
        }
    }

    private void generateNewIndex(String aliasName, String newIndex) {
        // 3.  构建包含 IK 分析器的 settings
        IndexCoordinates indexCoordinates = IndexCoordinates.of(newIndex);
        IndexOperations indexOperations = elasticsearchTemplate.indexOps(indexCoordinates);

        if (!indexOperations.exists()) {
            Document settings = buildSettingsWithIkAnalyzer(aliasName);
            Document mapping = indexOperations.createMapping(KbDocument.class);

            // 4. 创建新索引
            boolean createResult = indexOperations.create(settings, mapping);
            if (createResult) {
                log.info("创建索引成功：{}", newIndex);
            } else {
                log.warn("创建索引失败：{}", newIndex);
                throw new BaseException("创建索引失败: " + newIndex);
            }
        }
    }


    private String generateNewIndexName(String oldIndexName) {
        if (StrUtil.isBlank(oldIndexName)) {
            throw new IllegalArgumentException("旧索引名不能为空");
        }
        // 123456_v1,需要分别得到123456和V1
        int lastUnderscore = oldIndexName.lastIndexOf('_');
        if (lastUnderscore == -1 || lastUnderscore == 0 || lastUnderscore == oldIndexName.length() - 1) {
            throw new IllegalArgumentException("索引名必须至少包含一个“_”，且不能以该“_”开头或结尾: " + oldIndexName);
        }

        String base = oldIndexName.substring(0, lastUnderscore);
        String versionPart = oldIndexName.substring(lastUnderscore + 1);


        Integer version = ReUtil.getFirstNumber(versionPart);
        if (version == null) {
            throw new IllegalArgumentException("旧索引名格式错误：" + oldIndexName);
        }
        int newVersion = version + 1;
        return StrUtil.format("{}_v{}", base, newVersion);
    }


    /**
     * 适配 8.x 新客户端：删除指定名称的别名（彻底清理）
     */
    private void deleteAlias(String alias) throws IOException {
        try {
            // 第一步：查询该别名绑定的所有索引
            GetAliasResponse aliasResponse = elasticsearchClient.indices().getAlias(g -> g.name(alias));
            Map<String, IndexAliases> aliasMap = aliasResponse.aliases();

            if (aliasMap.isEmpty()) {
                log.warn("别名 {} 不存在，跳过别名删除步骤", alias);
                return;
            }

            // 第二步：遍历删除别名绑定
            for (String boundIndexName : aliasMap.keySet()) {
                DeleteAliasRequest deleteAliasRequest = DeleteAliasRequest.of(d -> d.index(boundIndexName).name(alias));
                elasticsearchClient.indices().deleteAlias(deleteAliasRequest);
                log.info("成功删除索引 {} 上的别名：{}", boundIndexName, alias);
            }
        } catch (ElasticsearchException e) {
            // 捕获“别名不存在”的特定异常，避免误判为操作失败
            int statusCode = e.response() != null ? e.response().status() : 0;
            // 404 代表别名/索引不存在，仅打印警告，不抛出异常
            if (statusCode == 404) {
                log.warn("别名 {} 不存在（HTTP 404），无需删除", alias);
            } else {
                // 其他异常（如权限不足、连接失败）正常抛出
                throw e;
            }
        }
    }

    /**
     * 创建索引（如果不存在）并添加别名
     *
     * @param indexName 索引名称
     * @param aliasName 别名名称
     */
    private void createIndexIfNotExists(String indexName, String aliasName) {
        generateNewIndex(aliasName, indexName);
        addAlias(indexName, aliasName);
    }


    /**
     * 为指定索引添加别名
     * registry.cn-beijing.aliyuncs.com/usy/elasticsearch:8.18.8
     *
     * @param indexName 索引名称，不能为空
     * @param aliasName 别名名称，不能为空
     * @throws BaseException 当 ES 未确认别名操作时抛出异常
     */
    private void addAlias(String indexName, String aliasName) {
        // 构建别名操作参数
        AliasActionParameters parameters = AliasActionParameters.builder().withIndices(indexName).withAliases(aliasName).withIsWriteIndex(true).build();

        AliasAction addAction = new AliasAction.Add(parameters);
        AliasActions aliasActions = new AliasActions(addAction);

        // 执行别名绑定操作
        boolean acknowledged = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName)).alias(aliasActions);

        if (acknowledged) {
            log.info("成功绑定别名 [{}] 到索引 [{}]", aliasName, indexName);
        } else {
            throw new BaseException("ES 未确认别名操作: " + aliasName);
        }
    }


    /**
     * 构建包含 IK分析器配置的 Elasticsearch索引设置
     * <p>
     * 该方法创建一个包含基本分片配置和IK中文分词器分析器配置的Document对象
     * 配置包括ik_max_word和ik_smart两种分词模式
     *
     * @return Document 包含索引设置的Document对象，包含分片配置和IK分析器配置
     */
    private Document buildSettingsWithIkAnalyzer(String indexName) {
        Map<String, Object> settings = new HashMap<>();
        settings.put("number_of_shards", 1);
        settings.put("number_of_replicas", 0);

        // ====== 分析器配置 ======
        Map<String, Object> analysis = new HashMap<>();

        // 1. 配置 analyzer（直接使用 IK 内置类型 + custom_dict_name）
        Map<String, Object> analyzers = new HashMap<>();

        // 自定义 ik_max_word，指定 custom_dict_name
        analyzers.put(IK_MAX_WORD_CUSTOM, Map.of("type", EsConstants.IK_ANALYZER_MAX_WORD, "dict_name", indexName));

        analyzers.put(IK_SMART_CUSTOM, Map.of("type", EsConstants.IK_ANALYZER_SMART, "dict_name", indexName));

        analysis.put("analyzer", analyzers);
        settings.put("analysis", analysis);

        return Document.from(settings);
    }


    private <T> List<T> fetchAllDocumentsWithPit(String indexName, Class<T> clazz) {
        IndexCoordinates index = IndexCoordinates.of(indexName);

        // 1. 打开 PIT（保留 5 分钟）
        String pitId = elasticsearchTemplate.openPointInTime(index, Duration.ofMinutes(5), true);

        List<T> allResults = new ArrayList<>();
        List<Object> searchAfter = null;

        try {
            while (true) {
                // 构建带 PIT 和 search_after 的查询
                NativeQuery query = NativeQuery.builder().withQuery(q -> q.matchAll(m -> m)).withSort(Sort.by("_doc"))
                        .withPageable(PageRequest.of(0, 1000)) // 每页 1000 条
                        .withPointInTime(new Query.PointInTime(pitId, Duration.ofMinutes(1))).withSearchAfter(searchAfter).build();

                SearchHits<T> hits = elasticsearchTemplate.search(query, clazz, index);

                if (hits.isEmpty()) {
                    break; // 没有更多数据
                }

                allResults.addAll(
                        hits.getSearchHits().stream()
                                .map(SearchHit::getContent)
                                .toList()
                );

                // 获取最后一条的 sort 值作为下一次的 search_after
                SearchHit<T> lastHit = hits.getSearchHits().get(hits.getSearchHits().size() - 1);
                searchAfter = lastHit.getSortValues();
            }
        } finally {
            // 3. 关闭 PIT
            elasticsearchTemplate.closePointInTime(pitId);
        }

        return allResults;
    }

}

