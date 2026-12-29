package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiDocumentFlow;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 文档流程节点 Mapper
 */
public interface AiDocumentFlowMapper extends BaseMapper<AiDocumentFlow> {

    List<AiDocumentFlow> selectByDocumentId(@Param("documentId") Long documentId);
}
