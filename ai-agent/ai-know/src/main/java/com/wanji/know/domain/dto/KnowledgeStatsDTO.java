package com.wanji.know.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 知识库统计 DTO
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeStatsDTO {
    /** 知识库总数 */
    private Integer totalCount;
    /** 知识库列表：id, name, docCount */
    private List<KbDocCount> list;
    /** 每日录入文档/分块数 */
    private List<DailyCount> dailyDocCount;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class KbDocCount {
        private Long kbId;
        private String kbName;
        private Integer docCount;
        /** 所属部门 id（ai_knowledge.dept_id），供前端按部门联动筛选知识库列表 */
        private Long deptId;
        /** 一级目录（父级知识库）名称，供前端「一级+二级目录」回显 */
        private String parentName;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyCount {
        private String date;
        private Integer count;
    }
}
