package com.wanji.know.service.impl;

import cn.hutool.core.img.ImgUtil;
import cn.hutool.core.io.FileTypeUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.common.utils.file.FileUtils;
import com.wanji.know.service.IExternalLinkConverterService;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;


@Service
@Slf4j
public class ExternalLinkConverterServiceImpl implements IExternalLinkConverterService {


    private final RestClient restClient;

    public ExternalLinkConverterServiceImpl(RestClient.Builder restClientBuilder) {
        // 可选：全局配置 User-Agent、超时等
        this.restClient = restClientBuilder.defaultHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36").build();
    }


    @Override
    public String saveImage(String url) throws IOException {

        // url 不能为空
        if (StrUtil.isBlank(url)) {
            throw new IllegalArgumentException("URL 不能为空");
        }

        // 判断 url是不是以http开头的
        if (!url.startsWith("http")) {
            throw new IllegalArgumentException("URL必须以 http开头");
        }

        String baseUploadPath = WanjiConfig.getImagePath();
        String userId = StrUtil.toString(SecurityUtils.getUserId());
        String uploadPath = baseUploadPath + "/" + userId;
        String baseName = IdUtil.getSnowflakeNextIdStr();

        // 1. 下载为字节数组（避免流被消耗）
        byte[] imageBytes = downloadImageAsBytes(url);


        // 2. 从字节数组推断扩展名
        String finalFilename = extractExtFromBytes(baseName, imageBytes);
        Path finalPath = FileUploadUtils.getAbsoluteFile(uploadPath, finalFilename).toPath();

        // 3. 如果文件不存在则保存
        if (!Files.exists(finalPath)) {
            Path dir = finalPath.getParent();
            if (dir != null) Files.createDirectories(dir);
            Files.write(finalPath, imageBytes, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        }

        return FileUploadUtils.getPathFileName(uploadPath, finalFilename);
    }

    private String extractExtFromBytes(String baseName, byte[] bytes) {
        try (InputStream in = new ByteArrayInputStream(bytes)) {
            String type = FileTypeUtil.getType(in);
            if (StrUtil.isBlank(type)) {
                return baseName + "." + ImgUtil.IMAGE_TYPE_JPG;
            }
            String finalFilename = baseName + type;
            if (!FileUtils.checkAllowDownload(finalFilename)) {
                return baseName + "." + ImgUtil.IMAGE_TYPE_JPG;
            }
            return finalFilename;
        } catch (Exception e) {
            return baseName + "." + ImgUtil.IMAGE_TYPE_JPG;
        }
    }

    public InputStream downloadImageAsStream(String imageUrl) {
        return restClient.get().uri(imageUrl).retrieve().body(InputStream.class);
    }


    /**
     * 返回字节数组（小文件适用）,大文件非常占用内存，请使用downloadImageAsStream
     *
     * @param imageUrl
     * @return
     */
    public byte[] downloadImageAsBytes(String imageUrl) {
        return restClient.get().uri(imageUrl).retrieve().body(byte[].class);
    }


    /**
     * 将 HTML 中的外链图片转为 文件服务器图片 内嵌
     */
    @Override
    public String htmlImageToInternalLinks(String html) {
        Document doc = Jsoup.parse(html);

        // 只选 http/https 开头的
        Elements imgTags = doc.select("img[src^=http]");

        for (Element img : imgTags) {
            String src = img.attr("src");
            try {
                String imagePath = saveImage(src);
                // 替换 src
                img.attr("src", imagePath);
            } catch (Exception e) {
                // 可选：保留原链接 or 移除 img 标签
                log.error("图片转换失败,保留原链接: {}", src, e);
            }
        }

        return doc.html();
    }
}
