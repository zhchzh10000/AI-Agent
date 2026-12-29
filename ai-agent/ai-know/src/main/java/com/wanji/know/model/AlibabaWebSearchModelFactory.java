package com.wanji.know.model;

import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.service.IWebSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 阿里百炼联网检索模型工厂
 * 阿里百炼的联网检索 API 与智谱不同，此处提供占位实现，后续可按阿里文档补充
 */
@Slf4j
@Service("alibaba-web_search")
public class AlibabaWebSearchModelFactory extends AbstractModelFactory {

    @Override
    Object doCreate(CreateModel createModel, cn.hutool.json.JSONObject jsonObject) {
        return new AlibabaWebSearchServiceImpl();
    }

    private static class AlibabaWebSearchServiceImpl implements IWebSearchService {

        @Override
        public List<WebSearchResult> search(String query, int count) {
            log.info("阿里联网检索暂未实现，返回空结果 query={}", query);
            return List.of();
        }
    }
}
