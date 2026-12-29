package com.wanji.know.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface AiKnowledgeShareDeptMapper {

    int deleteByKnowledgeId(@Param("knowledgeId") Long knowledgeId);

    int insertBatch(@Param("knowledgeId") Long knowledgeId, @Param("deptIds") List<Long> deptIds);

    List<Long> selectDeptIdsByKnowledgeId(@Param("knowledgeId") Long knowledgeId);

    List<Long> selectKnowledgeIdsSharedToDept(@Param("deptId") Long deptId);
}
