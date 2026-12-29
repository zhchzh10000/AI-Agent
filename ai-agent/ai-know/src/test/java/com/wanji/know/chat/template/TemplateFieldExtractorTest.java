package com.wanji.know.chat.template;

import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.model.ModelManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
@DisplayName("TemplateFieldExtractor 正则抽取测试")
class TemplateFieldExtractorTest {

    @Mock
    private ModelManager modelManager;

    private ChatTurnConfig config;
    private TemplateFieldExtractor extractor;

    @BeforeEach
    void setUp() {
        config = new ChatTurnConfig();
        config.getAttachmentIntentDetect().setUseLlm(false);
        extractor = new TemplateFieldExtractor(config, modelManager);
    }

    @Test
    void regex_extractsPlaceholdersAndUnderlines() {
        AiChatAttachment att = new AiChatAttachment();
        att.setFileName("tpl.docx");
        att.setContentText("项目名称：______\n负责人：___\n请填写{合同编号}与【待填】地址");
        List<TemplateField> fields = extractor.extract(att, 1L);
        assertFalse(fields.isEmpty());
        assertTrue(fields.stream().anyMatch(f -> f.getLabel().contains("项目名称") || f.getLabel().contains("合同编号")));
    }
}
