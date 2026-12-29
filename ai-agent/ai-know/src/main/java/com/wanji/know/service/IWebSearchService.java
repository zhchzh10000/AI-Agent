package com.wanji.know.service;

import com.wanji.know.dto.response.WebSearchResult;

import java.util.List;

/**
 * 联网检索服务接口
 */
public interface IWebSearchService {

    /**
     * 执行联网搜索
     *
     * @param query 搜索关键词
     * @param count 返回条数 1-50
     * @return 搜索结果列表，含 title、url、snippet
     */
    List<WebSearchResult> search(String query, int count);
}
