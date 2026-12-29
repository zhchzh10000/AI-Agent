package com.wanji.know.model.speech;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class VolcanoSpeechStreamConfig {
    private final String appKey;
    private final String accessKey;
    private final boolean newConsoleAuth;
    private final String uid;
    private final String resourceId;
    private final String wsUrl;
    private final String modelName;
}
