package com.wanji.know.schedule;

import com.wanji.know.service.IAiDictWordService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class ScheduleTask {

    @Autowired
    private IAiDictWordService dictWordService;

    @Scheduled(cron = "0 */30 * * * ?")
    public void monitorThreadPool() {
        log.info("开始执行定时任务...");
        // 1. 查询需要处理的原始数据
        /*List<AiData> aiDataList = aiDataService.selectAiDataList(null);
        // 声明为final，引用不可变
        final List<AiDictWord> dictWordList = new ArrayList<>();

        // 2. 解析AiData，组装待处理的AiDictWord列表
        aiDataList.forEach(aiData -> {
            JSONArray tags = JSONArray.parseArray(aiData.getTags());
            for (Object tag : tags) {
                String word = tag.toString().trim();
                if (word.isEmpty()) {
                    continue;
                }
                AiDictWord aiDictWord = new AiDictWord();
                aiDictWord.setIndexName(String.valueOf(aiData.getKnowId()));
                aiDictWord.setWord(word);
                aiDictWord.setType(1);
                dictWordList.add(aiDictWord);
            }
        });

        // ========== 适配final的去重逻辑：不重新赋值，而是清空后重新添加去重数据 ==========
        if (!dictWordList.isEmpty()) {
            // 1. 先通过Map去重
            Map<String, AiDictWord> distinctMap = new LinkedHashMap<>();
            dictWordList.forEach(dictWord -> {
                String key = dictWord.getIndexName() + "_" + dictWord.getWord();
                distinctMap.putIfAbsent(key, dictWord);
            });
            // 2. 清空原final集合，再添加去重后的数据（引用不变，仅修改元素）
            dictWordList.clear();
            dictWordList.addAll(distinctMap.values());
        }

        // 3. 核心逻辑：按(indexName, word)判断新增/更新（后续逻辑无变化）
        if (!dictWordList.isEmpty()) {
            Map<String, Set<String>> indexWordMap = new HashMap<>();
            dictWordList.forEach(dictWord -> {
                indexWordMap.computeIfAbsent(dictWord.getIndexName(), k -> new HashSet<>())
                        .add(dictWord.getWord());
            });

            LambdaQueryWrapper<AiDictWord> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.in(AiDictWord::getIndexName, indexWordMap.keySet())
                    .and(wrapper -> {
                        for (Map.Entry<String, Set<String>> entry : indexWordMap.entrySet()) {
                            String indexName = entry.getKey();
                            Set<String> words = entry.getValue();
                            wrapper.or(w -> w.eq(AiDictWord::getIndexName, indexName)
                                    .in(AiDictWord::getWord, words));
                        }
                    });
            List<AiDictWord> existDictWords = dictWordService.list(queryWrapper);

            Map<String, AiDictWord> existMap = existDictWords.stream()
                    .collect(Collectors.toMap(
                            dw -> dw.getIndexName() + "_" + dw.getWord(),
                            dw -> dw,
                            (k1, k2) -> k1
                    ));

            List<AiDictWord> toAddList = new ArrayList<>();
            List<AiDictWord> toUpdateList = new ArrayList<>();

            dictWordList.forEach(dictWord -> {
                String key = dictWord.getIndexName() + "_" + dictWord.getWord();
                AiDictWord existDictWord = existMap.get(key);
                if (existDictWord == null) {
                    toAddList.add(dictWord);
                } else {
                    existDictWord.setWord(dictWord.getWord());
                    existDictWord.setType(1);
                    toUpdateList.add(existDictWord);
                }
            });

            if (!toAddList.isEmpty()) {
                dictWordService.saveBatch(toAddList);
            }
            if (!toUpdateList.isEmpty()) {
                dictWordService.updateBatchById(toUpdateList);
            }
        }
        log.info("词库同步处理完成：{}", dictWordList.size());*/
    }


}
