package com.wanji.know.agent.workbench;

import com.wanji.common.config.WanjiConfig;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.image.ChatImageTurnPreparer;
import com.wanji.know.chat.image.PreparedTurn;
import com.wanji.know.chat.image.ProfileFileResolver;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.service.IAiChatAttachmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkbenchAttachmentStagingServiceTest {

    @TempDir
    Path tempDir;

    private IAiChatAttachmentService attachmentService;
    private ChatImageTurnPreparer chatImageTurnPreparer;
    private WorkbenchAttachmentStagingService stagingService;
    private Path profileRoot;
    private Path sessionDir;
    private String oldProfile;
    private String oldPrefix;
    private AiChatSession session;

    @BeforeEach
    void setUp() throws Exception {
        oldProfile = WanjiConfig.getProfile();
        oldPrefix = WanjiConfig.getResourcePrefix();
        profileRoot = Files.createDirectories(tempDir.resolve("profile"));
        sessionDir = tempDir.resolve("session");
        WanjiConfig config = new WanjiConfig();
        config.setProfile(profileRoot.toString());
        config.setResourcePrefix("/profile");
        attachmentService = mock(IAiChatAttachmentService.class);
        chatImageTurnPreparer = mock(ChatImageTurnPreparer.class);
        stagingService = new WorkbenchAttachmentStagingService(
                attachmentService, new ProfileFileResolver(), chatImageTurnPreparer);
        session = new AiChatSession();
        session.setId(10L);
        session.setUserKey("tester");
    }

    @AfterEach
    void restoreConfig() {
        WanjiConfig config = new WanjiConfig();
        config.setProfile(oldProfile);
        config.setResourcePrefix(oldPrefix);
    }

    @Test
    void preparesImagesAndDocumentsWithoutOverwritingSameNames() throws Exception {
        Path first = writeSource("first/same.png", new byte[]{1, 2});
        Path second = writeSource("second/same.png", new byte[]{3, 4});
        Path document = writeSource("doc/data.txt", new byte[]{5});
        List<AiChatAttachment> attachments = List.of(
                attachment(1L, first, "same.png", "png"),
                attachment(2L, second, "same.png", "png"),
                attachment(3L, document, "data.txt", "txt"));
        when(chatImageTurnPreparer.prepareNew(eq(session), eq(List.of(1L, 2L, 3L)), any()))
                .thenReturn(new PreparedTurn(List.of(1L, 2L, 3L), List.of(3L), List.of()));
        when(attachmentService.getAttachmentsByIds(any())).thenReturn(attachments);

        WorkbenchAttachmentStagingService.PreparedStage result = stagingService.prepare(
                sessionDir, session, List.of(1L, 2L, 3L), new ChatModelCapability(1L, true, true));

        assertEquals(3, result.pathsById().size());
        assertNotEquals(result.pathsById().get(1L), result.pathsById().get(2L));
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(result.pathsById().get(1L)));
        assertArrayEquals(new byte[]{3, 4}, Files.readAllBytes(result.pathsById().get(2L)));
        assertTrue(result.pathsById().values().stream()
                .allMatch(path -> path.startsWith(sessionDir.resolve("uploads"))));
        assertEquals(3, result.stagedFiles().size());
    }

    @Test
    void rejectsAbsoluteSourcePathAndCleansPreparedFiles() throws Exception {
        Path outside = tempDir.resolve("outside.png");
        Files.write(outside, new byte[]{1});
        AiChatAttachment attachment = attachment(1L, outside, "outside.png", "png");
        attachment.setFilePath(outside.toAbsolutePath().toString());
        when(chatImageTurnPreparer.prepareNew(eq(session), eq(List.of(1L)), any()))
                .thenReturn(new PreparedTurn(List.of(1L), List.of(), List.of()));
        when(attachmentService.getAttachmentsByIds(any())).thenReturn(List.of(attachment));

        assertThrows(ServiceException.class, () -> stagingService.prepare(
                sessionDir, session, List.of(1L), new ChatModelCapability(1L, true, true)));
    }

    @Test
    void returnsEmptyWithoutCreatingWorkspace() {
        when(chatImageTurnPreparer.prepareNew(eq(session), eq(List.of()), any()))
                .thenReturn(PreparedTurn.empty());

        WorkbenchAttachmentStagingService.PreparedStage result = stagingService.prepare(
                sessionDir, session, List.of(), new ChatModelCapability(1L, true, true));

        assertTrue(result.pathsById().isEmpty());
        assertTrue(result.stagedFiles().isEmpty());
        assertTrue(result.turn().originalAttachmentIds().isEmpty());
    }

    @Test
    void cleanupDeletesOnlyPreparedFiles() throws Exception {
        Path staged = Files.createDirectories(sessionDir.resolve("uploads")).resolve("a.png");
        Files.write(staged, new byte[]{1});

        stagingService.cleanup(List.of(staged));

        assertTrue(Files.notExists(staged));
    }

    private Path writeSource(String relative, byte[] content) throws Exception {
        Path path = profileRoot.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.write(path, content);
        return path;
    }

    private static AiChatAttachment attachment(Long id, Path source, String name, String type) {
        AiChatAttachment attachment = new AiChatAttachment();
        attachment.setId(id);
        attachment.setSessionId(10L);
        attachment.setFileName(name);
        attachment.setFilePath("/profile/" + source.getParent().getFileName() + "/" + source.getFileName());
        attachment.setFileType(type);
        return attachment;
    }
}
