package com.wanji.know.document;

import cn.hutool.core.date.DateUnit;
import cn.hutool.core.date.TimeInterval;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.config.OcrConcurrencyLimiter;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.constant.PreviewDocumentStatus;
import com.wanji.know.document.helper.PdfHelper;
import com.wanji.know.document.markdown.MarkdownPdfParser;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.exception.EmbedException;
import com.wanji.know.exception.NullDocumentException;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.service.IKbDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
public abstract class AbstractPdfHandleBase extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final IKbDocumentService kbDocumentService;

    private final PdfHelper pdfHelper;

    private final ExecutorService ioThreadPool;

    /** 预览任务；附件解析等场景可为 null */
    private final ExecutorService previewExecutor;

    /** 更新预览列；附件解析等场景可为 null */
    private final AiDocumentsMapper aiDocumentsMapper;

    /** PDF 扫描页 OCR 专用线程池（与 IO / 预览池隔离） */
    private final ExecutorService ocrPageExecutor;

    /**
     * 同时进行 OCR 的上限，避免压垮 OCR 模型服务，默认 4
     */
    @Value("${ai.ocr.max-concurrent:4}")
    private int ocrMaxConcurrent;

    /**
     * 单份 PDF 同时在飞的扫描页数上限（渲染缓冲图），用于防 OOM；≤0 时沿用 max-concurrent。
     */
    @Value("${ai.ocr.max-pages-in-flight:0}")
    private int ocrMaxPagesInFlight;

    /**
     * 是否对扫描页启用多页并行 OCR（渲染仍主线程顺序执行，保证 PDFBox 线程安全）。
     */
    @Value("${ai.ocr.parallel-pages-enabled:true}")
    private boolean ocrParallelPagesEnabled;

    /**
     * fail-document：单页 OCR 异常导致整文档失败（与现网 convertPdfToText 抛错一致）；skip-page：跳过该页视为空。
     */
    @Value("${ai.ocr.page-failure-policy:fail-document}")
    private String ocrPageFailurePolicy;

    private volatile Semaphore ocrSemaphore;
    /**
     * 由子类注入，与附件 OCR 共用同一并发限制
     */
    private OcrConcurrencyLimiter ocrConcurrencyLimiter;

    /** 同文档预览任务进程内互斥，避免重复任务并发争抢同一行锁 */
    private final ConcurrentHashMap<Long, ReentrantLock> previewTaskLocks = new ConcurrentHashMap<>();

    @Value("${ai.preview.db-update.max-retry:3}")
    private int previewDbUpdateMaxRetry;

    @Value("${ai.preview.db-update.retry-backoff-ms:200}")
    private long previewDbUpdateRetryBackoffMs;

    /**
     * 知识库智能分块（PDF/Office 共用 KbSmartSegmenter）的单 chunk 兜底上限（字符）。
     * 兜底把所有块类型（含整块保留的超大表格、无标点无换行的超长段）都压到该长度以内，
     * 防止单 chunk 超过 embedding 模型上下文长度。默认 8000（bge-m3 上下文为 8192 token 量级）。
     */
    @Value("${ai.kb.segment.max-chunk-chars:8000}")
    private int kbSegmentMaxChunkChars;

    public void setOcrConcurrencyLimiter(OcrConcurrencyLimiter limiter) {
        this.ocrConcurrencyLimiter = limiter;
    }

    /**
     * 附件解析等无需 HTML 预览、不写预览状态时使用。
     */
    public AbstractPdfHandleBase(IKbDocumentService kbDocumentService, PdfHelper pdfHelper,
            @Qualifier("ioIntensiveThreadPool") ExecutorService ioThreadPool,
            @Qualifier("ocrPageExecutor") ExecutorService ocrPageExecutor) {
        this(kbDocumentService, pdfHelper, ioThreadPool, null, null, ocrPageExecutor);
    }

    public AbstractPdfHandleBase(IKbDocumentService kbDocumentService, PdfHelper pdfHelper,
            @Qualifier("ioIntensiveThreadPool") ExecutorService ioThreadPool, ExecutorService previewExecutor,
            AiDocumentsMapper aiDocumentsMapper,
            @Qualifier("ocrPageExecutor") ExecutorService ocrPageExecutor) {
        this.kbDocumentService = kbDocumentService;
        this.pdfHelper = pdfHelper;
        this.ioThreadPool = ioThreadPool;
        this.previewExecutor = previewExecutor;
        this.aiDocumentsMapper = aiDocumentsMapper;
        this.ocrPageExecutor = Objects.requireNonNull(ocrPageExecutor, "ocrPageExecutor");
    }

    /**
     * 前置处理
     */
    public abstract String preHandle(AiDocuments params);

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        String pdfUrl = preHandle(params);
        if (StrUtil.isBlank(pdfUrl)) {
            log.error("文件不能为空{}", JSONUtil.toJsonStr(params));
            throw new RuntimeException("文件不能为空");
        }
        log.info("开始处理 docId={} {} PDF文档", params.getId(), params.getTitle());
        final TimeInterval timer = new TimeInterval();
        Path realPath = FileUploadUtils.getRealPath(pdfUrl);
        if (!Files.isRegularFile(realPath)) {
            log.error("文件不存在:{}", realPath);
            throw new RuntimeException("文件不存在");
        }
        File file = realPath.toFile();
        params.setFileSize(file.length());

        // 预览改由前端 vue-office 直接渲染源文件，后端不再生成 HTML、不再依赖 LibreOffice / pdf2htmlEX。
        List<AiChunks> chunks = extractTextChunksFromPdfFile(file, params);
        log.info("PDF文档解析完成 docId={} {} 耗时：{}", params.getId(), params.getTitle(), timer.intervalPretty());
        return chunks;
    }

    /**
     * 仅解析 PDF 文本内容，不转 HTML。供附件解析使用。
     */
    protected List<AiChunks> executeTextOnly(AiDocuments params) {
        String pdfUrl = preHandle(params);
        if (StrUtil.isBlank(pdfUrl)) {
            log.error("文件不能为空{}", JSONUtil.toJsonStr(params));
            throw new RuntimeException("文件不能为空");
        }
        Path realPath = FileUploadUtils.getRealPath(pdfUrl);
        if (!Files.isRegularFile(realPath)) {
            log.error("文件不存在:{}", realPath);
            throw new RuntimeException("文件不存在");
        }
        File file = realPath.toFile();
        params.setFileSize(file.length());
        return extractTextChunksFromPdfFile(file, params);
    }

    private ExecutorService previewExecutorForSubmit() {
        return previewExecutor != null ? previewExecutor : ioThreadPool;
    }

    private void submitAsyncPdfPreview(Long documentId, String pdfUrl) {
        if (documentId == null || previewExecutor == null || aiDocumentsMapper == null) {
            log.debug("跳过异步预览: docId={}, hasPreviewExecutor={}, hasMapper={}", documentId, previewExecutor != null,
                    aiDocumentsMapper != null);
            return;
        }
        previewExecutor.execute(() -> {
            ReentrantLock lock = previewTaskLocks.computeIfAbsent(documentId, k -> new ReentrantLock());
            if (!lock.tryLock()) {
                log.info("跳过重复预览任务: docId={} 已有任务执行中", documentId);
                return;
            }
            try {
                updatePreviewFieldsWithRetry(documentId, PreviewDocumentStatus.PENDING, null, null);
                String html = pdfHelper.convertToHtml(pdfUrl);
                updatePreviewFieldsWithRetry(documentId, PreviewDocumentStatus.SUCCESS, html, null);
            } catch (Exception e) {
                log.error("异步 pdf 转 html 失败, docId={}", documentId, e);
                updatePreviewFieldsWithRetry(documentId, PreviewDocumentStatus.FAILED, null, summarizePreviewError(e));
            } finally {
                lock.unlock();
                previewTaskLocks.remove(documentId, lock);
            }
        });
    }

    private void markPreviewSuccessInDb(AiDocuments params) {
        if (aiDocumentsMapper == null || params.getId() == null) {
            return;
        }
        updatePreviewFieldsWithRetry(params.getId(), PreviewDocumentStatus.SUCCESS, params.getHtmlPath(), null);
    }

    private void markPreviewFailedInDb(AiDocuments params, String err) {
        if (aiDocumentsMapper == null || params.getId() == null) {
            return;
        }
        String msg = err;
        if (msg != null && msg.length() > 500) {
            msg = msg.substring(0, 500);
        }
        updatePreviewFieldsWithRetry(params.getId(), PreviewDocumentStatus.FAILED, null, msg);
    }

    private void updatePreviewFieldsWithRetry(Long documentId, String previewStatus, String htmlPath, String previewError) {
        int maxAttempts = Math.max(1, previewDbUpdateMaxRetry);
        long baseBackoffMs = Math.max(50L, previewDbUpdateRetryBackoffMs);
        RuntimeException lastRetryable = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                aiDocumentsMapper.updatePreviewFields(documentId, previewStatus, htmlPath, previewError);
                return;
            } catch (RuntimeException ex) {
                if (!isRetryableMysqlLockException(ex) || attempt == maxAttempts) {
                    throw ex;
                }
                lastRetryable = ex;
                long sleepMs = baseBackoffMs * attempt;
                log.warn("更新预览状态遇到行锁等待，准备重试: docId={}, status={}, attempt={}/{}, backoff={}ms",
                        documentId, previewStatus, attempt, maxAttempts, sleepMs);
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("预览状态更新重试中断", ie);
                }
            }
        }
        if (lastRetryable != null) {
            throw lastRetryable;
        }
    }

    private boolean isRetryableMysqlLockException(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            String msg = cur.getMessage();
            if (msg != null) {
                String normalized = msg.toLowerCase();
                if (normalized.contains("lock wait timeout exceeded") || normalized.contains("deadlock found")) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static String summarizePreviewError(Throwable t) {
        if (t == null) {
            return "unknown";
        }
        String m = t.getMessage();
        if (StrUtil.isNotBlank(m)) {
            return m.length() > 500 ? m.substring(0, 500) : m;
        }
        return t.getClass().getSimpleName();
    }

    /**
     * 从 PDF 文件提取文本分块（可被 execute / executeTextOnly 复用）。
     * 有文本的页直接取文本，无文本的页（扫描页）先渲染成图再并行做 OCR，以缩短大文档耗时。
     */
    private List<AiChunks> extractTextChunksFromPdfFile(File file, AiDocuments params) {
        // 知识库主链路走「结构化 Markdown + 语义分块」；旧的逐页纯文本路径仅作为无 knowledgeId 的兜底。
        if (params.getKnowledgeId() != null) {
            return extractMarkdownChunksFromPdfFile(file, params);
        }
        List<AiChunks> chunks = new ArrayList<>();

        final TimeInterval timer = new TimeInterval();
        try (PDDocument document = Loader.loadPDF(file)) {
            PDFTextStripper textStripper = new PDFTextStripper();
            PDFRenderer pdfRenderer = new PDFRenderer(document);
            int totalPages = document.getNumberOfPages();
            if (totalPages <= 0) {
                throw new NullDocumentException("PDF 页数为 0，请联系管理员！");
            }

            boolean parallelOcr = ocrParallelPagesEnabled;
            Semaphore pageSlots = parallelOcr ? new Semaphore(effectiveMaxPagesInFlight()) : null;

            @SuppressWarnings("unchecked")
            CompletableFuture<String>[] pageTextFutures = new CompletableFuture[totalPages];

            for (int i = 1; i <= totalPages; i++) {
                textStripper.setStartPage(i);
                textStripper.setEndPage(i);
                String rawText = textStripper.getText(document);
                boolean textLayer = StrUtil.isNotBlank(rawText);

                timer.start(String.valueOf(i));
                if (textLayer) {
                    pageTextFutures[i - 1] = CompletableFuture.completedFuture(rawText);
                } else {
                    BufferedImage img = pdfRenderer.renderImageWithDPI(i - 1, 300);
                    try {
                        if (parallelOcr && pageSlots != null) {
                            pageSlots.acquire();
                            final BufferedImage imgForWorker = img;
                            img = null;
                            final int pageNum = i;
                            pageTextFutures[i - 1] = CompletableFuture.supplyAsync(() -> {
                                try {
                                    return runParallelOcrPage(imgForWorker, pageNum);
                                } finally {
                                    pageSlots.release();
                                }
                            }, ocrPageExecutor);
                        } else {
                            pageTextFutures[i - 1] = CompletableFuture.completedFuture(sequentialOcrScanPage(img, i));
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("OCR 处理过程中断", e);
                    } finally {
                        if (img != null) {
                            img.flush();
                        }
                    }
                }
                long mainMs = timer.interval(String.valueOf(i), DateUnit.MS);
                if (textLayer) {
                    log.info("PDF 第{}页 主线程{}ms [文本层，无渲染/OCR]", i, mainMs);
                } else {
                    log.info("PDF 第{}页 主线程{}ms [扫描页：渲染+槽位等待+提交；OCR={}]",
                            i, mainMs, parallelOcr ? "后台ocr-page-pool" : "同步本线程");
                }
            }

            log.info("PDF 共{}页：主线程提交阶段结束（并行 OCR 可能仍在跑）；随后按页 join 结果并切块、写 ES，该阶段常占大部时间", totalPages);

            boolean docHasContent = false;
            final TimeInterval phaseJoinAndEs = new TimeInterval();
            List<KbDocument> pendingKbBatch = new ArrayList<>();
            List<AiChunks> pendingChunksForKb = new ArrayList<>();
            for (int i = 1; i <= totalPages; i++) {
                String content = awaitPageText(pageTextFutures[i - 1]);
                if (content == null) {
                    content = "";
                }
                content = clean(content);

                if (StrUtil.isBlank(content)) {
                    log.warn("PDF 文档第{}页内容为空", i);
                    continue;
                }

                docHasContent = true;
                log.debug("PDF 文档第{}页处理完成，长度：{},内容：{}", i, content.length(), content);

                AiChunks chunk = new AiChunks();
                chunk.setDocumentId(params.getId());
                chunk.setPageNumber(i);
                chunk.setContentPlain(content);

                chunks.add(chunk);
                if (params.getKnowledgeId() != null) {
                    KbDocument kDocument = new KbDocument();
                    String esContent = chunk.getContentPlain();
                    if (StrUtil.isNotBlank(params.getTitle())) {
                        esContent = "标题：" + params.getTitle().trim() + "\n" + esContent;
                    }
                    kDocument.setContent(esContent);
                    kDocument.setPageNumber(i);
                    kDocument.setStatus(DocumentStatus.ENABLED.getStatus());
                    pendingKbBatch.add(kDocument);
                    pendingChunksForKb.add(chunk);
                }
            }
            if (params.getKnowledgeId() != null && !pendingKbBatch.isEmpty()) {
                kbDocumentService.saveDocumentsBulk(params.getKnowledgeId(), pendingKbBatch);
                for (int j = 0; j < pendingKbBatch.size(); j++) {
                    pendingChunksForKb.get(j).setEsDocId(pendingKbBatch.get(j).getId());
                }
                kbDocumentService.refreshIndex(params.getKnowledgeId());
            }
            log.info("PDF 按页 join+切块+入ES 耗时：{}", phaseJoinAndEs.intervalPretty());
            log.info("PDF 文档解析总耗时（自打开 PDF 起）：{}", timer.intervalPretty());

            if (!docHasContent) {
                log.error("PDF 文档内容全部为空");
                throw new NullDocumentException("PDF 文档内容全部为空，请联系管理员！");
            }

            params.setTotalPages(totalPages);

        } catch (EmbedException e) {
            log.error("获取嵌入向量失败", e);
        } catch (NullDocumentException e) {
            throw new NullDocumentException(e.getMessage());
        } catch (Exception e) {
            log.error("PDF 文档处理异常", e);
            throw new RuntimeException("PDF 文档处理异常，解析文档失败", e);
        }

        return chunks;
    }

    /**
     * 知识库 PDF 主链路：结构化 Markdown 提取（含扫描页 OCR 兜底）+ 语义分块 + 落 ES。
     */
    private List<AiChunks> extractMarkdownChunksFromPdfFile(File file, AiDocuments params) {
        try (PDDocument document = Loader.loadPDF(file)) {
            int totalPages = document.getNumberOfPages();
            if (totalPages <= 0) {
                throw new NullDocumentException("PDF 页数为 0，请联系管理员！");
            }
            params.setTotalPages(totalPages);
            final TimeInterval extractTimer = new TimeInterval();
            String markdown = markdownPdfParser().parse(file);
            log.info("KB PDF 结构化 Markdown 提取完成: docId={}, pages={}, chars={}, 耗时={}",
                    params.getId(), totalPages, markdown.length(), extractTimer.intervalPretty());
            return persistMarkdownChunks(params, markdown);
        } catch (NullDocumentException e) {
            throw new NullDocumentException(e.getMessage());
        } catch (Exception e) {
            log.error("KB PDF 结构化解析异常, docId={}", params.getId(), e);
            throw new RuntimeException("PDF 文档处理异常，解析文档失败", e);
        }
    }

    /**
     * 对结构化 Markdown 做语义分块并落知识库 ES（PDF/Office 共用）。
     * 内容保留空白与结构、pageNumber=起始页、剥离页游标。
     */
    protected List<AiChunks> persistMarkdownChunks(AiDocuments params, String markdown) {
        List<KbSmartSegmenter.Segment> segments =
                new KbSmartSegmenter(1800, 3000, kbSegmentMaxChunkChars).segment(markdown);
        List<AiChunks> chunks = new ArrayList<>();
        if (segments.isEmpty()) {
            throw new NullDocumentException("文档内容全部为空，请联系管理员！");
        }
        final TimeInterval phaseJoinAndEs = new TimeInterval();
        List<KbDocument> pendingKbBatch = new ArrayList<>();
        List<AiChunks> pendingChunksForKb = new ArrayList<>();
        for (KbSmartSegmenter.Segment seg : segments) {
            if (seg.content() == null || seg.content().isBlank()) {
                continue;
            }
            AiChunks chunk = new AiChunks();
            chunk.setDocumentId(params.getId());
            chunk.setPageNumber(seg.startPage() > 0 ? seg.startPage() : 1);
            chunk.setContentPlain(seg.content());
            chunk.setContentFormatted(seg.content());
            chunks.add(chunk);
            if (params.getKnowledgeId() != null) {
                KbDocument kDocument = new KbDocument();
                String esContent = chunk.getContentPlain();
                if (StrUtil.isNotBlank(params.getTitle())) {
                    esContent = "标题：" + params.getTitle().trim() + "\n" + esContent;
                }
                kDocument.setContent(esContent);
                kDocument.setPageNumber(chunk.getPageNumber());
                kDocument.setStatus(DocumentStatus.ENABLED.getStatus());
                pendingKbBatch.add(kDocument);
                pendingChunksForKb.add(chunk);
            }
        }
        if (params.getKnowledgeId() != null && !pendingKbBatch.isEmpty()) {
            kbDocumentService.saveDocumentsBulk(params.getKnowledgeId(), pendingKbBatch);
            for (int j = 0; j < pendingKbBatch.size(); j++) {
                pendingChunksForKb.get(j).setEsDocId(pendingKbBatch.get(j).getId());
            }
            kbDocumentService.refreshIndex(params.getKnowledgeId());
        }
        log.info("KB 语义分块完成：docId={}, chunks={}, 耗时={}",
                params.getId(), chunks.size(), phaseJoinAndEs.intervalPretty());
        return chunks;
    }

    private MarkdownPdfParser markdownPdfParser() {
        return new MarkdownPdfParser(pdfHelper, ocrPageExecutor, ocrConcurrencyLimiter);
    }

    private int effectiveMaxPagesInFlight() {
        int n = ocrMaxPagesInFlight > 0 ? ocrMaxPagesInFlight : ocrMaxConcurrent;
        return Math.max(1, n > 0 ? n : 4);
    }

    private boolean isSkipPageOnOcrFailure() {
        return "skip-page".equalsIgnoreCase(StrUtil.trimToEmpty(ocrPageFailurePolicy));
    }

    private static String awaitPageText(CompletableFuture<String> future) {
        try {
            return future.join();
        } catch (CompletionException ce) {
            Throwable c = ce.getCause();
            if (c instanceof Error err) {
                throw err;
            }
            if (c instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(c != null ? c : ce);
        }
    }

    /**
     * 主线程顺序路径：本页渲染后在本线程 OCR（关闭 {@link #ocrParallelPagesEnabled} 时）。
     */
    private String sequentialOcrScanPage(BufferedImage img, int pageNumber) throws InterruptedException {
        getOcrSemaphore().acquire();
        try {
            String content = pdfHelper.convertPdfToText(img);
            return content == null ? "" : content;
        } catch (Exception ex) {
            if (isSkipPageOnOcrFailure()) {
                log.warn("PDF 第{}页 OCR 失败(skip-page): {}", pageNumber, ex.toString());
                return "";
            }
            throw ex instanceof RuntimeException ? (RuntimeException) ex : new RuntimeException(ex);
        } finally {
            getOcrSemaphore().release();
        }
    }

    /**
     * OCR 池任务：仅处理主线程已渲染的单页图，在 finally 中 flush，配合 {@link #ocrPageExecutor} 与全局限流。
     */
    private String runParallelOcrPage(BufferedImage img, int pageNumber) {
        long t0 = System.currentTimeMillis();
        try {
            getOcrSemaphore().acquire();
            try {
                String content = pdfHelper.convertPdfToText(img);
                return content == null ? "" : content;
            } finally {
                getOcrSemaphore().release();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CompletionException(new RuntimeException("OCR 被中断", e));
        } catch (Exception ex) {
            if (isSkipPageOnOcrFailure()) {
                log.warn("PDF 第{}页 OCR 失败(skip-page): {}", pageNumber, ex.toString());
                return "";
            }
            throw new CompletionException(ex instanceof RuntimeException ? (RuntimeException) ex : new RuntimeException(ex));
        } finally {
            log.debug("PDF 扫描页 OCR 完成 page={} thread={} 耗时ms={}",
                    pageNumber, Thread.currentThread().getName(), System.currentTimeMillis() - t0);
            if (img != null) {
                img.flush();
            }
        }
    }

    /**
     * 清理特殊字符
     */
    private String clean(String content) {
        if (StrUtil.isBlank(content)) {
            return content;
        }
        // 过滤特殊字符如：\r或\n
        return content.replaceAll("\\s+", "").trim();
    }

    private Semaphore getOcrSemaphore() {
        if (ocrConcurrencyLimiter != null) {
            return ocrConcurrencyLimiter.getSemaphore();
        }
        if (ocrSemaphore == null) {
            synchronized (this) {
                if (ocrSemaphore == null) {
                    int n = ocrMaxConcurrent > 0 ? ocrMaxConcurrent : 4;
                    ocrSemaphore = new Semaphore(n);
                }
            }
        }
        return ocrSemaphore;
    }

}
