package com.wanji.know.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.domain.AiDictWord;

import java.util.List;

public interface IAiDictWordService extends IService<AiDictWord> {
    List<String> getWords(String indexName, Integer type);

    List<AiDictWord> findAll(AiDictWord dictWord);
}
