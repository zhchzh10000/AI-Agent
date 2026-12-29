package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiKnowledge;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * 知识库 Mapper
 *
 * @author wanji
 */
@Repository
public interface AiKnowledgeMapper extends BaseMapper<AiKnowledge> {

    /**
     * 查询知识库列表（支持部门权限 dataScope）
     */
    List<AiKnowledge> selectAiKnowledgeList(AiKnowledge aiKnowledge);

    /**
     * 批量查询各一级知识库下的可用文档数（status=enabled 且无待审核记录，按 parentId 聚合）
     *
     * @param parentIds 一级知识库 ID 列表
     * @return Map: parentId -> docCount
     */
    List<Map<String, Object>> countEnabledDocsByParentIds(@Param("parentIds") List<Long> parentIds);

    /**
     * 他部门共享知识库一级卡片（其下存在 shared=1 的二级目录）
     * @param ownerDeptId 可选，按知识库归属部门过滤
     */
    List<AiKnowledge> selectSharedKnowledgeIndex(@Param("name") String name,
                                                 @Param("currentDeptId") Long currentDeptId,
                                                 @Param("ownerDeptId") Long ownerDeptId,
                                                 @Param("orderByColumn") String orderByColumn,
                                                 @Param("isAsc") String isAsc);

    /**
     * 他部门共享一级知识库下可用文档数（shared=1 二级目录且对当前部门可见，enabled 且无待审核记录）
     */
    List<Map<String, Object>> countSharedDocsByParentIds(@Param("parentIds") List<Long> parentIds,
                                                         @Param("currentDeptId") Long currentDeptId);
}
