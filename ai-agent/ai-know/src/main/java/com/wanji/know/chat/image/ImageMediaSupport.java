package com.wanji.know.chat.image;

import com.wanji.common.exception.ServiceException;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;

/**
 * 对话/工作模式共用的图片校验、预处理和消息媒体组装。
 *
 * <p>单张限制之外还执行单轮总预算，避免“4 张 × 2400 万像素”造成数百 MiB 堆内存峰值。
 * 图片预处理并发由 {@code ai.image.preprocess-max-concurrent} 控制，与 OCR 并发限制相互独立。</p>
 */
@Component
public class ImageMediaSupport {

    static final int MAX_IMAGES_PER_TURN = 4;

    static final long MAX_IMAGE_BYTES = 20L * 1024 * 1024;

    static final long MAX_TURN_ENCODED_BYTES = 40L * 1024 * 1024;

    static final long MAX_IMAGE_PIXELS = 24_000_000L;

    static final long MAX_TURN_PIXELS = 48_000_000L;

    static final int MAX_IMAGE_EDGE = 2048;

    private static final Set<String> SUPPORTED_FORMATS = Set.of("jpg", "jpeg", "png", "bmp", "gif");

    @Value("${ai.image.preprocess-max-concurrent:2}")
    private int preprocessMaxConcurrent = 2;

    private volatile Semaphore preprocessSemaphore;

    public List<Media> prepareCurrentTurnMedia(List<Path> imagePaths) {
        if (imagePaths == null || imagePaths.isEmpty()) {
            return List.of();
        }
        if (imagePaths.size() > MAX_IMAGES_PER_TURN) {
            throw new ServiceException("当前轮最多发送 " + MAX_IMAGES_PER_TURN + " 张图片");
        }
        List<Media> media = new ArrayList<>(imagePaths.size());
        long totalEncodedBytes = 0;
        long totalPixels = 0;
        for (Path imagePath : imagePaths) {
            DecodedImage decoded = toDecodedImage(imagePath);
            totalEncodedBytes += decoded.encodedBytes();
            totalPixels += decoded.pixels();
            checkTurnBudget(totalEncodedBytes, totalPixels);
            media.add(decoded.media());
        }
        return media;
    }

    public Media toMedia(Path imagePath) {
        return toDecodedImage(imagePath).media();
    }

    /**
     * 单轮总预算校验；独立出来便于单元测试。
     */
    static void checkTurnBudget(long totalEncodedBytes, long totalPixels) {
        if (totalEncodedBytes > MAX_TURN_ENCODED_BYTES) {
            throw new ServiceException("当前轮图片原始总大小超过 40 MiB 限制");
        }
        if (totalPixels > MAX_TURN_PIXELS) {
            throw new ServiceException("当前轮图片总像素超过 4800 万限制");
        }
    }

    public List<Message> attachToCurrentUserMessage(List<Message> messages, List<Media> media) {
        if (media == null || media.isEmpty()) {
            return messages;
        }
        if (messages == null || messages.isEmpty()
                || !(messages.get(messages.size() - 1) instanceof UserMessage currentUser)) {
            throw new ServiceException("无法定位当前用户消息以附加图片");
        }
        List<Message> result = new ArrayList<>(messages);
        UserMessage withMedia = UserMessage.builder()
            .text(currentUser.getText())
            .media(media)
            .metadata(currentUser.getMetadata())
            .build();
        result.set(result.size() - 1, withMedia);
        return result;
    }

    private DecodedImage toDecodedImage(Path imagePath) {
        try {
            long size = Files.size(imagePath);
            if (size <= 0 || size > MAX_IMAGE_BYTES) {
                throw new ServiceException("图片为空或超过 20 MiB 限制");
            }
            Semaphore semaphore = preprocessSemaphore();
            boolean acquired = false;
            try {
                semaphore.acquire();
                acquired = true;
                byte[] input = Files.readAllBytes(imagePath);
                DecodedImage decoded = decodeAndConvert(input);
                return new DecodedImage(decoded.media(), size, decoded.pixels());
            } finally {
                if (acquired) {
                    semaphore.release();
                }
            }
        } catch (ServiceException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("图片预处理等待被中断");
        } catch (Exception e) {
            throw new ServiceException("图片读取失败或文件已损坏");
        }
    }

    private Semaphore preprocessSemaphore() {
        Semaphore current = preprocessSemaphore;
        if (current == null) {
            synchronized (this) {
                if (preprocessSemaphore == null) {
                    preprocessSemaphore = new Semaphore(Math.max(1, preprocessMaxConcurrent));
                }
                current = preprocessSemaphore;
            }
        }
        return current;
    }

    private static DecodedImage decodeAndConvert(byte[] input) throws Exception {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
            if (stream == null) {
                throw new ServiceException("无法识别图片格式");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new ServiceException("无法识别图片格式");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!SUPPORTED_FORMATS.contains(format)) {
                    throw new ServiceException("仅支持 JPG、PNG、BMP、GIF 图片");
                }
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                checkDimensions(width, height);
                long pixels = (long) width * height;
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw new ServiceException("图片解码失败");
                }
                boolean jpeg = "jpg".equals(format) || "jpeg".equals(format);
                boolean original = jpeg || "png".equals(format);
                int maxEdge = Math.max(width, height);
                if (original && maxEdge <= MAX_IMAGE_EDGE) {
                    return new DecodedImage(media(input,
                        jpeg ? MimeTypeUtils.IMAGE_JPEG_VALUE : MimeTypeUtils.IMAGE_PNG_VALUE,
                        jpeg ? "jpg" : "png"), pixels);
                }
                boolean preserveAlpha = !jpeg && image.getColorModel().hasAlpha();
                BufferedImage scaled = scale(image, preserveAlpha);
                String outputFormat = jpeg ? "jpg" : "png";
                byte[] output = encode(scaled, outputFormat);
                if (output.length > MAX_IMAGE_BYTES) {
                    throw new ServiceException("图片处理后仍超过 20 MiB 限制");
                }
                return new DecodedImage(media(output,
                    jpeg ? MimeTypeUtils.IMAGE_JPEG_VALUE : MimeTypeUtils.IMAGE_PNG_VALUE,
                    outputFormat), pixels);
            } finally {
                reader.dispose();
            }
        }
    }

    private static void checkDimensions(int width, int height) {
        if (width <= 0 || height <= 0 || (long) width * height > MAX_IMAGE_PIXELS) {
            throw new ServiceException("图片尺寸无效或超过 2400 万像素限制");
        }
    }

    private static BufferedImage scale(BufferedImage source, boolean preserveAlpha) {
        int maxEdge = Math.max(source.getWidth(), source.getHeight());
        if (maxEdge <= MAX_IMAGE_EDGE) {
            return source;
        }
        double ratio = MAX_IMAGE_EDGE / (double) maxEdge;
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        BufferedImage target = new BufferedImage(width, height,
            preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] encode(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, format, output)) {
            throw new ServiceException("图片格式转换失败");
        }
        return output.toByteArray();
    }

    private static Media media(byte[] bytes, String mimeType, String extension) {
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "image." + extension;
            }
        };
        return new Media(MimeTypeUtils.parseMimeType(mimeType), resource);
    }

    private record DecodedImage(Media media, long encodedBytes, long pixels) {
        DecodedImage(Media media, long pixels) {
            this(media, 0L, pixels);
        }
    }
}
