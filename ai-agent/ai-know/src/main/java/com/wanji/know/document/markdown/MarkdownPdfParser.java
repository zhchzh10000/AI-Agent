package com.wanji.know.document.markdown;

import cn.hutool.core.date.TimeInterval;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.config.OcrConcurrencyLimiter;
import com.wanji.know.document.helper.PdfHelper;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;

/**
 * PDF → Markdown 解析器（Apache PDFBox + 自定义 CollectingPdfStripper）。
 *
 * <p>从 knowledge-base-backend 的 FileParserServiceImpl.parsePdf 移植主流程，并融合 ai-agent 现有的
 * 扫描页 Vision OCR 兜底（{@link PdfHelper#convertPdfToText}）。</p>
 *
 * <p><b>与参考项目的差异：</b>不提取/上传图片到对象存储（附件场景图片走 Vision OCR 更有用），故
 * {@link CollectingPdfStripper#setImagePlacements} 不注入图片，图片合并逻辑保持空实现。</p>
 *
 * <p><b>扫描页 OCR 融合：</b>{@link CollectingPdfStripper} 依赖文本层；对无文本层的扫描页，
 * 先用 {@link PDFTextStripper} 逐页探测，空页则渲染成图后调 {@link PdfHelper#convertPdfToText} 拿 OCR 文本，
 * 作为普通段落拼入 Markdown（OCR 文本天然无结构，不做坐标反推）。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
@Slf4j
public class MarkdownPdfParser {

    private final PdfHelper pdfHelper;
    private final ExecutorService ocrPageExecutor;
    private final OcrConcurrencyLimiter ocrConcurrencyLimiter;

    public MarkdownPdfParser(PdfHelper pdfHelper,
            ExecutorService ocrPageExecutor,
            OcrConcurrencyLimiter ocrConcurrencyLimiter) {
        this.pdfHelper = pdfHelper;
        this.ocrPageExecutor = ocrPageExecutor;
        this.ocrConcurrencyLimiter = ocrConcurrencyLimiter;
    }

    public String parse(File file) throws Exception {
        try (PDDocument document = Loader.loadPDF(file)) {
            int totalPages = document.getNumberOfPages();
            if (totalPages <= 0) {
                return "";
            }
            log.info("PDF加载成功：pages={}, file={}", totalPages, file.getName());

            // Step 1: 逐页探测文本层，无文本层的扫描页走 Vision OCR，收集扫描页 OCR 结果（带页码）
            List<OcrPage> ocrPages = extractScannedPageOcr(document, totalPages, file.getName());

            // Step 2: 用 CollectingPdfStripper 对「有文本层」的页做结构化反推；扫描页 OCR 文本按页序拼入
            String structuredMd = buildStructuredMarkdown(document, ocrPages);

            if (StrUtil.isNotBlank(structuredMd)) {
                return structuredMd;
            }

            // 降级：自定义提取器为空时，用标准 PDFTextStripper 兜底（不做 \\s+ 抹平，只 clean）
            log.warn("CollectingPdfStripper 提取为空，降级到标准 PDFTextStripper");
            PDFTextStripper fallbackStripper = new PDFTextStripper();
            fallbackStripper.setSortByPosition(true);
            fallbackStripper.setSuppressDuplicateOverlappingText(true);
            String text = fallbackStripper.getText(document);
            return MarkdownCleaner.clean(text != null ? text : "");
        }
    }

    /**
     * 逐页探测文本层：有文本层的页跳过（交由 {@link CollectingPdfStripper} 反推结构）；
     * 无文本层的扫描页渲染成图后走 Vision OCR，返回 OCR 结果（带页码，按页序）。
     *
     * <p>扫描页 OCR 可并行（与现有 AbstractPdfHandleBase 的并行策略一致）。
     * 文本层探测只做一次，结果直接用于后续拼接，避免重复跑 PDFTextStripper。</p>
     */
    private List<OcrPage> extractScannedPageOcr(PDDocument document, int totalPages, String fileName) throws Exception {
        PDFTextStripper textStripper = new PDFTextStripper();
        textStripper.setSortByPosition(true);
        PDFRenderer pdfRenderer = new PDFRenderer(document);

        Semaphore ocrSemaphore = getOcrSemaphore();
        boolean parallelOcr = ocrPageExecutor != null && ocrSemaphore != null;

        // 仅对扫描页提交 OCR 任务，null 占位表示该页有文本层，无需 OCR
        @SuppressWarnings("unchecked")
        CompletableFuture<String>[] scanPageFutures = new CompletableFuture[totalPages];
        int scannedCount = 0;

        for (int i = 1; i <= totalPages; i++) {
            textStripper.setStartPage(i);
            textStripper.setEndPage(i);
            String rawText = textStripper.getText(document);
            if (StrUtil.isNotBlank(rawText)) {
                // 有文本层：交给 stripper 反推，此处不做 OCR
                continue;
            }
            // 扫描页：渲染 + OCR
            scannedCount++;
            final int pageNum = i;
            BufferedImage img = pdfRenderer.renderImageWithDPI(i - 1, 300);
            if (parallelOcr) {
                try {
                    ocrSemaphore.acquire();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("OCR 处理过程中断", e);
                }
                final BufferedImage imgForWorker = img;
                scanPageFutures[i-1] = CompletableFuture.supplyAsync(() -> {
                    try {
                        return runOcr(imgForWorker, pageNum);
                    } finally {
                        ocrSemaphore.release();
                    }
                }, ocrPageExecutor);
            } else {
                scanPageFutures[i-1] = CompletableFuture.completedFuture(runOcr(img, pageNum));
            }
        }
        if (scannedCount > 0) {
            log.info("扫描页OCR 开始 file={} 扫描页数={}/{} {}, 并行={}",
                    fileName, scannedCount, totalPages, parallelOcr ? "异步" : "同步");
        }

        final TimeInterval ocrTimer = new TimeInterval();
        List<OcrPage> result = new ArrayList<>();
        int doneIndex = 0;
        for (int i = 0; i < totalPages; i++) {
            if (scanPageFutures[i] == null) {
                continue; // 有文本层的页，无 OCR 结果
            }
            doneIndex++;
            String content = awaitPageText(scanPageFutures[i]);
            log.info("扫描页OCR 进度 file={} 第{}/{}页完成, 耗时={}",
                    fileName, doneIndex, scannedCount, ocrTimer.intervalPretty());
            if (StrUtil.isNotBlank(content)) {
                result.add(new OcrPage(i + 1, content.trim()));
            }
        }
        if (scannedCount > 0) {
            log.info("扫描页OCR 结束 file={} OCR成功页数={}/{} 耗时={}",
                    fileName, result.size(), scannedCount, ocrTimer.intervalPretty());
        }
        return result;
    }

    /** 扫描页 OCR 结果：页码 + 文本 */
    private record OcrPage(int pageNum, String text) {
    }

    private String runOcr(BufferedImage img, int pageNum) {
        try {
            String content = pdfHelper.convertPdfToText(img);
            return content == null ? "" : content;
        } catch (Exception ex) {
            log.warn("PDF 第{}页 OCR 失败，跳过该页: {}", pageNum, ex.toString());
            return "";
        } finally {
            if (img != null) {
                img.flush();
            }
        }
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
     * 用 CollectingPdfStripper 提取结构化 Markdown，并补入扫描页 OCR 文本。
     *
     * <p>策略：
     * <ul>
     *   <li>{@link CollectingPdfStripper} 对整篇文档做坐标反推：有文本层的页正常产出结构化行，扫描页（无文本层）产出为空。</li>
     *   <li>stripper 输出非空时，把扫描页 OCR 文本按页序追加到末尾（OCR 文本天然无结构，不做坐标反推）。</li>
     *   <li>stripper 输出为空（全扫描文档）时，直接拼接所有扫描页 OCR 文本。</li>
     * </ul>
     * </p>
     *
     * <p>扫描页是否需 OCR 已在 {@link #extractScannedPageOcr} 探测完毕，此处直接消费结果，不重复跑 PDFTextStripper。</p>
     */
    private String buildStructuredMarkdown(PDDocument document, List<OcrPage> ocrPages) throws Exception {
        CollectingPdfStripper stripper = new CollectingPdfStripper();
        // 不注入图片：附件场景不上传图片到对象存储
        String structured = stripper.getText(document);

        if (ocrPages.isEmpty()) {
            return structured;
        }
        String ocrText = String.join("\n\n",
                ocrPages.stream().map(p -> "【第" + p.pageNum() + "页】\n" + p.text()).toList());

        if (StrUtil.isBlank(structured)) {
            // 全扫描文档：直接拼接 OCR 文本
            return MarkdownCleaner.clean(ocrText);
        }
        return MarkdownCleaner.clean(structured + "\n\n" + ocrText);
    }

    private Semaphore getOcrSemaphore() {
        if (ocrConcurrencyLimiter != null) {
            return ocrConcurrencyLimiter.getSemaphore();
        }
        return null;
    }
}
