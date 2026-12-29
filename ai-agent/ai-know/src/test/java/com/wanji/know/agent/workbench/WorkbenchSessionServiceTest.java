package com.wanji.know.agent.workbench;

import com.wanji.know.dto.response.DocumentReference;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorkbenchSessionServiceTest {

    @Test
    void parsesKbAndWebReferences() {
        String json = """
            [
              {"documentId":"123","documentName":"设备手册","snippet":"吸嘴脏","pageNumber":2,"sourceType":"kb"},
              {"documentName":"新闻标题","url":"https://example.com/a","snippet":"摘要","sourceType":"web"}
            ]
            """;

        List<DocumentReference> refs = WorkbenchSessionService.parseReferencesJson(json);

        assertEquals(2, refs.size());
        assertEquals("123", refs.get(0).getDocumentId());
        assertEquals("设备手册", refs.get(0).getDocumentName());
        assertEquals("kb", refs.get(0).getSourceType());
        assertEquals("新闻标题", refs.get(1).getDocumentName());
        assertEquals("https://example.com/a", refs.get(1).getUrl());
        assertEquals("web", refs.get(1).getSourceType());
    }

    @Test
    void parsesSnakeCaseReferences() {
        String json = "[{\"document_id\":\"9\",\"document_name\":\"旧字段文档\",\"source_type\":\"kb\"}]";

        List<DocumentReference> refs = WorkbenchSessionService.parseReferencesJson(json);

        assertEquals(1, refs.size());
        assertEquals("9", refs.get(0).getDocumentId());
        assertEquals("旧字段文档", refs.get(0).getDocumentName());
    }

    @Test
    void returnsEmptyForBlankOrInvalidJson() {
        assertEquals(0, WorkbenchSessionService.parseReferencesJson(null).size());
        assertEquals(0, WorkbenchSessionService.parseReferencesJson("").size());
        assertEquals(0, WorkbenchSessionService.parseReferencesJson("not-json").size());
    }
}
