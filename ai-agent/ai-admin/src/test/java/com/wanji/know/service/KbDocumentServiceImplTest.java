package com.wanji.know.service;

import com.wanji.WanjiApplication;
import com.wanji.common.exception.base.BaseException;
import com.wanji.know.domain.KbDocument;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = WanjiApplication.class)
@DisplayName("知识库文档服务集成测试（适配ServiceImpl）")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Slf4j
class KbDocumentServiceImplTest {

    @Autowired
    private IKbDocumentService kbDocumentService;

    @Autowired
    private IKnowledgeBaseService knowledgeBaseService;

    private Long testKbId;
    private KbDocument testDocument1;
    private KbDocument testDocument2;
    private KbDocument testDocument3;

    @BeforeEach
    void setUp() {
        // 生成唯一测试知识库 ID
        testKbId = System.currentTimeMillis();
        // 创建测试知识库索引
        knowledgeBaseService.createKnowledgeBase(testKbId);

        // 初始化测试文档（补充tags字段，适配标签搜索逻辑）
        testDocument1 = new KbDocument();
        testDocument1.setContent("Java是一种广泛使用的面向对象编程语言，具有跨平台特性。");

        testDocument2 = new KbDocument();
        testDocument2.setContent("Spring是企业级Java应用开发的首选框架，提供了依赖注入和面向切面编程等特性。");

        testDocument3 = new KbDocument();
        testDocument3.setContent("Elasticsearch是一个分布式搜索和分析引擎，基于Lucene构建。");
    }

    @AfterEach
    void tearDown() {
        // 清理测试数据
        try {
            knowledgeBaseService.deleteKnowledgeBase(testKbId);
            log.debug("已清理测试知识库: {}", testKbId);
        } catch (Exception e) {
            log.error("清理测试知识库失败: {}", e.getMessage());
        }
    }

    // ========== 新增测试（适配 saveDocument 逻辑） ==========
    @Test
    @Order(1)
    @DisplayName("保存文档-参数合法-成功保存并返回ID")
    void saveDocument_ValidParams_ShouldReturnDocId() throws InterruptedException {
        // When
        String savedId = kbDocumentService.saveDocument(testKbId, testDocument1).getId();
        Thread.sleep(1000); // 等待ES刷新

        // Then
        assertNotNull(savedId, "保存文档应返回非空ID");
        assertEquals(savedId, testDocument1.getId(), "文档对象应回写ID");

        Optional<KbDocument> foundDoc = kbDocumentService.findById(testKbId, savedId);
        assertTrue(foundDoc.isPresent(), "应查询到已保存的文档");
        assertEquals(testDocument1.getContent(), foundDoc.get().getContent(), "文档内容应一致");
    }

    @Test
    @Order(2)
    @DisplayName("保存文档-知识库ID为空-抛出IllegalArgumentException")
    void saveDocument_NullKbId_ShouldThrowIllegalArgumentException() {
        // When & Then
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> kbDocumentService.saveDocument(null, testDocument1));
        assertEquals("知识库 ID不能为空", exception.getMessage());
    }

    @Test
    @Order(3)
    @DisplayName("保存文档-文档为空-抛出IllegalArgumentException")
    void saveDocument_NullDoc_ShouldThrowIllegalArgumentException() {
        // When & Then
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> kbDocumentService.saveDocument(testKbId, null));
        assertEquals("待保存文档不能为空", exception.getMessage());
    }

    @Test
    @Order(4)
    @DisplayName("保存文档-ES异常-抛出BaseException")
    void saveDocument_EsError_ShouldThrowBaseException() {
        // Given：传入无效的知识库ID（假设不存在的索引会触发ES异常）
        Long invalidKbId = -999999L;
        KbDocument doc = new KbDocument();
        doc.setContent("测试内容");

        // When & Then
        BaseException exception = assertThrows(BaseException.class,
                () -> kbDocumentService.saveDocument(invalidKbId, doc));
        assertTrue(exception.getMessage().contains("文档保存至 Elasticsearch失败"));
    }

    // ========== 删除测试（适配 deleteById/deleteByIds 逻辑） ==========
    @Test
    @Order(5)
    @DisplayName("删除文档-文档存在-删除成功")
    void deleteById_DocExists_ShouldDeleteSuccessfully() throws InterruptedException {
        // Given
        String savedId = kbDocumentService.saveDocument(testKbId, testDocument1).getId();
        Thread.sleep(1000);
        assertTrue(kbDocumentService.findById(testKbId, savedId).isPresent(), "删除前文档应存在");

        // When
        kbDocumentService.deleteById(testKbId, savedId);
        Thread.sleep(1000);

        // Then
        assertFalse(kbDocumentService.findById(testKbId, savedId).isPresent(), "删除后文档应不存在");
    }

    @Test
    @Order(6)
    @DisplayName("批量删除文档-多个ID-删除成功")
    void deleteByIds_MultipleIds_ShouldDeleteAll() throws InterruptedException {
        // Given
        String id1 = kbDocumentService.saveDocument(testKbId, testDocument1).getId();
        String id2 = kbDocumentService.saveDocument(testKbId, testDocument2).getId();
        String id3 = kbDocumentService.saveDocument(testKbId, testDocument3).getId();
        Thread.sleep(1000);
        assertEquals(3, kbDocumentService.findAll(testKbId).size(), "初始应保存3个文档");

        // When
        kbDocumentService.deleteByIds(testKbId, Arrays.asList(id1, id2));
        Thread.sleep(1000);

        // Then
        List<KbDocument> remainingDocs = kbDocumentService.findAll(testKbId);
        assertEquals(1, remainingDocs.size(), "应剩余1个文档");
        assertEquals(id3, remainingDocs.get(0).getId(), "剩余文档应为testDocument3");
    }

    @Test
    @Order(7)
    @DisplayName("批量删除文档-空列表-无操作")
    void deleteByIds_EmptyList_ShouldDoNothing() throws InterruptedException {
        // Given
        String savedId = kbDocumentService.saveDocument(testKbId, testDocument1).getId();
        Thread.sleep(1000);
        assertTrue(kbDocumentService.findById(testKbId, savedId).isPresent(), "删除前文档应存在");

        // When
        kbDocumentService.deleteByIds(testKbId, List.of());

        // Then
        assertTrue(kbDocumentService.findById(testKbId, savedId).isPresent(), "文档应仍存在");
    }

    // ========== 更新测试（适配 updateDocument 逻辑） ==========
    @Test
    @Order(8)
    @DisplayName("更新文档-ID非空-覆盖更新成功")
    void updateDocument_ValidId_ShouldUpdateSuccessfully() throws InterruptedException {
        // Given
        String savedId = kbDocumentService.saveDocument(testKbId, testDocument1).getId();
        Thread.sleep(1000);

        // When：修改内容和标签
        testDocument1.setId(savedId);
        testDocument1.setContent("更新后的Java内容：Java 17新增了密封类特性");
        kbDocumentService.updateDocument(testKbId, testDocument1);
        Thread.sleep(1000);

        // Then
        Optional<KbDocument> updatedDoc = kbDocumentService.findById(testKbId, savedId);
        assertTrue(updatedDoc.isPresent(), "更新后文档应存在");
        assertEquals("更新后的Java内容：Java 17新增了密封类特性", updatedDoc.get().getContent(), "内容应更新");
    }

    @Test
    @Order(9)
    @DisplayName("更新文档-ID为空-抛出IllegalArgumentException")
    void updateDocument_NullId_ShouldThrowIllegalArgumentException() {
        // Given
        KbDocument docWithoutId = new KbDocument();
        docWithoutId.setContent("无ID文档");

        // When & Then
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> kbDocumentService.updateDocument(testKbId, docWithoutId));
        assertEquals("更新文档时 ID 不能为空", exception.getMessage());
    }

    // ========== 查询测试（适配 findById/findAll 逻辑） ==========
    @Test
    @Order(10)
    @DisplayName("根据ID查询-文档存在-返回Optional[KbDocument]")
    void findById_DocExists_ShouldReturnOptionalDoc() throws InterruptedException {
        // Given
        String savedId = kbDocumentService.saveDocument(testKbId, testDocument1).getId();
        Thread.sleep(1000);

        // When
        Optional<KbDocument> foundDoc = kbDocumentService.findById(testKbId, savedId);

        // Then
        assertTrue(foundDoc.isPresent());
        assertEquals(savedId, foundDoc.get().getId());
    }

    @Test
    @Order(11)
    @DisplayName("根据ID查询-文档不存在-返回Empty Optional")
    void findById_DocNotExists_ShouldReturnEmpty() {
        // When
        Optional<KbDocument> foundDoc = kbDocumentService.findById(testKbId, "non-existent-id");

        // Then
        assertFalse(foundDoc.isPresent());
    }

    @Test
    @Order(12)
    @DisplayName("查询所有文档-多个文档-返回完整列表")
    void findAll_MultipleDocs_ShouldReturnAll() throws InterruptedException {
        // Given
        kbDocumentService.saveDocument(testKbId, testDocument1);
        kbDocumentService.saveDocument(testKbId, testDocument2);
        kbDocumentService.saveDocument(testKbId, testDocument3);
        Thread.sleep(1000);

        // When
        List<KbDocument> allDocs = kbDocumentService.findAll(testKbId);

        // Then
        assertNotNull(allDocs);
        assertEquals(3, allDocs.size());
    }

    @Test
    @Order(19)
    @DisplayName("保存文档")
    void saveDocument() {
        Long kbId = 1767949273998L;
        KbDocument testDocument = new KbDocument();
        testDocument.setContent("Java是一种广泛使用的面向对象编程语言，具有跨平台特性。");
        String savedId = kbDocumentService.saveDocument(kbId, testDocument).getId();
        log.info("保存文档成功，文档ID为：{}", savedId);
    }
}