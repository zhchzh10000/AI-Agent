package com.wanji.know.model.rerank;

import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.model.ModelRequest;

@RequiredArgsConstructor
@Getter
@Builder
public class RerankRequest implements ModelRequest<Rerank> {


    private final Rerank rerank;

    private final RerankOptions options;

    @Override
    @NonNull
    public Rerank getInstructions() {
        return rerank;
    }

    @Override
    @NonNull
    public RerankOptions getOptions() {
        return options;
    }
}
