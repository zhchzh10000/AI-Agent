package com.wanji.know.model.rerank;

import org.springframework.ai.model.ModelOptions;

public interface RerankOptions extends ModelOptions {

    String getModel();
}
