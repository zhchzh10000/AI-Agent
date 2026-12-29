package com.wanji.know.model.rerank.siliconflow;

import com.wanji.know.model.rerank.RerankModel;
import com.wanji.know.model.rerank.RerankOptions;
import com.wanji.know.model.rerank.RerankRequest;
import com.wanji.know.model.rerank.RerankResponse;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.model.ModelOptionsUtils;

@RequiredArgsConstructor
@Builder
public class SiliconflowRerankModel implements RerankModel {

    private final SiliconflowAiApi siliconflowAiApi;

    private final SiliconflowRerankOptions defaultOptions;

    @Override
    public @NonNull RerankResponse call(@NonNull RerankRequest request) {
        SiliconflowAiApi.SiliconflowRerankRequest rankRequest = createRequest(request);
        SiliconflowAiApi.SiliconflowRerankResponse response = siliconflowAiApi.rerank(rankRequest);
        return response.toRerankResponse(request);
    }


    private SiliconflowAiApi.SiliconflowRerankRequest createRequest(RerankRequest request) {
        SiliconflowRerankOptions runtimeOptions = ModelOptionsUtils.copyToTarget(defaultOptions, RerankOptions.class,
                SiliconflowRerankOptions.class);

        return SiliconflowAiApi.SiliconflowRerankRequest.from(request, runtimeOptions);
    }
}
