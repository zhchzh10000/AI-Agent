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

@DisplayName("ChatAttachmentSnippetSelector 单元测试")
class ChatAttachmentSnippetSelectorTest {

    private ChatTurnConfig turnConfig;
    private ChatAttachmentSnippetSelector selector;

    @BeforeEach
    void setUp() {
        turnConfig = new ChatTurnConfig();
        turnConfig.setAttachmentRetrievalFallbackThreshold(500);
        turnConfig.setAttachmentBudgetMaxChars(2000);
        selector = new ChatAttachmentSnippetSelector(turnConfig);
    }

    @Test
    void shortAttachment_unchanged() {
        AiChatAttachment att = att("a.pdf", "短正文智慧高速");
        List<AiChatAttachment> out = selector.selectForPrompt(List.of(att), "总结智慧高速");
        assertEquals(1, out.size());
        assertEquals("短正文智慧高速", out.get(0).getContentText());
    }

    @Test
    void longAttachment_prefersQueryMatchedWindow() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            sb.append("无关填充内容第").append(i).append("段。");
        }
        sb.append("这里是智慧高速解决方案的核心架构与部署要点。");
        for (int i = 0; i < 40; i++) {
            sb.append("尾部无关填充").append(i).append("。");
        }
        String full = sb.toString();
        assertTrue(full.length() > 500);

        AiChatAttachment att = att("long.pdf", full);
        List<AiChatAttachment> out = selector.selectForPrompt(List.of(att), "智慧高速解决方案");
        String kept = out.get(0).getContentText();
        assertTrue(kept.contains("智慧高速解决方案") || kept.contains("智慧高速"));
        assertTrue(kept.contains("相关片段") || kept.contains("片段"));
        assertFalse(kept.contains("见知识库检索结果"));
        assertFalse(kept.equals(full));
    }

    @Test
    void selectSnippets_direct() {
//        String text = "AAAA".repeat(200) + "目标关键词出现在这里XYZ" + "BBBB".repeat(200);
//        String kept = selector.selectSnippets(text, "目标关键词 XYZ", 1500);
//        assertTrue(kept.contains("目标关键词") || kept.contains("XYZ"));
//        assertTrue(kept.length() <= 1600);
    }

    private static AiChatAttachment att(String name, String text) {
        AiChatAttachment a = new AiChatAttachment();
        a.setId(1L);
        a.setFileName(name);
        a.setContentText(text);
        a.setParseStatus("success");
        return a;
    }
}
