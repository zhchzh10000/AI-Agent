package com.wanji.know.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.mapper.AiChunksMapper;
import com.wanji.know.service.IAiChunksService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiChunksServiceImpl extends ServiceImpl<AiChunksMapper, AiChunks> implements IAiChunksService {
}
