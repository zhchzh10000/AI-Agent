package com.wanji.know.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.document.AttachmentDocumentParser;
import com.wanji.know.document.helper.OfficeHelper;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.response.AttachmentUploadResponse;
import com.wanji.know.mapper.AiChatAttachmentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.ExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AiChatAttachmentServiceImplTest {

    private AiChatAttachmentMapper mapper;

    private AiChatSessionMapper sessionMapper;

    private ChatModelCapabilityResolver capabilityResolver;

    private AttachmentDocumentParser attachmentDocumentParser;

    private ExecutorService ioThreadPool;

    private AiChatAttachmentServiceImpl service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AiChatAttachment.class);
    }

    @BeforeEach
    void setUp() {
        mapper = mock(AiChatAttachmentMapper.class);
        sessionMapper = mock(AiChatSessionMapper.class);
        capabilityResolver = mock(ChatModelCapabilityResolver.class);
        attachmentDocumentParser = mock(AttachmentDocumentParser.class);
        ioThreadPool = mock(ExecutorService.class);
        when(sessionMapper.selectById(10L)).thenReturn(session("chat"));
        service = new AiChatAttachmentServiceImpl(attachmentDocumentParser,
            mock(OfficeHelper.class), sessionMapper, capabilityResolver, ioThreadPool);
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
    }

    @Test
    void skipsOcrForMultimodalModelBeforeSubmittingAsyncTask() {
        AttachmentUploadResponse response = createAttachment("png", true);

        assertEquals("skipped", response.getParseStatus());
        assertEquals(100, response.getParseProgress());
        assertNull(response.getContentText());
        assertNull(response.getParseError());
        ArgumentCaptor<AiChatAttachment> captor = ArgumentCaptor.forClass(AiChatAttachment.class);
        verify(mapper).insert(captor.capture());
        assertEquals("skipped", captor.getValue().getParseStatus());
        assertEquals(100, captor.getValue().getParseProgress());
        verify(mapper, never()).updateById(any(AiChatAttachment.class));
        verify(ioThreadPool, never()).execute(any(Runnable.class));
        verifyNoInteractions(attachmentDocumentParser);
    }

    @Test
    void skipsOcrForImageTypeIgnoringCaseAndWhitespace() {
        AttachmentUploadResponse response = createAttachment(" PnG ", true);

        assertEquals("skipped", response.getParseStatus());
        verify(ioThreadPool, never()).execute(any(Runnable.class));
    }

    @Test
    void keepsOcrForNonMultimodalModelEvenWhenSkipIsRequested() {
        AttachmentUploadResponse response = createAttachment("png", true, false, true);

        assertEquals("processing", response.getParseStatus());
        verify(ioThreadPool).execute(any(Runnable.class));
    }

    @Test
    void rejectsImageSkipWhenModelNotMultimodalAndOcrUnavailable() {
        assertThrows(ServiceException.class,
            () -> createAttachment("png", true, false, false));
        verify(mapper, never()).insert(any(AiChatAttachment.class));
    }

    @Test
    void keepsParsingForDocumentEvenWhenSkipIsRequested() {
        AttachmentUploadResponse response = createAttachment("pdf", true);

        assertEquals("processing", response.getParseStatus());
        verify(ioThreadPool).execute(any(Runnable.class));
        verifyNoInteractions(capabilityResolver);
    }

    @Test
    void keepsOcrForImageWhenSkipIsFalse() {
        AttachmentUploadResponse response = createAttachment("png", false);

        assertEquals("processing", response.getParseStatus());
        verify(ioThreadPool).execute(any(Runnable.class));
        verifyNoInteractions(capabilityResolver);
    }

    @Test
    void keepsOcrForLegacyFiveArgumentCreation() {
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUsername).thenReturn("tester");
            AttachmentUploadResponse response = service.createAttachment(
                10L, "/profile/a.png", "a.png", "png", 100L);

            assertEquals("processing", response.getParseStatus());
            verify(ioThreadPool).execute(any(Runnable.class));
            verifyNoInteractions(capabilityResolver);
        }
    }

    @Test
    void bindsWorkbenchAttachmentsInRequestOrder() {
        AiChatAttachment first = attachment(1L, null);
        AiChatAttachment second = attachment(2L, null);
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(first, second));
        when(mapper.update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any())).thenReturn(1);

        List<AiChatAttachment> result = service.bindWorkbenchAttachmentsToMessage(
            10L, List.of(2L, 1L, 2L), 20L);

        assertEquals(List.of(2L, 1L), result.stream().map(AiChatAttachment::getId).toList());
        assertEquals(20L, first.getMessageId());
        assertEquals(20L, second.getMessageId());
    }

    @Test
    void rejectsMissingOrCrossSessionAttachments() {
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(attachment(1L, null)));

        assertThrows(ServiceException.class,
            () -> service.bindWorkbenchAttachmentsToMessage(10L, List.of(1L, 2L), 20L));
        verify(mapper, never()).update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any());
    }

    @Test
    void rejectsAttachmentsAlreadyBoundToAnotherMessage() {
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(attachment(1L, 99L)));

        assertThrows(ServiceException.class,
            () -> service.bindWorkbenchAttachmentsToMessage(10L, List.of(1L), 20L));
        verify(mapper, never()).update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any());
    }

    @Test
    void rejectsConcurrentBindingConflict() {
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(attachment(1L, null)));
        when(mapper.update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any())).thenReturn(0);

        assertThrows(ServiceException.class,
            () -> service.bindWorkbenchAttachmentsToMessage(10L, List.of(1L), 20L));
    }

    @Test
    void claimsAttachmentsForMessageInRequestOrder() {
        AiChatAttachment first = attachment(1L, null);
        AiChatAttachment second = attachment(2L, null);
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(first, second));
        when(mapper.update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any())).thenReturn(1);

        List<AiChatAttachment> result = service.claimAttachmentsForMessage(
            10L, List.of(2L, 1L, 2L), 20L, "tester");

        assertEquals(List.of(2L, 1L), result.stream().map(AiChatAttachment::getId).toList());
        assertEquals(20L, first.getMessageId());
        assertEquals(20L, second.getMessageId());
    }

    @Test
    void claimRejectsCrossUserAttachment() {
        AiChatAttachment attachment = attachment(1L, null);
        attachment.setCreateBy("other");
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(attachment));

        assertThrows(ServiceException.class,
            () -> service.claimAttachmentsForMessage(10L, List.of(1L), 20L, "tester"));
        verify(mapper, never()).update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any());
    }

    @Test
    void claimRejectsAttachmentsAlreadyBound() {
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(attachment(1L, 99L)));

        assertThrows(ServiceException.class,
            () -> service.claimAttachmentsForMessage(10L, List.of(1L), 20L, "tester"));
        verify(mapper, never()).update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any());
    }

    @Test
    void claimRejectsConcurrentConflict() {
        when(mapper.selectList(ArgumentMatchers.<Wrapper<AiChatAttachment>>any()))
            .thenReturn(List.of(attachment(1L, null)));
        when(mapper.update(isNull(), ArgumentMatchers.<Wrapper<AiChatAttachment>>any())).thenReturn(0);

        assertThrows(ServiceException.class,
            () -> service.claimAttachmentsForMessage(10L, List.of(1L), 20L, "tester"));
    }

    private AttachmentUploadResponse createAttachment(String fileType, boolean skipOcr) {
        return createAttachment(fileType, skipOcr, true, true);
    }

    private AttachmentUploadResponse createAttachment(String fileType, boolean skipOcr,
                                                      boolean multimodal, boolean ocrAvailable) {
        when(capabilityResolver.resolveForSession(10L, null))
            .thenReturn(new ChatModelCapability(1L, multimodal, ocrAvailable));
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUsername).thenReturn("tester");
            return service.createAttachment(10L, "/profile/a.png", "a.png", fileType, 100L, skipOcr);
        }
    }

    private static AiChatSession session(String source) {
        AiChatSession session = new AiChatSession();
        session.setId(10L);
        session.setSource(source);
        session.setUserKey("tester");
        return session;
    }

    private static AiChatAttachment attachment(Long id, Long messageId) {
        AiChatAttachment attachment = new AiChatAttachment();
        attachment.setId(id);
        attachment.setSessionId(10L);
        attachment.setMessageId(messageId);
        attachment.setCreateBy("tester");
        return attachment;
    }
}
