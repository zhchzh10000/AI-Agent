package com.wanji.know.service.impl;

import com.wanji.know.domain.KbDocument;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * 空操作的KbDocumentService实现
 * 用于附件解析，不实际保存到ES
 *
 * @author wanji
 * @date 2026-02-03
 */
@Component("noOpKbDocumentService")
@Slf4j
public class NoOpKbDocumentService implements IKbDocumentService {

    @Override
    public KbDocument saveDocument(Long kbId, KbDocument doc) {
        // 不保存到ES，只返回一个模拟的KbDocument对象
        // 生成一个临时的ID（使用时间戳+随机数）
        String tempId = "temp_" + System.currentTimeMillis() + "_" + (int)(Math.random() * 10000);
        doc.setId(tempId);
        log.debug("附件解析：模拟保存文档到ES（实际未保存），tempId={}", tempId);
        return doc;
    }

    @Override
    public void saveDocumentsBulk(Long kbId, List<KbDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return;
        }
        long t = System.currentTimeMillis();
        for (int i = 0; i < documents.size(); i++) {
            documents.get(i).setId("temp_" + t + "_" + i);
        }
        log.debug("附件解析：模拟批量保存 {} 条（实际未写入 ES）", documents.size());
    }

    @Override
    public Optional<KbDocument> findById(Long kbId, String docId) {
        return Optional.empty();
    }

    @Override
    public List<KbDocument> findAll(Long kbId) {
        return Collections.emptyList();
    }

    @Override
    public void deleteById(Long kbId, String docId) {
        // 空操作
    }

    @Override
    public void deleteByIds(Long kbId, List<String> docIds) {
        // 空操作
    }

    @Override
    public void updateDocument(Long kbId, KbDocument doc) {
        // 空操作
    }

    @Override
    public void refreshIndex(Long kbId) {
        // 空操作，不实际保存到ES故无需刷新
    }

    @Override
    public List<String> getTokens(List<String> indexNameList, String customAnalyzerName, String text) {
        return Collections.emptyList();
    }
}
