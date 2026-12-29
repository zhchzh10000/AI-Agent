package com.wanji.know.model.rerank;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.model.AbstractResponseMetadata;
import org.springframework.ai.model.ResponseMetadata;

@RequiredArgsConstructor
@Getter
public class RerankResponseMetadata extends AbstractResponseMetadata implements ResponseMetadata {

    private final Usage usage;

    /**
     * Token usage details.
     */
    public record Usage(int inputTokens, int outputTokens) {
        public int getTotalTokens() {
            return this.inputTokens + this.outputTokens;
        }
    }

}
