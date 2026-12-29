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
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.retry.RetryContext;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.retry.support.RetrySynchronizationManager;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.*;

import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

@Component
@Slf4j
public class OfficeHelper {

    private final RestClient restClient;

    private final FileProcessingConfig fileProcessingConfig;

    private static final int SOCKET_TIMEOUT = 20;

    /** 转 PDF 失败后额外重试次数（不含首次）；共最多 1 + 3 = 4 次调用，全部失败才进入 recover */
    private static final int PDF_CONVERT_MAX_RETRIES = 3;

    public OfficeHelper(RestClient.Builder restClientBuilder, FileProcessingConfig fileProcessingConfig) {
        // 1. 创建连接管理器 (PoolingHttpClientConnectionManager)
        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager();

        // 2. 设置连接配置 (替代已过时的 setConnectionTimeout)
        // 这里设置连接超时为 5 秒
        connectionManager.setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.of(Duration.ofSeconds(10))).setSocketTimeout(Timeout.of(Duration.ofMinutes(SOCKET_TIMEOUT))).build());

        // 3. 构建 HttpClient
        CloseableHttpClient httpClient = HttpClientBuilder.create().setConnectionManager(connectionManager).build();

        // 4. 包装为 Spring 的 RequestFactory
        ClientHttpRequestFactory requestFactory = new HttpComponentsClientHttpRequestFactory(httpClient);

        // 5. 构建 RestClient
        this.restClient = restClientBuilder.requestFactory(requestFactory)
                .defaultHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36")
                .build();
        // 可选：全局配置 User-Agent、超时等
        this.fileProcessingConfig = fileProcessingConfig;
    }

    /** 是否配置了 Office 转 PDF 服务；未配置时 .doc/.ppt 无法处理。 */
    public boolean isConfigured() {
        return fileProcessingConfig != null
                && fileProcessingConfig.getOffice() != null
                && StrUtil.isNotBlank(fileProcessingConfig.getOffice().getUrl());
    }

    @Retryable(
            maxAttempts = 4,
            retryFor = {
                    IOException.class,
                    SocketTimeoutException.class,
                    ResourceAccessException.class,
                    RestClientException.class,
                    RuntimeException.class
            },
            noRetryFor = {
                    IllegalArgumentException.class,
                    NullPointerException.class,
                    IllegalStateException.class,
                    ServiceException.class
            },
            backoff = @Backoff(
                    delay = 5000,
                    multiplier = 2,
                    maxDelay = 20000
            ),
            recover = "convertToPdfRecover"
    )
    public String convertToPdf(Path path) throws Exception {
        if (!isConfigured()) {
            throw new ServiceException("未配置 Office 转 PDF 服务（file.office.url），无法处理 .doc/.ppt");
        }
        RetryContext retryContext = RetrySynchronizationManager.getContext();
        int retryCount = retryContext != null ? retryContext.getRetryCount() : 0;

        if (retryCount > 0) {
            log.info("Office 转 PDF 重试中 → 第 {}/{} 次重试，文件：{}", retryCount, PDF_CONVERT_MAX_RETRIES, path);
        } else {
            log.info("Office 转 PDF 开始，文件：{}", path);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("files", new FileSystemResource(path));

        Resource resource = restClient.post()
                .uri(fileProcessingConfig.getOffice().getUrl())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(Resource.class);

        if (resource == null) {
            throw new RuntimeException("未能下载 PDF：响应为空");
        }

        Path directory = Paths.get(WanjiConfig.getPdfPath());
        createPdfDirectory(directory);
        String fileName = IdUtil.getSnowflakeNextIdStr() + ".pdf";
        Path outputPath = Paths.get(WanjiConfig.getPdfPath(), fileName);

        try (InputStream in = resource.getInputStream()) {
            Files.copy(in, outputPath);
        }
        return FileUploadUtils.getPathFileName(WanjiConfig.getPdfPath(), fileName);
    }

    @Recover
    public String convertToPdfRecover(Throwable e, Path path) {
        if (e instanceof HttpStatusCodeException ex) {
            HttpStatusCode statusCode = ex.getStatusCode();
            String responseBody = ex.getResponseBodyAsString();
            HttpHeaders responseHeaders = ex.getResponseHeaders();
            String gotenbergTrace = responseHeaders != null ? responseHeaders.getFirst("Gotenberg-Trace") : "N/A";

            log.error("调用 office 转 PDF 服务失败 - 状态码: {}, Gotenberg-Trace: {}, 响应体: {}, 请求 URL: {}",
                    statusCode.value(), gotenbergTrace, responseBody, fileProcessingConfig.getOffice().getUrl(), e);
        } else if (e instanceof RestClientException) {
            log.error("调用 转PDF 服务发生网络或通信异常, url: {}",
                    fileProcessingConfig.getOffice().getUrl(), e);
        } else {
            log.error("转换过程中发生未知异常, url: {}",
                    fileProcessingConfig.getOffice().getUrl(), e);
        }

        log.error("Office 转 PDF 在 {} 次重试后仍失败，path={}", PDF_CONVERT_MAX_RETRIES, path);
        String brief = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        if (brief.length() > 200) {
            brief = brief.substring(0, 200);
        }
        throw new ServiceException("Office 转 PDF 失败（已重试 " + PDF_CONVERT_MAX_RETRIES + " 次）: " + brief);
    }

    private void createPdfDirectory(Path directory) {
        if (!Files.isDirectory(directory)) {
            try {
                Files.createDirectory(directory);
            } catch (IOException e) {
                log.error("创建目录失败：{}", directory);
                throw new RuntimeException(e);
            }
        }
    }
}
