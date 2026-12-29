package com.wanji.know.document.strategy;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.AbstractDocumentHandleBase;
import com.wanji.know.document.annotation.DocumentHandle;
import com.wanji.know.document.helper.ImageOcrService;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 附件图片解析处理器：识别图片中的文字，写入 contentText。
 * 支持 jpg、jpeg、png、bmp、gif。使用模型工厂 Image2Text；识别为空时不阻塞附件解析。
 */
@Service
@DocumentHandle(value = DocumentType.IMAGE)
@Slf4j
@RequiredArgsConstructor
public class AttachmentImageHandle extends AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> {

    private final ImageOcrService imageOcrService;

    @Override
    public List<AiChunks> execute(AiDocuments params) {
        String filePath = params.getFilePath();
        if (StrUtil.isBlank(filePath)) {
            throw new RuntimeException("图片路径不能为空");
        }
        Path realPath = FileUploadUtils.getRealPath(filePath);
        if (!Files.isRegularFile(realPath)) {
            throw new RuntimeException("图片文件不存在: " + realPath);
        }
        File file = realPath.toFile();

        String ocrText = imageOcrService.recognizeForChatAttachment(file);
        if (StrUtil.isBlank(ocrText)) {
            log.warn("图片 OCR 结果为空: filePath={}", filePath);
            ocrText = "";
        }

        AiChunks chunk = new AiChunks();
        chunk.setDocumentId(params.getId());
        chunk.setPageNumber(1);
        chunk.setContentPlain(ocrText);

        List<AiChunks> chunks = new ArrayList<>();
        chunks.add(chunk);
        return chunks;
    }
}
