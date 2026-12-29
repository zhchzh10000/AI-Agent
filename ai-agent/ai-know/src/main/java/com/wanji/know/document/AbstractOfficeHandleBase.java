package com.wanji.know.document;

import cn.hutool.core.date.TimeInterval;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.document.helper.OfficeHelper;
import com.wanji.know.document.helper.PdfHelper;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;

@Slf4j
public abstract class AbstractOfficeHandleBase extends AbstractPdfHandleBase {

    private final OfficeHelper officeHelper;

    /**
     * 附件 Office 解析等场景：不走 HTML 预览、不写预览列（与知识库主链路六参构造区分）。
     */
    public AbstractOfficeHandleBase(IKbDocumentService kbDocumentService, PdfHelper pdfHelper, ExecutorService ioThreadPool,
            @Qualifier("ocrPageExecutor") ExecutorService ocrPageExecutor, OfficeHelper officeHelper) {
        super(kbDocumentService, pdfHelper, ioThreadPool, null, null, ocrPageExecutor);
        this.officeHelper = officeHelper;
    }

    public AbstractOfficeHandleBase(IKbDocumentService kbDocumentService, PdfHelper pdfHelper, ExecutorService ioThreadPool,
            ExecutorService previewExecutor, AiDocumentsMapper aiDocumentsMapper,
            @Qualifier("ocrPageExecutor") ExecutorService ocrPageExecutor, OfficeHelper officeHelper) {
        super(kbDocumentService, pdfHelper, ioThreadPool, previewExecutor, aiDocumentsMapper, ocrPageExecutor);
        this.officeHelper = officeHelper;
    }


    @Override
    public String preHandle(AiDocuments params) {
        log.info("开始处理:{} {}文档", params.getTitle(), params.getDocType());
        if (StrUtil.isBlank(params.getFilePath())) {
            log.error("{}-{}文件不能为空", params.getTitle(), params.getId());
            throw new RuntimeException("文件不能为空");
        }
        final TimeInterval timer = new TimeInterval();
        // 规范化路径：消除连续斜杠，避免 Path traversal 误报
        String filePath = params.getFilePath().replaceAll("/+", "/").trim();
        // 获取文件真实路径
        Path realPath = FileUploadUtils.getRealPath(filePath);
        // 判断文件是否存在
        if (!Files.isRegularFile(realPath)) {
            log.error("{}-{}文件不存在:{}", params.getTitle(), params.getDocType(), realPath);
            throw new RuntimeException("文件不存在");
        }
        File file = realPath.toFile();
        params.setFileSize(file.length());
        String pdfUrl;
        try {
            pdfUrl = officeHelper.convertToPdf(realPath);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (StrUtil.isBlank(pdfUrl)) {
            log.error("{}文档{}-{}处理异常，LibreOffice没有生成PDF文档", params.getDocType(), params.getTitle(), params.getId());
            throw new RuntimeException(StrUtil.format("{}文档{}-{}处理异常，LibreOffice没有生成PDF文档", params.getDocType(), params.getTitle(), params.getId()));
        }
        log.info("{}转pdf处理完成，耗时：{}", params.getDocType(), timer.intervalPretty());
        return pdfUrl;
    }

    /**
     * 是否走 POI 直解（docx / pptx）。传统二进制 doc / ppt 仍走 LibreOffice→PDF 的
     * {@link AbstractPdfHandleBase} 结构化路径（保持现状不改），返回 {@code false}。
     */
    protected boolean poiDirect() {
        return false;
    }

    /**
     * POI 直解为结构化 Markdown。仅 {@link #poiDirect()} 为 true 的子类需实现。
     */
    protected String parsePoiMarkdown(File file) throws Exception {
        throw new UnsupportedOperationException("poiDirect(false) 不应调用 parsePoiMarkdown");
    }

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        if (!poiDirect()) {
            // 传统 doc/ppt：沿用 preHandle 转 PDF → 结构化 PDF 解析路径。
            return super.execute(params);
        }
        File file = resolveSourceFile(params);
        params.setFileSize(file.length());
        String markdown;
        try {
            markdown = parsePoiMarkdown(file);
        } catch (Exception e) {
            log.error("KB {} POI 直解失败, docId={}", params.getDocType(), params.getId(), e);
            throw new RuntimeException(params.getDocType() + " 解析失败：" + e.getMessage(), e);
        }
        log.info("KB {} POI 结构化 Markdown 提取完成: docId={}, chars={}",
                params.getDocType(), params.getId(), markdown.length());
        return persistMarkdownChunks(params, markdown);
    }

    private File resolveSourceFile(AiDocuments params) {
        if (StrUtil.isBlank(params.getFilePath())) {
            throw new RuntimeException("文件不能为空");
        }
        String filePath = params.getFilePath().replaceAll("/+", "/").trim();
        Path realPath = FileUploadUtils.getRealPath(filePath);
        if (!Files.isRegularFile(realPath)) {
            throw new RuntimeException("文件不存在: " + realPath);
        }
        return realPath.toFile();
    }
}
