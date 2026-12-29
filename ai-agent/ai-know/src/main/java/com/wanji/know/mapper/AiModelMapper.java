package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiModel;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * AI 模型管理 Mapper 接口
 *
 * @author wanji
 * @date 2026-02-11
 */
@Repository
public interface AiModelMapper extends BaseMapper<AiModel> {

    /**
     * 查询指定类型下单条开启的模型（多用于兼容；同类型多条开启时顺序未定义，优先用 {@link #selectEnabledListByModelType}）
     */
    AiModel selectEnabledByModelType(@Param("modelType") String modelType);

    /**
     * 查询指定类型下全部开启的模型，按 id 升序
     */
    List<AiModel> selectEnabledListByModelType(@Param("modelType") String modelType);
}
