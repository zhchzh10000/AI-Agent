package com.wanji.know.document.helper;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.config.FileProcessingConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Duration;

@Component
@Slf4j
public class PdfHelper {

    private final RestClient restClient;

    private final FileProcessingConfig fileProcessingConfig;

    private final ImageOcrService imageOcrService;

    /** OCR 前 PDF 页图最大边长（与 ai.ocr.image-max-dimension 一致） */
    @Value("${ai.ocr.image-max-dimension:2048}")
    private int ocrImageMaxDimension;

    /**
     * Vision 请求 JPEG 体积上限（字节）。OpenAI/Spring AI 序列化时 base64 会膨胀，需低于 Jackson 默认 20MB 字符串限制。
     */
    @Value("${ai.ocr.pdf-vision-max-bytes:3500000}")
    private int pdfVisionMaxBytes;

    private static final int SOCKET_TIMEOUT = 10;

    public PdfHelper(RestClient.Builder restClientBuilder, FileProcessingConfig fileProcessingConfig,
            ImageOcrService imageOcrService) {
        // 1. 创建连接管理器 (PoolingHttpClientConnectionManager)
        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager();

        // 2. 设置连接配置 (替代已过时的 setConnectionTimeout)
        // 这里设置连接超时为 5 秒
        connectionManager.setDefaultConnectionConfig(ConnectionConfig.custom()
                .setConnectTimeout(Timeout.of(Duration.ofSeconds(10))).setSocketTimeout(Timeout.of(Duration.ofMinutes(SOCKET_TIMEOUT))).build());

        // 3. 构建 HttpClient
        CloseableHttpClient httpClient = HttpClientBuilder.create().setConnectionManager(connectionManager).build();

        // 4. 包装为 Spring 的 RequestFactory
        ClientHttpRequestFactory requestFactory = new HttpComponentsClientHttpRequestFactory(httpClient);

        // 5. 构建 RestClient
        this.restClient = restClientBuilder
                .requestFactory(requestFactory)
                .defaultHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36")
                .build();
        this.fileProcessingConfig = fileProcessingConfig;
        this.imageOcrService = imageOcrService;
    }

    public String convertToHtml(String url) {
        if (StrUtil.isBlank(fileProcessingConfig.getDownloadUrl())
                || StrUtil.isBlank(fileProcessingConfig.getPdf().getUrl())) {
            throw new ServiceException("未配置 PDF 转 HTML 服务（file.download-url / file.pdf.url）");
        }
        String finalUrl = fileProcessingConfig.getDownloadUrl() + url;
        log.info("开始转换 {} PDF文档", finalUrl);
        String uriString = fileProcessingConfig.getPdf().getUrl() + "?pdf_url=" + finalUrl;
        log.info("请求地址：{}", uriString);
        try {
            String htmlContent = restClient.get()
                    .uri(uriString)
                    .retrieve()
                    .body(String.class);

            if (StrUtil.isNotBlank(htmlContent)) {
                return saveHtmlToFile(htmlContent);
            } else {
                log.warn("转换服务返回空内容, pdf_url: {}", finalUrl);
                return null;
            }

        } catch (HttpStatusCodeException e) {
            // 处理 4xx / 5xx 错误
            HttpStatusCode statusCode = e.getStatusCode();
            String responseBody = e.getResponseBodyAsString();
            log.error("调用 PDF 转 HTML 服务失败 - 状态码: {}, 响应体: {}, 请求 URL: {}",
                    statusCode.value(), responseBody, url, e);

            // 可选：根据状态码做不同处理
            if (statusCode.is5xxServerError()) {
                // 服务端错误，可能是 pdf2htmlEX 崩溃、无效 PDF 等
                throw new IllegalStateException("PDF 转换服务内部错误: " + responseBody, e);
            } else {
                // 客户端错误（如 400），可能是 URL 无效
                log.warn("客户端请求错误，检查 pdf_url 是否可访问: {}", finalUrl);
            }
            return null;

        } catch (RestClientException e) {
            // 网络超时、连接拒绝、IO 异常等
            log.error("调用 PDF 转 HTML 服务发生网络或通信异常, url: {}", url, e);
            throw new IllegalStateException("无法连接 PDF 转换服务，请检查配置或网络", e);

        } catch (Exception e) {
            // 兜底异常（如 saveHtmlToFile 抛出 IOException）
            log.error("转换过程中发生未知异常, url: {}", url, e);
            throw new IllegalStateException("PDF 转 HTML 过程异常", e);
        }
    }

    /**
     * 将 HTML 字符串保存为文件
     */
    public static String saveHtmlToFile(String html) {
        String fileName = IdUtil.getSnowflakeNextIdStr() + ".html";
        Path directory = Paths.get(WanjiConfig.getHtmlPath());
        if (!Files.isDirectory(directory)) {
            try {
                Files.createDirectory(directory);
            } catch (IOException e) {
                log.error("创建目录失败：{}", directory);
                throw new RuntimeException(e);
            }
        }
        Path path = directory.resolve(fileName);
        try {
            Files.writeString(path, html, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            log.error("保存文件失败：{}", path, e);
            throw new RuntimeException(e);
        }
        log.info("html保存成功：{}", path);
        return FileUploadUtils.getPathFileName(WanjiConfig.getHtmlPath(), fileName);
    }


    public String convertPdfToText(BufferedImage pdfPage) {
        File temp = null;
        try {
            byte[] jpegBytes = prepareCompressedJpeg(pdfPage);
            if (jpegBytes.length > pdfVisionMaxBytes) {
                log.warn("PDF 页 JPEG {} bytes 超过 vision 上限 {}，仍尝试 OCR（可能失败）",
                        jpegBytes.length, pdfVisionMaxBytes);
            }
            temp = File.createTempFile("pdf-page-ocr-", ".jpg");
            Files.write(temp.toPath(), jpegBytes);
            return imageOcrService.recognize(temp, OcrPromptProfile.DOCUMENT);
        } catch (Exception e) {
            log.error("转换 PDF 页面为文本时发生错误", e);
            throw new RuntimeException(e);
        } finally {
            if (temp != null && temp.exists() && !temp.delete()) {
                log.debug("PDF OCR 临时文件删除失败: {}", temp.getPath());
            }
        }
    }

    /**
     * 将 PDF 渲染页缩放并 JPEG 压缩，避免 Vision 请求体超过 Jackson/Spring AI 字符串长度上限。
     */
    private byte[] prepareCompressedJpeg(BufferedImage pdfPage) {
        int maxDim = ocrImageMaxDimension > 0 ? ocrImageMaxDimension : 2048;
        float quality = 0.85f;
        BufferedImage scaled = scaleToMaxDimension(pdfPage, maxDim);
        byte[] bytes = encodeJpeg(scaled, quality);
        while (bytes.length > pdfVisionMaxBytes && maxDim > 480) {
            maxDim = (int) (maxDim * 0.75);
            quality = Math.max(0.55f, quality - 0.1f);
            scaled = scaleToMaxDimension(pdfPage, maxDim);
            bytes = encodeJpeg(scaled, quality);
            log.debug("PDF 页继续压缩: maxDim={}, quality={}, bytes={}", maxDim, quality, bytes.length);
        }
        if (bytes.length > pdfVisionMaxBytes) {
            log.warn("PDF 页 JPEG 压缩后仍 {} bytes（上限 {}），Vision 将跳过", bytes.length, pdfVisionMaxBytes);
        }
        return bytes;
    }

    private static BufferedImage scaleToMaxDimension(BufferedImage src, int maxDim) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxDim && h <= maxDim) {
            return toRgb(src);
        }
        double scale = Math.min((double) maxDim / w, (double) maxDim / h);
        int nw = Math.max(1, (int) Math.round(w * scale));
        int nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private static BufferedImage toRgb(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_RGB) {
            return src;
        }
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) {
        BufferedImage rgb = toRgb(image);
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
            if (!writers.hasNext()) {
                if (!ImageIO.write(rgb, "jpg", baos)) {
                    throw new IllegalStateException("未能将图片写入 JPEG 流");
                }
                return baos.toByteArray();
            }
            ImageWriter writer = writers.next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                ImageWriteParam param = writer.getDefaultWriteParam();
                if (param.canWriteCompressed()) {
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(quality);
                }
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("JPEG 编码失败", e);
        }
    }
}
