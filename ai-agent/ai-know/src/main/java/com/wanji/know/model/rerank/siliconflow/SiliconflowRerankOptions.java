package com.wanji.know.model.rerank.siliconflow;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.wanji.know.model.rerank.RerankOptions;
import lombok.Builder;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Builder
public class SiliconflowRerankOptions implements RerankOptions {

    @JsonProperty("model")
    private String model;


    @Override
    public String getModel() {
        return model;
    }
}
