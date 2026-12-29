package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiWebSearchDeptConfig;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * 联网检索部门配置 Mapper
 */
@Repository
public interface AiWebSearchDeptConfigMapper extends BaseMapper<AiWebSearchDeptConfig> {

    AiWebSearchDeptConfig selectByDeptId(@Param("deptId") Long deptId);
}
