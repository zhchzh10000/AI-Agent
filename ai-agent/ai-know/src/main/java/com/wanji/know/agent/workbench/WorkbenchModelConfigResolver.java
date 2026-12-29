package com.wanji.know.agent.workbench;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.know.domain.AiModel;
import com.wanji.know.mapper.AiModelMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 解析模型管理中的工作模式预算配置。
 *
 * <p>配置位于 {@code ai_model.config}，支持嵌套写法：</p>
 * <pre>
 * {
 *   "toolOutput": {
 *     "maxCharsPerResult": 40000,
 *     "maxResultTokenRatio": 0.03,
 *     "maxCharsPerRun": 400000,
 *     "maxRunTokenRatio": 0.40,
 *     "softDegradeRatio": 0.25
 *   },
 *   "contextCompaction": {
 *     "triggerRatio": 0.90,
 *     "targetRatio": 0.50,
 *     "keepRecentToolPairs": 4
 *   }
 * }
 * </pre>
 *
 * <p>未配置或配置非法的字段回退到 {@link WorkbenchProperties} 默认值。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WorkbenchModelConfigResolver {

    private final AiModelMapper aiModelMapper;

    private final WorkbenchProperties properties;

    public WorkbenchModelConfig resolve(Long aiModelId) {
        String config = null;
        if (aiModelId != null) {
            AiModel model = aiModelMapper.selectById(aiModelId);
            config = model == null ? null : model.getConfig();
        }
        return parseConfig(config);
    }

    WorkbenchModelConfig parseConfig(String configJson) {
        WorkbenchModelConfig.ToolOutput defaultTool = WorkbenchModelConfig.ToolOutput.from(
            properties.getToolOutput());
        WorkbenchModelConfig.Compaction defaultCompaction = WorkbenchModelConfig.Compaction.from(
            properties.getContextCompaction());

        JSONObject root = parseJson(configJson);
        if (root == null) {
            return new WorkbenchModelConfig(defaultTool, defaultCompaction);
        }

        WorkbenchModelConfig.ToolOutput toolOutput = parseToolOutput(root, defaultTool);
        WorkbenchModelConfig.Compaction compaction = parseCompaction(root, defaultCompaction);
        return new WorkbenchModelConfig(toolOutput, compaction);
    }

    private WorkbenchModelConfig.ToolOutput parseToolOutput(JSONObject root,
            WorkbenchModelConfig.ToolOutput defaults) {
        JSONObject nested = root.getJSONObject("toolOutput");
        int maxCharsPerResult = intValue(nested, root, "maxCharsPerResult",
            defaults.getMaxCharsPerResult());
        int keepHead = intValue(nested, root, "keepHeadChars", defaults.getKeepHeadChars());
        int keepTail = intValue(nested, root, "keepTailChars", defaults.getKeepTailChars());
        long maxCharsPerRun = longValue(nested, root, "maxCharsPerRun", defaults.getMaxCharsPerRun());
        double maxResultRatio = doubleValue(nested, root, "maxResultTokenRatio",
            defaults.getMaxResultTokenRatio());
        double maxRunRatio = doubleValue(nested, root, "maxRunTokenRatio",
            defaults.getMaxRunTokenRatio());
        double softRatio = doubleValue(nested, root, "softDegradeRatio",
            defaults.getSoftDegradeRatio());
        int softMaxChars = intValue(nested, root, "softMaxCharsPerResult",
            defaults.getSoftMaxCharsPerResult());
        double softResultRatio = doubleValue(nested, root, "softMaxResultTokenRatio",
            defaults.getSoftMaxResultTokenRatio());

        if (maxCharsPerResult <= 0) {
            return defaults;
        }
        // 头尾保留长度不合法时按比例收敛，避免整份配置回退
        if (keepHead < 0 || keepTail < 0 || keepHead + keepTail >= maxCharsPerResult) {
            keepHead = maxCharsPerResult * 2 / 5;
            keepTail = maxCharsPerResult / 5;
        }
        if (maxCharsPerRun <= 0) {
            maxCharsPerRun = defaults.getMaxCharsPerRun();
        }
        maxResultRatio = validRatio(maxResultRatio) ? maxResultRatio : defaults.getMaxResultTokenRatio();
        maxRunRatio = validRatio(maxRunRatio) ? maxRunRatio : defaults.getMaxRunTokenRatio();
        softRatio = validRatio(softRatio) ? softRatio : defaults.getSoftDegradeRatio();
        if (softRatio >= maxRunRatio) {
            softRatio = Math.max(0.01, maxRunRatio * 0.6);
        }
        softResultRatio = validRatio(softResultRatio)
            ? softResultRatio : defaults.getSoftMaxResultTokenRatio();
        if (softMaxChars <= 0 || softMaxChars > maxCharsPerResult) {
            softMaxChars = Math.min(defaults.getSoftMaxCharsPerResult(), maxCharsPerResult);
        }
        try {
            return new WorkbenchModelConfig.ToolOutput(maxCharsPerResult, keepHead, keepTail,
                maxCharsPerRun, maxResultRatio, maxRunRatio, softRatio, softMaxChars, softResultRatio);
        } catch (IllegalArgumentException e) {
            log.warn("模型工具输出预算配置非法，回退默认值: {}", e.getMessage());
            return defaults;
        }
    }

    private WorkbenchModelConfig.Compaction parseCompaction(JSONObject root,
            WorkbenchModelConfig.Compaction defaults) {
        JSONObject nested = root.getJSONObject("contextCompaction");
        boolean enabled = boolValue(nested, root, "enabled", defaults.isEnabled());
        double trigger = doubleValue(nested, root, "triggerRatio", defaults.getTriggerRatio());
        double target = doubleValue(nested, root, "targetRatio", defaults.getTargetRatio());
        double hard = doubleValue(nested, root, "hardCeilingRatio", defaults.getHardCeilingRatio());
        int keep = intValue(nested, root, "keepRecentToolPairs", defaults.getKeepRecentToolPairs());
        int maxCompactions = intValue(nested, root, "maxCompactionsPerRun",
            defaults.getMaxCompactionsPerRun());
        int summaryChars = intValue(nested, root, "summaryMaxChars", defaults.getSummaryMaxChars());
        try {
            return new WorkbenchModelConfig.Compaction(enabled, trigger, target, hard, keep,
                maxCompactions, summaryChars);
        } catch (IllegalArgumentException e) {
            log.warn("模型上下文压缩配置非法，回退默认值: {}", e.getMessage());
            return defaults;
        }
    }

    private JSONObject parseJson(String configJson) {
        if (StrUtil.isBlank(configJson)) {
            return null;
        }
        try {
            return JSONUtil.parseObj(configJson);
        } catch (Exception e) {
            log.debug("解析模型工作模式预算配置失败: {}", e.getMessage());
            return null;
        }
    }

    /** 优先读取嵌套节点，其次读取根节点的扁平别名。 */
    private int intValue(JSONObject nested, JSONObject root, String key, int fallback) {
        Integer value = nested == null ? null : nested.getInt(key);
        if (value == null) {
            value = root.getInt(key);
        }
        return value == null ? fallback : value;
    }

    private long longValue(JSONObject nested, JSONObject root, String key, long fallback) {
        Long value = nested == null ? null : nested.getLong(key);
        if (value == null) {
            value = root.getLong(key);
        }
        return value == null ? fallback : value;
    }

    private double doubleValue(JSONObject nested, JSONObject root, String key, double fallback) {
        Double value = nested == null ? null : nested.getDouble(key);
        if (value == null) {
            value = root.getDouble(key);
        }
        return value == null ? fallback : value;
    }

    private boolean boolValue(JSONObject nested, JSONObject root, String key, boolean fallback) {
        Boolean value = nested == null ? null : nested.getBool(key);
        if (value == null) {
            value = root.getBool(key);
        }
        return value == null ? fallback : value;
    }

    private static boolean validRatio(double value) {
        return value > 0 && value < 1;
    }
}
