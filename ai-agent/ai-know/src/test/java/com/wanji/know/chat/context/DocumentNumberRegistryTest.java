package com.wanji.know.chat.context;

import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.model.ModelManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("全轮知识库文档编号表")
class DocumentNumberRegistryTest {

    private ChatContextAssembler assembler;
    private ChatTurnConfig config;

    @BeforeEach
    void setUp() {
        config = new ChatTurnConfig();
        ModelManager modelManager = mock(ModelManager.class);
        when(modelManager.getChatModelMaxContextChars(any())).thenReturn(100_000);
        assembler = new ChatContextAssembler(config, modelManager, mock(ChatTokenEstimator.class));
    }

    @Test
    @DisplayName("跨步骤编号连续，重复文档复用首次编号")
    void numbersAreGlobalAcrossBlocks() {
        DocumentNumberRegistry registry = new DocumentNumberRegistry();
        KbDocumentResponse docA = doc("文档A", "知识库内容一：这是第一篇文档的正文。");
        KbDocumentResponse docB = doc("文档B", "知识库内容二：这是第二篇文档的正文。");

        String block1 = assembler.buildRetrievalContextBlock(
                null, List.of(docA), List.of(), List.of(), 1L, 0, 0, null, registry);
        String block2 = assembler.buildRetrievalContextBlock(
                null, List.of(docB, docA), List.of(), List.of(), 1L, 0, 0, null, registry);

        assertTrue(block1.contains("【文档1】文档A"), block1);
        assertFalse(block1.contains("【文档2】"), block1);
        assertTrue(block2.contains("【文档2】文档B"), block2);
        // 跨步骤重复文档复用编号 1，不会拿到新编号
        assertTrue(block2.contains("【文档1】文档A"), block2);

        assertEquals(2, registry.size());
        assertEquals(List.of(docA, docB), registry.ordered());
    }

    @Test
    @DisplayName("预算截断的文档不占用编号")
    void truncatedDocumentsDoNotOccupyNumbers() {
        // 把参考资料预算压到 100 字符，正文段必然放不下
        config.setKbBudgetMaxChars(100);
        config.setKbBudgetChars(0);
        DocumentNumberRegistry registry = new DocumentNumberRegistry();
        KbDocumentResponse docA = doc("文档A", "这是一段很长很长的正文，用于触发预算截断。".repeat(20));

        String block = assembler.buildRetrievalContextBlock(
                null, List.of(docA), List.of(), List.of(), 1L, 0, 0, null, registry);

        assertFalse(block.contains("【文档1】"), block);
        assertEquals(0, registry.size());
        assertNull(registry.numberOrNull(docA));
    }

    @Test
    @DisplayName("网页原文中的引用标记在拼入 prompt 前被剥离，年份不误伤")
    void sanitizesWebCitationMarkers() {
        assertEquals("参考与和[2024]", ChatContextAssembler.sanitizeWebTextForPrompt("参考[1]与【2】和[2024]"));
        assertEquals("", ChatContextAssembler.sanitizeWebTextForPrompt(null));
    }

    @Test
    @DisplayName("联网感知的溯源规则：纯知识库文本不变，联网时追加补充条款")
    void sentenceCiteRuleAddsWebClauseOnlyWhenNeeded() {
        String kbOnly = ChatContextAssembler.buildSentenceCiteRule(false);
        String withWeb = ChatContextAssembler.buildSentenceCiteRule(true);

        assertFalse(kbOnly.contains("联网材料补充规则"));
        assertTrue(withWeb.contains("联网材料补充规则"));
        assertTrue(withWeb.startsWith(kbOnly));
    }

    @Test
    @DisplayName("编号表判重口径与 dedupeDocuments 一致")
    void registryUsesSameDedupeRuleAsAssembler() {
        DocumentNumberRegistry registry = new DocumentNumberRegistry();
        String sharedPrefix = "头".repeat(150);
        KbDocumentResponse first = doc("文档A", sharedPrefix + "甲");
        KbDocumentResponse second = doc("文档B", sharedPrefix + "乙");

        assertEquals(1, registry.register(first));
        assertEquals(1, registry.register(second));
        assertEquals(1, registry.size());
        assertNotNull(registry.numberOrNull(second));
    }

    private static KbDocumentResponse doc(String title, String content) {
        KbDocumentResponse d = new KbDocumentResponse();
        d.setTitle(title);
        d.setContent(content);
        d.setDocumentId(1L);
        d.setPageNumber(1);
        return d;
    }
}
