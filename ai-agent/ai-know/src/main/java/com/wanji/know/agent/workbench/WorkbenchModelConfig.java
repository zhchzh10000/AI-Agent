package com.wanji.know.agent.workbench;

/**
 * 单个对话模型的工作模式预算配置。
 *
 * <p>可在「模型管理 → 配置 JSON」中通过 {@code toolOutput} / {@code contextCompaction}
 * 覆盖全局默认值；未配置的字段回退到 {@link WorkbenchProperties}。</p>
 */
public record WorkbenchModelConfig(ToolOutput toolOutput, Compaction compaction) {

    /**
     * 工具输出预算。单结果与单轮均按 token 比例 + 字符绝对上限双重约束。
     */
    public record ToolOutput(
            int maxCharsPerResult,
            int keepHeadChars,
            int keepTailChars,
            long maxCharsPerRun,
            double maxResultTokenRatio,
            double maxRunTokenRatio,
            double softDegradeRatio,
            int softMaxCharsPerResult,
            double softMaxResultTokenRatio) {

        public ToolOutput {
            if (maxCharsPerResult <= 0 || maxCharsPerRun <= 0 || softMaxCharsPerResult <= 0) {
                throw new IllegalArgumentException("工具输出字符预算必须大于 0");
            }
            if (keepHeadChars < 0 || keepTailChars < 0
                    || keepHeadChars + keepTailChars >= maxCharsPerResult) {
                throw new IllegalArgumentException("工具输出 keepHead + keepTail 必须小于 maxCharsPerResult");
            }
            if (!validRatio(maxResultTokenRatio) || !validRatio(maxRunTokenRatio)
                    || !validRatio(softDegradeRatio) || !validRatio(softMaxResultTokenRatio)) {
                throw new IllegalArgumentException("工具输出 token 比例必须位于 0~1 之间");
            }
        }

        public static ToolOutput from(WorkbenchProperties.ToolOutput source) {
            return new ToolOutput(
                source.getMaxCharsPerResult(), source.getKeepHeadChars(), source.getKeepTailChars(),
                source.getMaxCharsPerRun(), source.getMaxResultTokenRatio(), source.getMaxRunTokenRatio(),
                source.getSoftDegradeRatio(), source.getSoftMaxCharsPerResult(),
                source.getSoftMaxResultTokenRatio());
        }

        public int getMaxCharsPerResult() {
            return maxCharsPerResult;
        }

        public int getKeepHeadChars() {
            return keepHeadChars;
        }

        public int getKeepTailChars() {
            return keepTailChars;
        }

        public long getMaxCharsPerRun() {
            return maxCharsPerRun;
        }

        public double getMaxResultTokenRatio() {
            return maxResultTokenRatio;
        }

        public double getMaxRunTokenRatio() {
            return maxRunTokenRatio;
        }

        public double getSoftDegradeRatio() {
            return softDegradeRatio;
        }

        public int getSoftMaxCharsPerResult() {
            return softMaxCharsPerResult;
        }

        public double getSoftMaxResultTokenRatio() {
            return softMaxResultTokenRatio;
        }
    }

    /**
     * 工具循环上下文压缩参数。
     */
    public record Compaction(
            boolean enabled,
            double triggerRatio,
            double targetRatio,
            double hardCeilingRatio,
            int keepRecentToolPairs,
            int maxCompactionsPerRun,
            int summaryMaxChars) {

        public Compaction {
            if (triggerRatio <= 0 || triggerRatio >= 1 || targetRatio <= 0
                    || targetRatio >= triggerRatio || hardCeilingRatio < targetRatio
                    || hardCeilingRatio > 1) {
                throw new IllegalArgumentException("上下文压缩比例配置不合法");
            }
            if (keepRecentToolPairs < 1 || maxCompactionsPerRun < 0 || summaryMaxChars <= 0) {
                throw new IllegalArgumentException("上下文压缩次数/保留组数/摘要长度配置不合法");
            }
        }

        public static Compaction from(WorkbenchProperties.ContextCompaction source) {
            return new Compaction(source.isEnabled(), source.getTriggerRatio(), source.getTargetRatio(),
                source.getHardCeilingRatio(), source.getKeepRecentToolPairs(),
                source.getMaxCompactionsPerRun(), source.getSummaryMaxChars());
        }

        public boolean isEnabled() {
            return enabled;
        }

        public double getTriggerRatio() {
            return triggerRatio;
        }

        public double getTargetRatio() {
            return targetRatio;
        }

        public double getHardCeilingRatio() {
            return hardCeilingRatio;
        }

        public int getKeepRecentToolPairs() {
            return keepRecentToolPairs;
        }

        public int getMaxCompactionsPerRun() {
            return maxCompactionsPerRun;
        }

        public int getSummaryMaxChars() {
            return summaryMaxChars;
        }
    }

    private static boolean validRatio(double value) {
        return value > 0 && value < 1;
    }
}
