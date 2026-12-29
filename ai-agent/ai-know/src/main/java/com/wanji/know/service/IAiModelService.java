package com.wanji.know.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.domain.AiModel;
import com.wanji.know.dto.response.AiModelChatSummaryVo;

import java.util.List;

/**
 * AI 模型管理 Service 接口
 *
 * @author wanji
 * @date 2026-02-11
 */
public interface IAiModelService extends IService<AiModel> {

    /**
     * 分页查询模型列表
     *
     * @param aiModel 查询条件
     * @return 分页结果
     */
    IPage<AiModel> selectModelList(IPage<AiModel> page, AiModel aiModel);

    /**
     * 切换模型状态（开启/关闭）。同类型允许多条同时开启，由 {@link com.wanji.know.model.ModelManager} 加载为多路缓存。
     *
     * @param id     模型ID
     * @param status 目标状态 0-关闭 1-开启
     */
    void changeStatus(Long id, String status);

    /**
     * 已启用对话模型摘要列表（按 id 升序），供智能体卡片等展示，不含密钥。
     */
    List<AiModelChatSummaryVo> listEnabledChatSummaries();
}
