package com.wanji.know.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.domain.AiExternalChannel;

public interface IAiExternalChannelService extends IService<AiExternalChannel> {

    IPage<AiExternalChannel> selectChannelPage(IPage<AiExternalChannel> page, AiExternalChannel query);

    void changeStatus(Long id, String status);

    /**
     * 保存或更新后同步飞书长连接
     */
    void syncFeishuRuntime(Long id);
}
