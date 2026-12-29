package com.wanji.know.service.impl;


import cn.hutool.core.convert.Convert;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.json.JSONUtil;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.KnnSearch;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.wanji.know.constant.EsConstants;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.IAiSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class AiSearchRerankServiceImpl implements IAiSearchService {

    private final ElasticsearchClient client;
    private final ModelManager modelManager;

    private final boolean explain = true;


    @Override
    public List<KbDocument> search(List<String> indexNames, String question) {
        return List.of();
    }


    // Step 2: 关键词检索
    public List<Hit<KbDocument>> keywordSearch(List<String> indexNames, String question) throws IOException {
        // 构建 Match 查询
        Query matchQuery = Query.of(q -> q
                .match(m -> m
                        .field("content")
                        .query(question)
                )
        );
        SearchResponse<KbDocument> response = client.search(s -> s
                        .index(indexNames)
                        .query(matchQuery)
                        .size(EsConstants.DEFAULT_PAGE_SIZE)
                        .explain(explain),
                KbDocument.class
        );
        return response.hits().hits();
    }

    // Step 3: 向量检索
    public List<Hit<KbDocument>> vectorSearch(List<String> indexNames, String question) throws IOException {
        float[] queryVector = modelManager.getEmbeddingModel().embed(question);
        // 2. 构建 KNN 查询，并设置 filter
        KnnSearch knnSearch = KnnSearch.of(ks -> {
            ks.field("embedding").queryVector(Convert.convert(new TypeReference<>() {
                    }, queryVector)).k(EsConstants.DEFAULT_PAGE_SIZE)
                    // 设置相似度阈值
                    .similarity(0.5f).numCandidates(EsConstants.DEFAULT_PAGE_SIZE * 10);
            return ks;
        });

        try {
            SearchResponse<KbDocument> response = client.search(s -> s.index(indexNames).knn(knnSearch), KbDocument.class);
            log.info("搜索结果：{}条", response.hits().hits().size());
            return response.hits().hits();
        } catch (IOException e) {
            log.error("向量搜索失败，索引: {}, 问题: {}", JSONUtil.toJsonStr(indexNames), question, e);
            throw new RuntimeException("向量搜索失败", e);
        }
    }
}
