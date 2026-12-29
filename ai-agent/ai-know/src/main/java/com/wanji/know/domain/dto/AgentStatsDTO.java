package com.wanji.know.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 智能体统计 DTO
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentStatsDTO {
    /** 总询问次数（当前请求时间区间内） */
    private Long totalQueryCount;
    /**
     * 区间内整体使用率（0~1）：区间去重提问人数 / 部门（或全系统）有效用户数，与智能体卡片单段口径一致
     */
    private Double periodUsageRate;
    /** 每日统计 */
    private List<DailyStats> dailyStats;
    /** 智能体列表及各自询问数 */
    private List<AgentQueryCount> agentList;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyStats {
        private String date;
        private Integer queryCount;
        private Integer likeCount;
        private Integer dislikeCount;
        private Double usageRate;
        private Double onceResolvedRate;
        /** assistant 消息数，用于判断该日是否有数据（仅在有数据时参与平均一次解决率计算） */
        private Integer totalAssistant;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentQueryCount {
        private Long id;
        private String name;
        private Integer queryCount;
    }
}
