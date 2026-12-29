package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.know.domain.AiDictWord;
import com.wanji.know.mapper.AiDictWordMapper;
import com.wanji.know.service.IAiDictWordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
@Slf4j
public class AiDictWordServiceImpl extends ServiceImpl<AiDictWordMapper, AiDictWord> implements IAiDictWordService {


    @Override
    public List<String> getWords(String indexName, Integer type) {
        return this.list(new LambdaQueryWrapper<AiDictWord>()
                        .eq(AiDictWord::getIndexName, indexName)
                        .eq(AiDictWord::getType, type))
                .stream()
                .map(AiDictWord::getWord)
                .collect(Collectors.toList());
    }

    @Override
    public List<AiDictWord> findAll(AiDictWord dictWord) {
        return this.list(new LambdaQueryWrapper<AiDictWord>()
                .eq(StrUtil.isNotBlank(dictWord.getIndexName()), AiDictWord::getIndexName, dictWord.getIndexName())
                .eq(StrUtil.isNotBlank(dictWord.getWord()), AiDictWord::getWord, dictWord.getWord())
                .eq(dictWord.getType() != null, AiDictWord::getType, dictWord.getType()));
    }
}
