package com.wanji.know.document;

import com.wanji.know.constant.DocumentType;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.document.annotation.DocumentHandle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 附件文档解析器
 * 复用知识库文档解析流程，但不保存到ES
 * 启动时缓存处理器映射，解析时 O(1) 查找，避免每次 getBeansOfType + 反射
 *
 * @author wanji
 * @date 2026-02-06
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AttachmentDocumentParser implements InitializingBean {

    private final ApplicationContext applicationContext;

    /** 附件专用处理器（类名含 Attachment），按 DocumentType 查找 */
    private final Map<DocumentType, AbstractDocumentHandleBase<?, ?>> attachmentHandlerMap = new EnumMap<>(DocumentType.class);
    /** 普通处理器兜底，按 DocumentType 查找 */
    private final Map<DocumentType, AbstractDocumentHandleBase<?, ?>> normalHandlerMap = new EnumMap<>(DocumentType.class);

    @Override
    @SuppressWarnings("unchecked")
    public void afterPropertiesSet() {
        Map<String, AbstractDocumentHandleBase<?, ?>> beans = applicationContext.getBeansOfType((Class<AbstractDocumentHandleBase<?, ?>>) (Class<?>) AbstractDocumentHandleBase.class);
        for (AbstractDocumentHandleBase<?, ?> handler : beans.values()) {
            DocumentHandle annotation = handler.getClass().getAnnotation(DocumentHandle.class);
            if (annotation == null) {
                continue;
            }
            DocumentType type = annotation.value();
            if (type == null) {
                continue;
            }
            boolean isAttachment = handler.getClass().getSimpleName().contains("Attachment");
            if (isAttachment) {
                attachmentHandlerMap.put(type, handler);
            } else {
                normalHandlerMap.put(type, handler);
            }
        }
    }

    /**
     * 解析附件内容
     *
     * @param attachment 附件实体
     * @return 解析后的文本内容
     */
    public String parse(AiChatAttachment attachment) {
        log.info("开始解析附件：attachmentId={}, fileName={}, fileType={}",
                attachment.getId(), attachment.getFileName(), attachment.getFileType());

        try {
            AiDocuments aiDocuments = convertToAiDocuments(attachment);
            DocumentType documentType = DocumentType.fromType(attachment.getFileType().toLowerCase());
            AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> handler = getAttachmentHandler(documentType);

            if (handler == null) {
                throw new RuntimeException("不支持的文件类型：" + attachment.getFileType());
            }

            List<AiChunks> chunks = handler.execute(aiDocuments);
            String contentText = chunks.stream()
                    .map(AiChunks::getContentPlain)
                    .filter(content -> content != null && !content.trim().isEmpty())
                    .collect(Collectors.joining("\n\n"));

            log.info("附件解析成功：attachmentId={}, chunksCount={}, contentLength={}",
                    attachment.getId(), chunks.size(), contentText.length());

            return contentText;
        } catch (Exception e) {
            log.error("附件解析失败：attachmentId={}, fileName={}", attachment.getId(), attachment.getFileName(), e);
            throw new RuntimeException("附件解析失败：" + e.getMessage(), e);
        }
    }

    /**
     * 获取附件处理器：优先 Attachment*Handle，否则用普通处理器（O(1) 查找，无反射）
     */
    @SuppressWarnings("unchecked")
    private AbstractDocumentHandleBase<AiDocuments, List<AiChunks>> getAttachmentHandler(DocumentType documentType) {
        AbstractDocumentHandleBase<?, ?> handler = attachmentHandlerMap.get(documentType);
        if (handler != null) {
            return (AbstractDocumentHandleBase<AiDocuments, List<AiChunks>>) handler;
        }
        return (AbstractDocumentHandleBase<AiDocuments, List<AiChunks>>) normalHandlerMap.get(documentType);
    }

    /**
     * 将 AiChatAttachment 转换为 AiDocuments（临时对象）
     */
    private AiDocuments convertToAiDocuments(AiChatAttachment attachment) {
        AiDocuments aiDocuments = new AiDocuments();
        aiDocuments.setId(attachment.getId()); // 使用附件ID作为临时ID
        aiDocuments.setTitle(attachment.getFileName());
        aiDocuments.setDocType(attachment.getFileType().toLowerCase());
        aiDocuments.setFilePath(attachment.getFilePath());
        aiDocuments.setFileSize(attachment.getFileSize());
        // knowledgeId 设置为 null，因为附件不需要关联知识库
        aiDocuments.setKnowledgeId(null);
        return aiDocuments;
    }
}
