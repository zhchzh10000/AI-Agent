package com.wanji.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.system.domain.SysApiKey;
import com.wanji.system.domain.dto.CreateApiKeyDto;

public interface ISysApiKeyService extends IService<SysApiKey> {

    String generate(CreateApiKeyDto apiKeyDto);
}
