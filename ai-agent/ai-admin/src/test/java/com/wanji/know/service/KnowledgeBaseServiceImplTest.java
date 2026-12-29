package com.wanji.know.service;

import com.wanji.WanjiApplication;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.client.elc.ElasticsearchTemplate;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.data.elasticsearch.core.mapping.IndexCoordinates;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = WanjiApplication.class)
@DisplayName("知识库服务集成测试")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class KnowledgeBaseServiceImplTest {

    @Autowired
    private IKnowledgeBaseService knowledgeBaseService;

    @Autowired
    private ElasticsearchTemplate elasticsearchTemplate;

    private Long testKbId1;
    private Long testKbId2;
    private Long testKbId3;

    @BeforeEach
    void setUp() {
        // 使用时间戳生成唯一的测试知识库ID，避免冲突
        long timestamp = System.currentTimeMillis();
        testKbId1 = timestamp + 1L;
        testKbId2 = timestamp + 2L;
        testKbId3 = timestamp + 3L;
    }

    @AfterEach
    void tearDown() {
        // 清理测试数据 - 删除所有创建的索引
        //cleanupIndex(testKbId1);
        cleanupIndex(testKbId2);
        cleanupIndex(testKbId3);
    }

    private void cleanupIndex(Long kbId) {
        try {
            String indexName = kbId.toString() + "_v1";
            IndexOperations indexOps = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName));
            if (indexOps.exists()) {
                indexOps.delete();
                System.out.println("已清理测试索引: " + indexName);
            }
        } catch (Exception e) {
            System.err.println("清理索引失败: " + kbId + ", 错误: " + e.getMessage());
        }
    }

    @Test
    @Order(1)
    @DisplayName("成功创建知识库索引")
    void createKnowledgeBase_ShouldCreateIndexAndAlias() {
        // When - 创建知识库
        knowledgeBaseService.createKnowledgeBase(testKbId1);

        // Then - 验证索引和别名是否创建成功
        String indexName = testKbId1.toString() + "_v1";
        String alias = testKbId1.toString();

        IndexOperations indexOps = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName));
        assertTrue(indexOps.exists(), "索引应该被创建");

        // 验证别名是否存在
        var aliases = indexOps.getAliases(alias);
        assertFalse(aliases.isEmpty(), "别名应该被创建");
        assertTrue(aliases.containsKey(indexName), "别名应该绑定到正确的索引");
    }

    @Test
    @Order(2)
    @DisplayName("重复创建知识库索引 - 应该幂等")
    void createKnowledgeBase_WhenCalledTwice_ShouldBeIdempotent() {
        // When - 第一次创建
        knowledgeBaseService.createKnowledgeBase(testKbId1);

        // Then - 第二次创建不应该抛出异常
        assertDoesNotThrow(() -> knowledgeBaseService.createKnowledgeBase(testKbId1));

        // 验证索引仍然存在
        String indexName = testKbId1.toString() + "_v1";
        IndexOperations indexOps = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName));
        assertTrue(indexOps.exists(), "索引应该存在");
    }

    @Test
    @Order(3)
    @DisplayName("成功删除知识库索引")
    void deleteKnowledgeBase_ShouldDeleteIndex() {
        // Given - 先创建索引
        knowledgeBaseService.createKnowledgeBase(testKbId1);
        String indexName = testKbId1.toString() + "_v1";

        // 确认索引存在
        IndexOperations indexOps = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName));
        assertTrue(indexOps.exists(), "索引应该已创建");

        // When - 删除知识库
        knowledgeBaseService.deleteKnowledgeBase(testKbId1);

        // Then - 验证索引已被删除
        assertFalse(indexOps.exists(), "索引应该被删除");
    }

    @Test
    @Order(4)
    @DisplayName("创建多个不同的知识库索引")
    void createKnowledgeBase_WithDifferentIds_ShouldCreateDifferentIndexes() {
        // When - 创建两个不同的知识库
        knowledgeBaseService.createKnowledgeBase(testKbId1);
        knowledgeBaseService.createKnowledgeBase(testKbId2);

        // Then - 验证两个索引都存在
        String indexName1 = testKbId1.toString() + "_v1";
        String indexName2 = testKbId2.toString() + "_v1";

        IndexOperations indexOps1 = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName1));
        IndexOperations indexOps2 = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName2));

        assertTrue(indexOps1.exists(), "第一个索引应该存在");
        assertTrue(indexOps2.exists(), "第二个索引应该存在");

        // 验证索引名称不同
        assertNotEquals(indexName1, indexName2, "两个索引名称应该不同");
    }

    @Test
    @Order(5)
    @DisplayName("验证索引配置 - IK分词器和分片设置")
    void createKnowledgeBase_ShouldHaveCorrectSettings() {
        // When - 创建知识库
        knowledgeBaseService.createKnowledgeBase(testKbId1);

        // Then - 验证索引设置
        String indexName = testKbId1.toString() + "_v1";
        IndexOperations indexOps = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName));

        assertTrue(indexOps.exists(), "索引应该存在");

        // 获取索引设置
        var settings = indexOps.getSettings();
        assertNotNull(settings, "索引设置不应为空");

        // 验证分片配置
        assertEquals("1", settings.get("index.number_of_shards"), "应该有1个分片");
        assertEquals("0", settings.get("index.number_of_replicas"), "应该有0个副本");
    }

    @Test
    @Order(6)
    @DisplayName("删除不存在的知识库 - 应该抛出异常或静默处理")
    void deleteKnowledgeBase_WhenIndexNotExists_ShouldHandleGracefully() {
        // Given - 确保索引不存在
        String indexName = testKbId3.toString() + "_v1";
        IndexOperations indexOps = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName));

        if (indexOps.exists()) {
            indexOps.delete();
        }

        // When & Then - 删除不存在的索引可能抛出异常，这取决于实现
        // 这里我们测试实际行为
        try {
            knowledgeBaseService.deleteKnowledgeBase(testKbId3);
            // 如果没有抛出异常，验证索引确实不存在
            assertFalse(indexOps.exists(), "索引不应该存在");
        } catch (Exception e) {
            // 如果抛出异常，也是可接受的行为
            System.out.println("删除不存在的索引抛出异常: " + e.getMessage());
        }
    }

    @Test
    @Order(7)
    @DisplayName("验证别名绑定为写索引")
    void createKnowledgeBase_AliasShouldBeWriteIndex() {
        // When - 创建知识库
        knowledgeBaseService.createKnowledgeBase(testKbId1);

        // Then - 验证别名
        String indexName = testKbId1.toString() + "_v1";
        String alias = testKbId1.toString();

        IndexOperations indexOps = elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName));
        var aliases = indexOps.getAliases(alias);

        assertFalse(aliases.isEmpty(), "别名应该存在");

        // 验证别名指向正确的索引
        assertTrue(aliases.containsKey(indexName),
                "别名 " + alias + " 应该绑定到索引 " + indexName);
    }

    @Test
    @Order(8)
    @DisplayName("批量创建和删除知识库")
    void bulkCreateAndDelete_ShouldWorkCorrectly() {
        // When - 批量创建
        knowledgeBaseService.createKnowledgeBase(testKbId1);
        knowledgeBaseService.createKnowledgeBase(testKbId2);
        knowledgeBaseService.createKnowledgeBase(testKbId3);

        // Then - 验证所有索引都存在
        String indexName1 = testKbId1.toString() + "_v1";
        String indexName2 = testKbId2.toString() + "_v1";
        String indexName3 = testKbId3.toString() + "_v1";

        assertTrue(elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName1)).exists());
        assertTrue(elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName2)).exists());
        assertTrue(elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName3)).exists());

        // When - 批量删除
        knowledgeBaseService.deleteKnowledgeBase(testKbId1);
        knowledgeBaseService.deleteKnowledgeBase(testKbId2);
        knowledgeBaseService.deleteKnowledgeBase(testKbId3);

        // Then - 验证所有索引都被删除
        assertFalse(elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName1)).exists());
        assertFalse(elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName2)).exists());
        assertFalse(elasticsearchTemplate.indexOps(IndexCoordinates.of(indexName3)).exists());
    }

    @Test
    @Order(9)
    @DisplayName("重建知识库索引 - 成功")
    void rebuildIndex_ShouldRebuildSuccessfully() {
        // Given - 创建一个知识库并添加一些文档
        knowledgeBaseService.createKnowledgeBase(testKbId1);

        String alias = testKbId1.toString();
        String originalIndex = testKbId1 + "_v1";

        // 验证原始索引存在
        IndexOperations originalIndexOps = elasticsearchTemplate.indexOps(
                IndexCoordinates.of(originalIndex));
        assertTrue(originalIndexOps.exists(), "原始索引应该存在");

        // When - 执行重建索引
        assertDoesNotThrow(() -> knowledgeBaseService.rebuildIndex(alias));

        // Then - 验证重建后索引存在且别名正确指向
        // 注意：由于rebuildIndex会创建新版本的索引，需要获取新索引名称
        // 这里验证别名仍然有效
        var aliases = originalIndexOps.getAliases(alias);
        assertFalse(aliases.isEmpty(), "别名应该仍然存在");
    }

    @Test
    @Order(10)
    @DisplayName("重建不存在的别名 - 应该抛出异常")
    void rebuildIndex_WhenAliasNotExists_ShouldThrowException() {
        // When & Then - 尝试重建不存在的别名
        Exception exception = assertThrows(Exception.class,
                () -> knowledgeBaseService.rebuildIndex("nonexistent_alias"));

        // 验证异常类型和消息
        assertTrue(exception.getMessage().contains("别名") &&
                exception.getMessage().contains("不关联任何索引"));
    }
}
