package com.wanji.know.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 智能体打分统计 DTO（试运营）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentScoreStatsDTO {
    /** 6分以下(1-5)数量 */
    private Integer below6;
    /** 6-8分数量 */
    private Integer range6to8;
    /** 9-10分数量 */
    private Integer range9to10;
    /** 总询问次数（时间范围内该智能体的 user 消息数） */
    private Long totalQueries;
    /** 使用率：该部门有提问的用户数/该部门总人数，0-1 */
    private Double usageRate;
    /** 一次解决率：未重新生成的 assistant 消息占比，0-1 */
    private Double onceResolvedRate;
    /** 联网评分分布：used_web_search=1 的 below6/range6to8/range9to10 */
    private ScoreDistribution webSearchScore;
    /** 知识库评分分布：used_web_search=0/null 的 below6/range6to8/range9to10 */
    private ScoreDistribution knowledgeBaseScore;

    /** MyBatis 映射用，不序列化到 JSON */
    @JsonIgnore
    private Integer wsBelow6;
    @JsonIgnore
    private Integer wsRange6to8;
    @JsonIgnore
    private Integer wsRange9to10;
    @JsonIgnore
    private Integer kbBelow6;
    @JsonIgnore
    private Integer kbRange6to8;
    @JsonIgnore
    private Integer kbRange9to10;

    /** 评分分布子结构 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScoreDistribution {
        private Integer below6;
        private Integer range6to8;
        private Integer range9to10;
    }
}
