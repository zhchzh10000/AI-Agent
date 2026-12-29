package com.wanji.know.model.rerank;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.model.ModelResponse;
import org.springframework.ai.model.ResponseMetadata;
import org.springframework.util.Assert;

import java.util.Collections;
import java.util.List;


@RequiredArgsConstructor
public class RerankResponse implements ModelResponse<RerankResult> {

    private final String id;

    private final List<RerankResult> results;

    private final RerankResponseMetadata metadata;

    @Override
    @NonNull
    public RerankResult getResult() {
        // 规范行为：如果列表为空，抛出异常，提示用户检查输入或模型响应
        Assert.notEmpty(this.results, "Rerank response contains no results. Cannot retrieve the top result.");
        // 返回列表中第一个元素（即得分最高的文档）
        return this.results.get(0);
    }

    @Override
    @NonNull
    public List<RerankResult> getResults() {
        return Collections.unmodifiableList(this.results);
    }

    @Override
    @NonNull
    public ResponseMetadata getMetadata() {
        return metadata;
    }
}