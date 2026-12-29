package com.wanji.know.model;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.service.IWebSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 智谱联网检索模型工厂
 * 调用智谱 Web Search API: POST /paas/v4/web_search
 */
@Slf4j
@Service("zhipu-web_search")
public class ZhipuWebSearchModelFactory extends AbstractModelFactory {

    @Override
    Object doCreate(CreateModel createModel, cn.hutool.json.JSONObject jsonObject) {
        return new ZhipuWebSearchServiceImpl(
                createModel.getApiKey(),
                createModel.getApiUrl(),
                jsonObject != null && jsonObject.containsKey("count") ? jsonObject.getInt("count") : 5);
    }

    private static class ZhipuWebSearchServiceImpl implements IWebSearchService {
        private final String apiKey;
        private final String baseUrl;
        private final int defaultCount;

        ZhipuWebSearchServiceImpl(String apiKey, String baseUrl, int defaultCount) {
            this.apiKey = apiKey;
            this.baseUrl = StrUtil.isNotBlank(baseUrl) ? baseUrl : "https://open.bigmodel.cn/api/paas/v4";
            this.defaultCount = defaultCount > 0 && defaultCount <= 50 ? defaultCount : 5;
        }

        @Override
        public List<WebSearchResult> search(String query, int count) {
            if (StrUtil.isBlank(query)) {
                return List.of();
            }
            int cnt = count > 0 && count <= 50 ? count : defaultCount;
            String url = baseUrl.endsWith("/") ? baseUrl + "web_search" : baseUrl + "/web_search";

            JSONObject body = new JSONObject();
            body.set("search_query", query.length() > 70 ? query.substring(0, 70) : query);
            body.set("search_engine", "search_pro");
            body.set("search_intent", false);
            body.set("count", cnt);

            try {
                HttpResponse response = HttpRequest.post(url)
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json")
                        .body(body.toString())
                        .timeout(5000)
                        .execute();

                if (!response.isOk()) {
                    log.warn("智谱联网检索失败: status={}, body={}", response.getStatus(), response.body());
                    return List.of();
                }

                JSONObject resp = JSONUtil.parseObj(response.body());
                if (resp == null) {
                    return List.of();
                }
                JSONArray arr = resp.getJSONArray("search_result");
                if (arr == null || arr.isEmpty()) {
                    return List.of();
                }

                List<WebSearchResult> results = new ArrayList<>();
                for (int i = 0; i < arr.size(); i++) {
                    JSONObject item = arr.getJSONObject(i);
                    String title = item.getStr("title");
                    String link = item.getStr("link");
                    String content = item.getStr("content");
                    results.add(new WebSearchResult(title, link, content != null ? content : "", "web"));
                }
                return results;
            } catch (Exception e) {
                log.error("智谱联网检索异常: query={}", query, e);
                return List.of();
            }
        }
    }
}
