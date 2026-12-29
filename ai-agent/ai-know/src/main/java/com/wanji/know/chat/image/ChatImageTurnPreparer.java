package com.wanji.know.chat.image;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.service.IAiChatAttachmentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.content.Media;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 当前轮附件分流：图片原图 Media 与文档/OCR 文本附件分离。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatImageTurnPreparer {

    private final IAiChatAttachmentService attachmentService;

    private final ImageMediaSupport imageMediaSupport;

    private final ProfileFileResolver profileFileResolver;

    /**
     * 新发送：附件必须尚未绑定消息，且属于当前会话与上传人。
     */
    public PreparedTurn prepareNew(AiChatSession session, List<Long> attachmentIds,
            ChatModelCapability capability) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return PreparedTurn.empty();
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long id : attachmentIds) {
            if (id == null || id <= 0) {
                throw new ServiceException("附件不存在、已绑定或无权访问");
            }
            uniqueIds.add(id);
        }
        List<AiChatAttachment> rows = attachmentService.getAttachmentsByIds(uniqueIds);
        if (rows.size() != uniqueIds.size()) {
            throw new ServiceException("附件不存在、已绑定或无权访问");
        }
        Map<Long, AiChatAttachment> byId = new LinkedHashMap<>();
        for (AiChatAttachment row : rows) {
            byId.put(row.getId(), row);
        }
        List<AiChatAttachment> ordered = new ArrayList<>(uniqueIds.size());
        for (Long id : uniqueIds) {
            ordered.add(byId.get(id));
        }
        return prepare(session, ordered, true, capability);
    }

    /**
     * 重新生成：不信任前端回传附件 ID，按原用户消息读取全部已绑定附件。
     */
    public PreparedTurn prepareRegenerate(AiChatSession session, Long originalUserMessageId,
            ChatModelCapability capability) {
        if (originalUserMessageId == null) {
            return PreparedTurn.empty();
        }
        List<AiChatAttachment> rows = attachmentService.getAttachmentsByMessageId(originalUserMessageId);
        return prepare(session, rows, false, capability);
    }

    public List<Message> attachImages(List<Message> messages, List<Media> images) {
        return imageMediaSupport.attachToCurrentUserMessage(messages, images);
    }

    private PreparedTurn prepare(AiChatSession session, List<AiChatAttachment> rows,
            boolean requireUnbound, ChatModelCapability capability) {
        if (rows == null || rows.isEmpty()) {
            return PreparedTurn.empty();
        }
        List<Long> originalIds = new ArrayList<>(rows.size());
        List<Long> documentIds = new ArrayList<>();
        List<Path> imagePaths = new ArrayList<>();
        for (AiChatAttachment row : rows) {
            if (row == null || row.getId() == null
                    || !session.getId().equals(row.getSessionId())) {
                throw new ServiceException("附件不存在、已绑定或无权访问");
            }
            if (requireUnbound && row.getMessageId() != null) {
                throw new ServiceException("附件不存在、已绑定或无权访问");
            }
            if (!isLegacyAnonymousKey(session.getUserKey())
                    && !StrUtil.equals(session.getUserKey(), row.getCreateBy())) {
                throw new ServiceException("附件不存在、已绑定或无权访问");
            }
            originalIds.add(row.getId());
            if (DocumentType.isImageType(row.getFileType())) {
                if (capability.multimodal()) {
                    imagePaths.add(resolveFile(row));
                } else {
                    ensureOcrReady(row, capability);
                    documentIds.add(row.getId());
                }
            } else {
                documentIds.add(row.getId());
            }
        }
        List<Media> images = capability.multimodal()
                ? imageMediaSupport.prepareCurrentTurnMedia(imagePaths)
                : List.of();
        return new PreparedTurn(originalIds, documentIds, images);
    }

    private Path resolveFile(AiChatAttachment attachment) {
        try {
            return profileFileResolver.resolve(attachment.getFilePath());
        } catch (ServiceException e) {
            throw new ServiceException("图片文件不可用，attachmentId=" + attachment.getId());
        }
    }

    private static void ensureOcrReady(AiChatAttachment attachment, ChatModelCapability capability) {
        boolean ready = "success".equals(attachment.getParseStatus())
                && StrUtil.isNotBlank(attachment.getContentText());
        if (ready) {
            return;
        }
        if ("skipped".equals(attachment.getParseStatus())) {
            throw new ServiceException(
                    "当前模型未开启多模态，图片尚未进行文字识别。请重新上传图片，或切换支持多模态的模型后重试");
        }
        if (!capability.image2TextEnabled()) {
            throw new ServiceException(
                    "未启用 OCR（Image2Text）模型，无法识别图片。"
                            + "请在模型管理中启用 Image2Text 模型，或为当前对话模型开启多模态后重试");
        }
        if ("pending".equals(attachment.getParseStatus())
                || "processing".equals(attachment.getParseStatus())) {
            throw new ServiceException("图片正在识别，请稍后重试");
        }
        throw new ServiceException("图片识别失败，请重新上传图片，或切换支持多模态的模型后重试");
    }

    private static boolean isLegacyAnonymousKey(String userKey) {
        return StrUtil.isBlank(userKey) || "default".equals(userKey);
    }
}
