package com.wanji.know.document.helper;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.config.OcrConcurrencyLimiter;
import com.wanji.know.model.ModelManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.Semaphore;

/**
 * 图片 OCR：仅通过模型工厂 Image2Text 大模型识别。
 * <p>
 * 默认按图片特征自动选择 prompt（文档 markdown / 场景 Free OCR）；
 * 配置 {@code ai.ocr.vision-prompt} 可固定单一 prompt 并关闭自动选择。
 */
@Service
@Slf4j
public class ImageOcrService {

    /** OCR 前最大边长；≤0 表示不缩放（最清晰，大图更耗显存/带宽） */
    @Value("${ai.ocr.image-max-dimension:2048}")
    private int ocrImageMaxDimension;

    /** 非空时固定使用该 prompt，不再自动选择 */
    @Value("${ai.ocr.vision-prompt:}")
    private String fixedVisionPrompt;

    @Value("${ai.ocr.vision-prompt-auto:true}")
    private boolean visionPromptAuto;

    @Value("${ai.ocr.vision-prompt-document:}")
    private String documentVisionPrompt;

    @Value("${ai.ocr.vision-prompt-scene:}")
    private String sceneVisionPrompt;

    @Autowired(required = false)
    private ModelManager modelManager;

    @Autowired(required = false)
    private OcrConcurrencyLimiter ocrConcurrencyLimiter;

    /** 供外部读取默认文档 prompt（兼容旧调用） */
    public String getVisionPrompt() {
        return resolveDocumentPrompt();
    }

    /**
     * 对内存中的页面图执行 OCR（如 PDF 扫描页，固定文档 prompt）。
     */
    public String recognize(BufferedImage image) {
        if (image == null) {
            return "";
        }
        File temp = null;
        try {
            temp = File.createTempFile("ocr-buffered-", ".jpg");
            BufferedImage rgb = image.getType() == BufferedImage.TYPE_INT_RGB ? image : copyToRgb(image);
            if (!ImageIO.write(rgb, "jpg", temp)) {
                throw new IOException("BufferedImage 写入临时文件失败");
            }
            return recognize(temp, OcrPromptProfile.DOCUMENT);
        } catch (IOException e) {
            throw new RuntimeException("图片 OCR 临时文件失败", e);
        } finally {
            if (temp != null && temp.exists() && !temp.delete()) {
                log.debug("OCR 临时文件删除失败: {}", temp.getPath());
            }
        }
    }

    private static BufferedImage copyToRgb(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    /**
     * 聊天附件图片 OCR（自动选择 prompt）。无可用 Image2Text 模型时抛出明确异常，
     * 不把“未配置模型”吞成空文本；PDF 扫描页与知识库图片仍走非严格 {@link #recognize}。
     */
    public String recognizeForChatAttachment(File imageFile) {
        ensureAvailable();
        return recognize(imageFile);
    }

    /**
     * 是否存在可用的 Image2Text 模型；不抛异常。
     */
    public boolean isAvailable() {
        return modelManager != null && modelManager.hasImage2TextModel();
    }

    private void ensureAvailable() {
        if (!isAvailable()) {
            throw new ServiceException(
                    "未启用 OCR（Image2Text）模型，无法识别图片。"
                            + "请在模型管理中启用 Image2Text 模型，或为当前对话模型开启多模态后重试。");
        }
    }

    /**
     * 对图片文件执行 OCR，按图片特征自动选择 prompt。
     */
    public String recognize(File imageFile) {
        return recognize(imageFile, null);
    }

    /**
     * @param profileHint 非 null 时强制使用该类型 prompt；null 时在开启 auto 时按像素特征判定
     */
    public String recognize(File imageFile, OcrPromptProfile profileHint) {
        File ocrInputFile = prepareImageForOcr(imageFile);
        Semaphore limiter = ocrConcurrencyLimiter != null ? ocrConcurrencyLimiter.getSemaphore() : null;
        if (limiter != null) {
            try {
                limiter.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                cleanupScaledTemp(ocrInputFile, imageFile);
                throw new RuntimeException("OCR 并发等待被中断", e);
            }
        }
        try {
            String prompt = resolveVisionPrompt(ocrInputFile, profileHint);
            String ocrText = doOcrWithVisionModel(ocrInputFile, prompt);
            return StrUtil.isBlank(ocrText) ? "" : ocrText;
        } finally {
            if (limiter != null) {
                limiter.release();
            }
            cleanupScaledTemp(ocrInputFile, imageFile);
        }
    }

    private String resolveVisionPrompt(File imageFile, OcrPromptProfile profileHint) {
        if (StrUtil.isNotBlank(fixedVisionPrompt)) {
            return fixedVisionPrompt.trim();
        }
        OcrPromptProfile profile = profileHint;
        if (profile == null) {
            if (!visionPromptAuto) {
                profile = OcrPromptProfile.DOCUMENT;
            } else {
                profile = detectProfileFromFile(imageFile);
            }
        }
        String prompt = OcrPromptSelector.promptFor(profile, resolveDocumentPrompt(), resolveScenePrompt());
        log.info("OCR prompt 选用: profile={} auto={} file={}",
                profile, visionPromptAuto && profileHint == null, imageFile.getName());
        return prompt;
    }

    private OcrPromptProfile detectProfileFromFile(File imageFile) {
        try {
            BufferedImage img = ImageIO.read(imageFile);
            return OcrPromptSelector.detectProfile(img);
        } catch (Exception e) {
            log.warn("OCR prompt 自动判定失败，使用文档 prompt: file={}, error={}",
                    imageFile.getPath(), e.getMessage());
            return OcrPromptProfile.DOCUMENT;
        }
    }

    private String resolveDocumentPrompt() {
        return StrUtil.isNotBlank(documentVisionPrompt)
                ? documentVisionPrompt.trim()
                : OcrPromptSelector.DEFAULT_DOCUMENT_PROMPT;
    }

    private String resolveScenePrompt() {
        return StrUtil.isNotBlank(sceneVisionPrompt)
                ? sceneVisionPrompt.trim()
                : OcrPromptSelector.DEFAULT_SCENE_PROMPT;
    }

    private static String normalizeVisionOcrText(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean isVisionEmptyResult(String content) {
        if (StrUtil.isBlank(content)) {
            return true;
        }
        String t = content.strip();
        return "无".equals(t) || "none".equalsIgnoreCase(t) || "null".equalsIgnoreCase(t);
    }

    private void cleanupScaledTemp(File ocrInputFile, File originalFile) {
        if (ocrInputFile != originalFile && ocrInputFile != null && ocrInputFile.exists()) {
            if (!ocrInputFile.delete()) {
                log.debug("临时缩放图删除失败: {}", ocrInputFile.getPath());
            }
        }
    }

    private File prepareImageForOcr(File imageFile) {
        if (ocrImageMaxDimension <= 0) {
            return imageFile;
        }
        try {
            BufferedImage img = ImageIO.read(imageFile);
            if (img == null) {
                return imageFile;
            }
            int w = img.getWidth();
            int h = img.getHeight();
            if (w <= ocrImageMaxDimension && h <= ocrImageMaxDimension) {
                return imageFile;
            }
            double scale = Math.min((double) ocrImageMaxDimension / w, (double) ocrImageMaxDimension / h);
            int nw = Math.max(1, (int) Math.round(w * scale));
            int nh = Math.max(1, (int) Math.round(h * scale));
            Image scaled = img.getScaledInstance(nw, nh, Image.SCALE_SMOOTH);
            BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.drawImage(scaled, 0, 0, null);
            g.dispose();
            String ext = "png";
            String name = imageFile.getName();
            int dot = name.lastIndexOf('.');
            if (dot > 0 && dot < name.length() - 1) {
                ext = name.substring(dot + 1).toLowerCase();
                if (!"jpg".equals(ext) && !"jpeg".equals(ext) && !"png".equals(ext) && !"bmp".equals(ext)
                        && !"gif".equals(ext)) {
                    ext = "png";
                }
            }
            File temp = File.createTempFile("ocr-scaled-", "." + ext);
            if (ImageIO.write(out, ext, temp)) {
                log.debug("图片已缩放到 {}x{} 供 OCR，原图 {}x{}", nw, nh, w, h);
                return temp;
            }
            if (temp.exists()) {
                temp.delete();
            }
        } catch (Exception e) {
            log.warn("图片缩放失败，使用原图进行 OCR: file={}, error={}", imageFile.getPath(), e.getMessage());
        }
        return imageFile;
    }

    private String doOcrWithVisionModel(File imageFile, String prompt) {
        if (modelManager == null) {
            log.warn("图片 OCR 失败：ModelManager 不可用，请在模型管理中配置并启用 Image2Text 模型");
            return null;
        }
        try {
            ChatModel visionModel = modelManager.getImage2TextModel();
            if (visionModel == null) {
                log.warn("图片 OCR 失败：未配置 Image2Text 模型，file={}", imageFile.getPath());
                return null;
            }
            org.springframework.core.io.Resource resource = new FileSystemResource(imageFile);
            String mimeType = getImageMimeType(imageFile.getName());
            UserMessage userMessage = UserMessage.builder()
                    .text(prompt)
                    .media(new Media(MimeTypeUtils.parseMimeType(mimeType), resource))
                    .build();
            var response = visionModel.call(new Prompt(userMessage));
            if (response != null && response.getResult() != null && response.getResult().getOutput() != null) {
                String content = response.getResult().getOutput().getText();
                if (!isVisionEmptyResult(content)) {
                    log.debug("图片 OCR 模型工厂识别成功: filePath={}", imageFile.getPath());
                    return normalizeVisionOcrText(content);
                }
            }
            log.warn("图片 OCR 模型返回空结果: file={}", imageFile.getPath());
            return null;
        } catch (Exception e) {
            log.warn("图片 OCR 模型工厂调用失败: file={}, error={}", imageFile.getPath(), e.getMessage());
            return null;
        }
    }

    private static String getImageMimeType(String fileName) {
        if (fileName == null) {
            return MimeTypeUtils.IMAGE_JPEG_VALUE;
        }
        String ext = fileName.contains(".") ? fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase() : "";
        return switch (ext) {
            case "png" -> MimeTypeUtils.IMAGE_PNG_VALUE;
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            default -> MimeTypeUtils.IMAGE_JPEG_VALUE;
        };
    }
}
