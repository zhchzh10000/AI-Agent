package com.wanji.know.document.helper;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.net.HttpHeaders;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.config.FileProcessingConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

@Component
@Slf4j
public class DifyHelper {

    private final RestClient restClient;

    private final FileProcessingConfig fileProcessingConfig;

    public DifyHelper(RestClient.Builder restClientBuilder, FileProcessingConfig fileProcessingConfig) {
        // 可选：全局配置 User-Agent、超时等
        this.restClient = restClientBuilder.defaultHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36").build();
        this.fileProcessingConfig = fileProcessingConfig;
    }


    public String convertToPdf(String url) {
        String pdfUrl = convertToPdfTool(url);
        if (StrUtil.isNotBlank(pdfUrl)) {
            log.info("docx转pdf成功：{}", pdfUrl);
            String fileName = IdUtil.getSnowflakeNextIdStr() + ".pdf";
            Path pdfDirectory = Paths.get(WanjiConfig.getPdfPath());
            if (!Files.isDirectory(pdfDirectory)) {
                try {
                    Files.createDirectory(pdfDirectory);
                } catch (IOException e) {
                    log.error("创建目录失败：{}", pdfDirectory);
                    throw new RuntimeException(e);
                }
            }
            Path pdfPath = pdfDirectory.resolve(fileName);
            downloadPdfAsStream(pdfUrl, pdfPath);
            log.info("pdf保存成功：{}", pdfPath);
            return FileUploadUtils.getPathFileName(WanjiConfig.getPdfPath(), fileName);
        }
        return null;
    }


    public String convertToPdfTool(String url) {
        if (StrUtil.isBlank(fileProcessingConfig.getDownloadUrl())
                || StrUtil.isBlank(fileProcessingConfig.getDify().getUrl())
                || StrUtil.isBlank(fileProcessingConfig.getDify().getToken())) {
            throw new ServiceException("未配置 Dify 文档转换服务（file.download-url / file.dify.url / file.dify.token）");
        }
        String finalUrl = fileProcessingConfig.getDownloadUrl() + url;

        // 构建请求体为 Map（等价于 JSON）
        Map<String, Object> requestBody = Map.of("response_mode", "blocking", "user", "hcy@wj.com", "inputs", Map.of("file", Map.of("transfer_method", "remote_url", "url", finalUrl, "type", "document")));

        log.info("docx转pdf接口地址：{}", fileProcessingConfig.getDify().getUrl());
        log.info("docx转pdf接口请求体：{}", JSONUtil.toJsonStr(requestBody));

        try {
            // 3. RestClient 核心调用逻辑（同步，无响应式方法）
            JsonNode response = restClient.post()
                    .uri(fileProcessingConfig.getDify().getUrl()) // 设置接口地址
                    // 设置请求头（授权 + Content-Type）
                    .header(HttpHeaders.AUTHORIZATION, fileProcessingConfig.getDify().getToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    // 设置请求体（RestClient 直接传 Map，自动转 JSON）
                    .body(requestBody)
                    // 执行请求并获取响应体（直接返回 JsonNode，无需 block/bodyToMono）
                    .retrieve()
                    // 核心：拦截所有非 2xx 状态码（除 200 外的所有异常状态）
                    .onStatus(
                            // 1. 形参类型为 HttpStatusCode（而非 HttpStatus）
                            HttpStatusCode::isError,
                            // 处理逻辑：获取状态码和响应体，抛出自定义异常
                            (request, responseDetails) -> {
                                // 获取状态码
                                HttpStatusCode statusCode = responseDetails.getStatusCode();
                                // 获取响应体（转为字符串，方便日志打印）
                                String errorBody = new String(responseDetails.getBody().readAllBytes());
                                // 打印精准的错误日志
                                log.error("转PDF接口返回非200状态码！状态码：{}，响应体：{}，请求URL：{}",
                                        statusCode, errorBody, fileProcessingConfig.getDify().getUrl());
                                // 抛出包含详细信息的异常，外层捕获
                                responseDetails.getBody();
                                throw new RestClientResponseException(
                                        "接口返回错误状态码：" + statusCode,
                                        statusCode.value(),
                                        responseDetails.getStatusText(),
                                        responseDetails.getHeaders(),
                                        responseDetails.getBody().readAllBytes(),
                                        null
                                );
                            }
                    )
                    .body(JsonNode.class);

            // 4. 打印原始响应，方便排查
            log.info("转PDF接口原始响应：{}", response == null ? "null" : response.toString());

            // 5. 分步解析 JSON，避免空指针
            if (response == null) {
                log.error("转PDF接口返回响应为空！");
                return null;
            }
            JsonNode dataNode = response.get("data");
            if (dataNode == null) {
                log.error("响应中未找到 data 节点！响应体：{}", response);
                return null;
            }
            JsonNode outputsNode = dataNode.get("outputs");
            if (outputsNode == null) {
                log.error("data 节点下未找到 outputs 节点！响应体：{}", response);
                return null;
            }
            JsonNode fileNode = outputsNode.get("file");
            if (fileNode == null || !fileNode.isArray() || fileNode.isEmpty()) {
                log.error("outputs 节点下 file 数组为空或不存在！响应体：{}", response);
                return null;
            }
            JsonNode firstFileNode = fileNode.get(0);
            JsonNode urlNode = firstFileNode.get("url");
            if (urlNode == null || urlNode.asText().isEmpty()) {
                log.error("第一个文件节点中未找到有效 url！文件节点：{}", firstFileNode);
                return null;
            }

            String pdfUrl = urlNode.asText();
            log.info("成功获取PDF下载地址：{}", pdfUrl);
            return pdfUrl;

        } catch (RestClientException e) {
            // 6. 捕获 RestClient 所有异常（网络超时、4xx/5xx、解析失败等）
            log.error("调用转PDF接口失败！请求URL：{}，请求体：{}，异常信息：{}",
                    fileProcessingConfig.getDify().getUrl(), requestBody, e.getMessage(), e);
        } catch (NullPointerException e) {
            log.error("解析JSON响应时发生空指针异常", e);
        } catch (Exception e) {
            log.error("转PDF工具方法执行异常", e);
        }
        return null;
    }


    /**
     * 流式下载 PDF 到本地文件（不占用大量内存）
     *
     * @param pdfUrl     PDF 的完整 URL（含签名）
     * @param outputPath 保存路径，如 "/data/pdfs/output.pdf"
     */
    public void downloadPdfAsStream(String pdfUrl, Path outputPath) {
        try {
            Resource resource = restClient
                    .get()
                    .uri(pdfUrl)
                    .retrieve()
                    .body(Resource.class);

            if (resource == null) {
                throw new RuntimeException("未能下载 PDF：响应为空");
            }

            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, outputPath);
            }

        } catch (IOException e) {
            throw new RuntimeException("下载或保存 PDF 失败: " + pdfUrl, e);
        }
    }
}
