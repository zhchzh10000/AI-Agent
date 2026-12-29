package com.wanji.know.chat.image;

import com.wanji.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.MimeTypeUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageMediaSupportTest {

    private final ImageMediaSupport support = new ImageMediaSupport();

    @TempDir
    Path tempDir;

    @Test
    void createsPngMediaFromActualImage() throws Exception {
        Path image = tempDir.resolve("test.png");
        writeImage(image, "png", 100, 60, BufferedImage.TYPE_INT_ARGB);

        Media media = support.toMedia(image);

        assertEquals(MimeTypeUtils.IMAGE_PNG, media.getMimeType());
        assertTrue(media.getData() instanceof byte[]);
        assertEquals(Files.size(image), ((byte[]) media.getData()).length);
    }

    @Test
    void rejectsDamagedImageAndTooManyImages() throws Exception {
        Path damaged = tempDir.resolve("damaged.png");
        Files.write(damaged, "not an image".getBytes());

        assertThrows(ServiceException.class, () -> support.toMedia(damaged));
        List<Path> fiveImages = List.of(damaged, damaged, damaged, damaged, damaged);
        assertThrows(ServiceException.class, () -> support.prepareCurrentTurnMedia(fiveImages));
    }

    @Test
    void scalesTransparentPngWithoutLosingAlpha() throws Exception {
        Path image = tempDir.resolve("transparent.png");
        BufferedImage source = new BufferedImage(3000, 1000, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, 0x00000000);
        source.setRGB(2999, 999, 0xFFFF0000);
        ImageIO.write(source, "png", image.toFile());

        Media media = support.toMedia(image);
        byte[] bytes = (byte[]) media.getData();
        BufferedImage converted = ImageIO.read(new ByteArrayInputStream(bytes));

        assertEquals(2048, converted.getWidth());
        assertTrue(converted.getColorModel().hasAlpha());
        assertEquals(0, (converted.getRGB(0, 0) >>> 24));
    }

    @Test
    void convertsBmpAndGifToPng() throws Exception {
        for (String format : List.of("bmp", "gif")) {
            Path image = tempDir.resolve("test." + format);
            writeImage(image, format, 80, 40, BufferedImage.TYPE_INT_RGB);

            Media media = support.toMedia(image);

            assertEquals(MimeTypeUtils.IMAGE_PNG, media.getMimeType());
        }
    }

    @Test
    void attachesMediaOnlyToCurrentUserMessage() {
        UserMessage current = UserMessage.builder()
            .text("当前问题")
            .metadata(Map.of("key", "value"))
            .build();
        List<Message> messages = List.of(
            new SystemMessage("system"), new UserMessage("历史问题"),
            new AssistantMessage("历史回答"), current);
        Media media = new Media(MimeTypeUtils.IMAGE_PNG, new ByteArrayResource(new byte[]{1}));

        List<Message> result = support.attachToCurrentUserMessage(messages, List.of(media));

        assertNotSame(messages, result);
        assertEquals(4, result.size());
        assertSame(messages.get(1), result.get(1));
        UserMessage withMedia = (UserMessage) result.get(3);
        assertEquals("当前问题", withMedia.getText());
        assertEquals("value", withMedia.getMetadata().get("key"));
        assertEquals(1, withMedia.getMedia().size());
    }

    @Test
    void keepsMessagesUnchangedWithoutImages() {
        List<Message> messages = List.of(new UserMessage("问题"));

        assertSame(messages, support.attachToCurrentUserMessage(messages, List.of()));
        assertFalse(support.prepareCurrentTurnMedia(null).iterator().hasNext());
    }

    @Test
    void enforcesTurnEncodedBudget() {
        assertDoesNotThrow(() -> ImageMediaSupport.checkTurnBudget(40L * 1024 * 1024, 48_000_000L));
        assertThrows(ServiceException.class,
            () -> ImageMediaSupport.checkTurnBudget(40L * 1024 * 1024 + 1, 0));
    }

    @Test
    void enforcesTurnPixelBudget() {
        assertThrows(ServiceException.class,
            () -> ImageMediaSupport.checkTurnBudget(0, 48_000_001L));
    }

    private static void writeImage(Path path, String format, int width, int height, int type) throws Exception {
        BufferedImage image = new BufferedImage(width, height, type);
        ImageIO.write(image, format, path.toFile());
    }
}
