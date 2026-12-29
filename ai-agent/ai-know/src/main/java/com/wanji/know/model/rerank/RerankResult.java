package com.wanji.know.model.rerank;

import lombok.NonNull;
import org.springframework.ai.document.Document;
import org.springframework.ai.model.ModelResult;

public record RerankResult(Document document, Integer index, Double relevanceScore,
                           RerankResultMetadata metadata) implements ModelResult<Document> {

    @Override
    @NonNull
    public Document getOutput() {
        return document;
    }

    @Override
    @NonNull
    public RerankResultMetadata getMetadata() {
        return metadata;
    }
}
