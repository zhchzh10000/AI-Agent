package com.wanji.know.mapper;

import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * 联网检索用量 Mapper
 */
@Repository
public interface AiWebSearchUsageMapper {

    void upsertIncrement(@Param("userId") Long userId, @Param("yearMonth") String yearMonth);

    Integer selectUsageCount(@Param("userId") Long userId, @Param("yearMonth") String yearMonth);
}
