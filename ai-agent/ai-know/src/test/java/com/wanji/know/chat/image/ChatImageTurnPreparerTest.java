package com.wanji.know.chat.image;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.service.IAiChatAttachmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChatImageTurnPreparerTest {

    @Mock
    private IAiChatAttachmentService attachmentService;
    @Mock
    private ImageMediaSupport imageMediaSupport;
    @Mock
    private ProfileFileResolver profileFileResolver;

    @InjectMocks
    private ChatImageTurnPreparer preparer;

    private AiChatSession session;

    @BeforeEach
    void setUp() {
        session = new AiChatSession();
        session.setId(10L);
        session.setUserKey("tester");
    }

    @Test
    void multimodalSplitsImageAndDocument() {
        AiChatAttachment image = attachment(1L, "png", null, "tester", "success", "old ocr");
        AiChatAttachment doc = attachment(2L, "pdf", null, "tester", "success", "doc");
        when(attachmentService.getAttachmentsByIds(any(Collection.class))).thenReturn(List.of(doc, image));
        when(profileFileResolver.resolve("/profile/a.png")).thenReturn(Path.of("a.png"));
        Media media = mock(Media.class);
        when(imageMediaSupport.prepareCurrentTurnMedia(anyList())).thenReturn(List.of(media));

        PreparedTurn prepared = preparer.prepareNew(session, List.of(1L, 2L),
                new ChatModelCapability(1L, true, true));

        assertEquals(List.of(1L, 2L), prepared.originalAttachmentIds());
        assertEquals(List.of(2L), prepared.documentAttachmentIds());
        assertEquals(List.of(media), prepared.images());
    }

    @Test
    void nonMultimodalImageUsesOcrTextAndStaysInDocumentIds() {
        AiChatAttachment image = attachment(1L, "png", null, "tester", "success", "识别文字");
        AiChatAttachment doc = attachment(2L, "pdf", null, "tester", "success", "doc");
        when(attachmentService.getAttachmentsByIds(any(Collection.class))).thenReturn(List.of(image, doc));

        PreparedTurn prepared = preparer.prepareNew(session, List.of(1L, 2L),
                new ChatModelCapability(1L, false, true));

        assertEquals(List.of(1L, 2L), prepared.originalAttachmentIds());
        assertEquals(List.of(1L, 2L), prepared.documentAttachmentIds());
        assertTrue(prepared.images().isEmpty());
        verify(imageMediaSupport, never()).prepareCurrentTurnMedia(anyList());
        verify(profileFileResolver, never()).resolve(any());
    }

    @Test
    void nonMultimodalSkippedImageFailsWithSwitchModelHint() {
        when(attachmentService.getAttachmentsByIds(any(Collection.class)))
                .thenReturn(List.of(attachment(1L, "png", null, "tester", "skipped", null)));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> preparer.prepareNew(session, List.of(1L), new ChatModelCapability(1L, false, true)));

        assertTrue(ex.getMessage().contains("未开启多模态"));
    }

    @Test
    void nonMultimodalPendingImageFailsWithWaitHint() {
        when(attachmentService.getAttachmentsByIds(any(Collection.class)))
                .thenReturn(List.of(attachment(1L, "png", null, "tester", "processing", null)));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> preparer.prepareNew(session, List.of(1L), new ChatModelCapability(1L, false, true)));

        assertTrue(ex.getMessage().contains("正在识别"));
    }

    @Test
    void nonMultimodalImageWithoutOcrModelFailsExplicitly() {
        when(attachmentService.getAttachmentsByIds(any(Collection.class)))
                .thenReturn(List.of(attachment(1L, "png", null, "tester", "failed", null)));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> preparer.prepareNew(session, List.of(1L), new ChatModelCapability(1L, false, false)));

        assertTrue(ex.getMessage().contains("未启用 OCR"));
    }

    @Test
    void newSendRejectsBoundOrCrossSessionOrOtherUploaderAttachment() {
        when(attachmentService.getAttachmentsByIds(any(Collection.class)))
                .thenReturn(List.of(attachment(1L, "png", 99L, "tester", "success", "x")));
        assertThrows(ServiceException.class,
                () -> preparer.prepareNew(session, List.of(1L), new ChatModelCapability(1L, true, true)));

        AiChatAttachment otherUser = attachment(1L, "png", null, "other", "success", "x");
        when(attachmentService.getAttachmentsByIds(any(Collection.class))).thenReturn(List.of(otherUser));
        assertThrows(ServiceException.class,
                () -> preparer.prepareNew(session, List.of(1L), new ChatModelCapability(1L, true, true)));

        AiChatAttachment otherSession = attachment(1L, "png", null, "tester", "success", "x");
        otherSession.setSessionId(999L);
        when(attachmentService.getAttachmentsByIds(any(Collection.class))).thenReturn(List.of(otherSession));
        assertThrows(ServiceException.class,
                () -> preparer.prepareNew(session, List.of(1L), new ChatModelCapability(1L, true, true)));
    }

    @Test
    void regenerateReadsAllAttachmentsByOriginalMessage() {
        AiChatAttachment image = attachment(1L, "png", 50L, "tester", "success", "ocr");
        when(attachmentService.getAttachmentsByMessageId(50L)).thenReturn(List.of(image));
        when(profileFileResolver.resolve("/profile/a.png")).thenReturn(Path.of("a.png"));
        Media media = mock(Media.class);
        when(imageMediaSupport.prepareCurrentTurnMedia(anyList())).thenReturn(List.of(media));

        PreparedTurn prepared = preparer.prepareRegenerate(session, 50L,
                new ChatModelCapability(1L, true, true));

        assertEquals(List.of(1L), prepared.originalAttachmentIds());
        assertEquals(List.of(media), prepared.images());
    }

    @Test
    void attachImagesDelegatesToMediaSupport() {
        List<Message> messages = List.of(new UserMessage("q"));
        List<Media> images = List.of(mock(Media.class));
        when(imageMediaSupport.attachToCurrentUserMessage(messages, images)).thenReturn(messages);

        assertEquals(messages, preparer.attachImages(messages, images));
    }

    private static AiChatAttachment attachment(Long id, String type, Long messageId, String createBy,
                                               String parseStatus, String contentText) {
        AiChatAttachment attachment = new AiChatAttachment();
        attachment.setId(id);
        attachment.setSessionId(10L);
        attachment.setFileType(type);
        attachment.setFilePath("/profile/a.png");
        attachment.setMessageId(messageId);
        attachment.setCreateBy(createBy);
        attachment.setParseStatus(parseStatus);
        attachment.setContentText(contentText);
        return attachment;
    }
}
