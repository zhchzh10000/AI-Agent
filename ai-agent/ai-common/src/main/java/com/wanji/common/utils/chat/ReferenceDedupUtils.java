package com.wanji.common.utils.chat;

import com.wanji.common.utils.StringUtils;

import java.util.*;

/**
 * 参考来源去重工具：RAG 检索可能返回同一文档的多个片段，按 documentId/attachmentId 去重，保留首次出现顺序。
 * 用于 Chat 流式下发 references 事件及持久化 references_json 前调用。
 *
 * @author wanji
 */
public class ReferenceDedupUtils {

    /**
     * 对参考来源列表去重。按 documentId、document_id、attachmentId 去重，无 ID 时按 documentName 去重。
     *
     * @param references 原始引用列表，元素为 Map，支持 documentId/document_id、documentName/document_name、attachmentId
     * @return 去重后的列表，保持首次出现顺序
     */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> deduplicate(List<?> references) {
        if (references == null || references.isEmpty()) {
            return new ArrayList<>();
        }
        Set<String> seen = new LinkedHashSet<>();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : references) {
            if (!(item instanceof Map)) continue;
            Map<String, Object> ref = (Map<String, Object>) item;
            String key = buildDedupKey(ref);
            if (seen.contains(key)) continue;
            seen.add(key);
            result.add(ref);
        }
        return result;
    }

    private static String buildDedupKey(Map<String, Object> ref) {
        Object attId = ref.get("attachmentId");
        if (attId != null && StringUtils.isNotEmpty(String.valueOf(attId))) {
            return "att:" + attId;
        }
        Object docId = ref.get("documentId");
        if (docId == null) docId = ref.get("document_id");
        if (docId != null && StringUtils.isNotEmpty(String.valueOf(docId))) {
            return "doc:" + docId;
        }
        Object name = ref.get("documentName");
        if (name == null) name = ref.get("document_name");
        return "name:" + (name != null ? String.valueOf(name).trim() : "");
    }
}
