package com.wanji.know.agent.workbench;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模型管理 JSON 中的工具预算/压缩配置解析。
 */
class WorkbenchModelConfigResolverTest {

    private final WorkbenchProperties properties = new WorkbenchProperties();

    private final WorkbenchModelConfigResolver resolver =
        new WorkbenchModelConfigResolver(null, properties);

    @Test
    @DisplayName("未配置时使用全局默认值")
    void usesDefaults() {
        WorkbenchModelConfig config = resolver.parseConfig(null);

        assertEquals(properties.getToolOutput().getMaxCharsPerResult(),
            config.toolOutput().getMaxCharsPerResult());
        assertEquals(properties.getContextCompaction().getTriggerRatio(),
            config.compaction().getTriggerRatio());
    }

    @Test
    @DisplayName("模型配置覆盖工具预算与压缩参数")
    void overridesFromModelConfig() {
        String json = """
            {
              "maxContextTokens": 1048576,
              "toolOutput": {
                "maxCharsPerResult": 80000,
                "keepHeadChars": 30000,
                "keepTailChars": 10000,
                "maxCharsPerRun": 800000,
                "maxResultTokenRatio": 0.04,
                "maxRunTokenRatio": 0.45,
                "softDegradeRatio": 0.30,
                "softMaxCharsPerResult": 6000,
                "softMaxResultTokenRatio": 0.012
              },
              "contextCompaction": {
                "enabled": true,
                "triggerRatio": 0.70,
                "targetRatio": 0.40,
                "hardCeilingRatio": 0.55,
                "keepRecentToolPairs": 2,
                "maxCompactionsPerRun": 4,
                "summaryMaxChars": 5000
              }
            }
            """;

        WorkbenchModelConfig config = resolver.parseConfig(json);

        assertEquals(80000, config.toolOutput().getMaxCharsPerResult());
        assertEquals(800000L, config.toolOutput().getMaxCharsPerRun());
        assertEquals(0.04, config.toolOutput().getMaxResultTokenRatio());
        assertEquals(0.45, config.toolOutput().getMaxRunTokenRatio());
        assertEquals(0.30, config.toolOutput().getSoftDegradeRatio());
        assertEquals(6000, config.toolOutput().getSoftMaxCharsPerResult());
        assertEquals(0.70, config.compaction().getTriggerRatio());
        assertEquals(0.40, config.compaction().getTargetRatio());
        assertEquals(0.55, config.compaction().getHardCeilingRatio());
        assertEquals(2, config.compaction().getKeepRecentToolPairs());
        assertEquals(4, config.compaction().getMaxCompactionsPerRun());
        assertEquals(5000, config.compaction().getSummaryMaxChars());
    }

    @Test
    @DisplayName("非法压缩配置回退默认值")
    void invalidCompactionFallsBack() {
        WorkbenchModelConfig config = resolver.parseConfig("""
            {"contextCompaction":{"triggerRatio":0.2,"targetRatio":0.5}}
            """);

        assertEquals(properties.getContextCompaction().getTriggerRatio(),
            config.compaction().getTriggerRatio());
        assertTrue(config.compaction().isEnabled());
        assertFalse(config.toolOutput().getMaxCharsPerResult() <= 0);
    }
}
