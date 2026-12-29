package com.wanji.know.chat.retrieval;

import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiChatAttachment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("ChatAttachmentRetrievalQueryBuilder 单元测试")
class ChatAttachmentRetrievalQueryBuilderTest {

    private ChatTurnConfig turnConfig;
    private ChatAttachmentRetrievalQueryBuilder builder;

    @BeforeEach
    void setUp() {
        turnConfig = new ChatTurnConfig();
        builder = new ChatAttachmentRetrievalQueryBuilder(turnConfig);
    }

    @Test
    void genericQueryWithOcr_prioritizesAttachmentSnippet() {
        AiChatAttachment att = attachment("report.png", "Alarm E12 抛料率过高");
        AttachmentRetrievalQueryResult result = builder.build("怎么处理", "怎么处理", List.of(att));

        assertTrue(result.isAttachmentDriven());
        assertTrue(result.getKbRetrievalQuery().contains("E12"));
        assertTrue(result.getKbRetrievalQuery().contains("抛料"));
        assertEquals("怎么处理", result.getWebSearchQuery());
        assertFalse(result.getWebSearchQuery().contains("E12"));
    }

    @Test
    void onlyAttachment_usesSnippetForKb() {
        AiChatAttachment att = attachment("img.png", "设备报警 CODE-99 贴片机停机");
        AttachmentRetrievalQueryResult result = builder.build("", "", List.of(att));

        assertTrue(result.isAttachmentDriven());
        assertTrue(result.getKbRetrievalQuery().contains("贴片机"));
        assertEquals("", result.getWebSearchQuery());
    }

    @Test
    void specificQuestion_mergesStandaloneAndSnippet() {
        AiChatAttachment att = attachment("doc.pdf", "导电弹片偏移 MARK 不良");
        AttachmentRetrievalQueryResult result = builder.build("导电弹片抛料", "导电弹片抛料", List.of(att));

        assertFalse(result.isAttachmentDriven());
        assertTrue(result.getKbRetrievalQuery().contains("导电弹片抛料"));
        assertTrue(result.getKbRetrievalQuery().contains("MARK"));
        assertEquals("导电弹片抛料", result.getWebSearchQuery());
    }

    @Test
    void noAttachments_fallsBackToStandalone() {
        AttachmentRetrievalQueryResult result = builder.build("抛料怎么办", "抛料怎么办", List.of());

        assertFalse(result.isAttachmentDriven());
        assertEquals("抛料怎么办", result.getKbRetrievalQuery());
        assertEquals("抛料怎么办", result.getWebSearchQuery());
    }

    @Test
    void disabled_matchesLegacyQuery() {
        turnConfig.getAttachmentRetrieval().setEnabled(false);
        AiChatAttachment att = attachment("x.png", "E12 抛料");
        AttachmentRetrievalQueryResult result = builder.build("怎么处理", "怎么处理", List.of(att));

        assertEquals("怎么处理", result.getKbRetrievalQuery());
        assertEquals("怎么处理", result.getWebSearchQuery());
    }

    @Test
    void hugeOcr_respectsTotalLimitAndBuildsFast() {
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            big.append("噪声行").append(i).append("\n");
        }
        big.append("Alarm E12 抛料严重");
        AiChatAttachment att = attachment("big.pdf", big.toString());

        long start = System.nanoTime();
        AttachmentRetrievalQueryResult result = builder.build("怎么处理", "怎么处理", List.of(att));
        long ms = (System.nanoTime() - start) / 1_000_000L;

        assertTrue(result.getKbRetrievalQuery().length() <= turnConfig.getAttachmentRetrieval().getTotalQueryMaxChars());
        assertTrue(ms < 500, "build should not be pathologically slow, took " + ms + "ms");
    }

    @Test
    void manyAttachments_onlyMaxParticipate() {
        turnConfig.getAttachmentRetrieval().setMaxAttachmentsForQuery(2);
        AiChatAttachment a1 = attachment("a1.png", "E12 抛料");
        AiChatAttachment a2 = attachment("a2.png", "飞达 故障");
        AiChatAttachment a3 = attachment("a3.png", "段位器 偏移");

        AttachmentRetrievalQueryResult result = builder.build("怎么处理", "怎么处理", List.of(a1, a2, a3));

        assertTrue(result.getKbRetrievalQuery().contains("E12"));
        assertTrue(result.getKbRetrievalQuery().contains("飞达"));
        assertFalse(result.getKbRetrievalQuery().contains("段位器"));
    }

    @Test
    void configChangeAlarmCode_36330_excludesGenericUserTextFromKbQuery() {
        String ocr = """
                36330 检测到的配置更改
                36370 确认或拒绝做出配置更改
                36310 [储存用于恢复脚本] 检测到的: 默认, 以前的: 无
                2026-06-22 08:51:04.4
                """;
        AiChatAttachment att = attachment("config.jpg", ocr);
        AttachmentRetrievalQueryResult result = builder.build(
                "遇到如图问题该怎么解决", "遇到如图问题该怎么解决", List.of(att));

        assertTrue(result.isAttachmentDriven());
        assertTrue(result.getKbRetrievalQuery().contains("36330"));
        assertTrue(result.getKbRetrievalQuery().contains("配置更改"));
        assertTrue(result.getKbRetrievalQuery().contains("怎么处理"));
        assertFalse(result.getKbRetrievalQuery().contains("如图"));
        assertFalse(result.getKbFallbackQueries().isEmpty());
        assertEquals("遇到如图问题该怎么解决", result.getWebSearchQuery());
    }

    @Test
    void compactKbQuery_matchesManualSearchShape() {
        String ocr = "36330 检测到的配置更改\n36370 确认或拒绝做出配置更改";
        AiChatAttachment att = attachment("config.jpg", ocr);
        AttachmentRetrievalQueryResult result = builder.build("遇到如图问题该怎么解决", "遇到如图问题该怎么解决", List.of(att));
        assertEquals("36330 检测到的配置更改 怎么处理", result.getKbRetrievalQuery());
    }

    private static AiChatAttachment attachment(String name, String content) {
        AiChatAttachment att = new AiChatAttachment();
        att.setFileName(name);
        att.setContentText(content);
        att.setParseStatus("success");
        return att;
    }
}
