package com.wanji.know.model.rerank;


import lombok.NonNull;
import org.springframework.ai.model.Model;


public interface RerankModel extends Model<RerankRequest, RerankResponse> {

    @Override
    @NonNull
    RerankResponse call(@NonNull RerankRequest request);
}
