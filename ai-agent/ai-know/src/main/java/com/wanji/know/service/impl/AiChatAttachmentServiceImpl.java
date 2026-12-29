package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.TransmittableSecurityContext;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.document.helper.OfficeHelper;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.document.AttachmentDocumentParser;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.dto.response.AttachmentUploadResponse;
import com.wanji.know.mapper.AiChatAttachmentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IAiChatAttachmentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

/**
 * 聊天附件服务实现
 *
 * @author wanji
 * @date 2026-02-03
 */
@Service
@Slf4j
public class AiChatAttachmentServiceImpl extends ServiceImpl<AiChatAttachmentMapper, AiChatAttachment> implements IAiChatAttachmentService {

    private final AttachmentDocumentParser attachmentDocumentParser;
    private final OfficeHelper officeHelper;
    private final AiChatSessionMapper sessionMapper;
    private final ChatModelCapabilityResolver capabilityResolver;
    /** IO 密集型线程池：附件解析在池上后台执行，避免阻塞 /attachments 请求线程 */
    private final ExecutorService ioThreadPool;

    public AiChatAttachmentServiceImpl(AttachmentDocumentParser attachmentDocumentParser,
            OfficeHelper officeHelper, AiChatSessionMapper sessionMapper,
            ChatModelCapabilityResolver capabilityResolver,
            @Qualifier("ioIntensiveThreadPool") ExecutorService ioThreadPool) {
        this.attachmentDocumentParser = attachmentDocumentParser;
        this.officeHelper = officeHelper;
        this.sessionMapper = sessionMapper;
        this.capabilityResolver = capabilityResolver;
        this.ioThreadPool = ioThreadPool;
    }

    @Override
    @Transactional
    public AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName,
            String fileType, Long fileSize) {
        return createAttachment(sessionId, fileName, originalFileName, fileType, fileSize, false, null, null);
    }

    @Override
    @Transactional
    public AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName,
            String fileType, Long fileSize, boolean skipOcr) {
        return createAttachment(sessionId, fileName, originalFileName, fileType, fileSize, skipOcr, null, null);
    }

    @Override
    @Transactional
    public AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName,
            String fileType, Long fileSize, boolean skipOcr, Long aiModelId) {
        return createAttachment(sessionId, fileName, originalFileName, fileType, fileSize, skipOcr, aiModelId, null);
    }

    @Override
    @Transactional
    public AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName,
            String fileType, Long fileSize, boolean skipOcr, Long aiModelId, String uploaderKey) {
        AiChatSession session = sessionId == null ? null : sessionMapper.selectById(sessionId);
        if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
            throw new ServiceException("会话不存在");
        }
        if (StrUtil.isNotBlank(fileType)) {
            DocumentType documentType = DocumentType.fromType(fileType);
            if (documentType == DocumentType.PPT && !officeHelper.isConfigured()) {
                throw new IllegalArgumentException(
                    "未配置 Office 转 PDF 服务（file.office.url），暂不支持 .ppt 附件，"
                        + "请先转换为 .pptx 后重试");
            }
        }
        String uploader = StrUtil.blankToDefault(uploaderKey, SecurityUtils.getUsername());
        if (StrUtil.isBlank(uploader)) {
            uploader = session.getUserKey();
        }
        if (StrUtil.isNotBlank(uploader) && StrUtil.isNotBlank(session.getUserKey())
                && !isLegacyAnonymousKey(session.getUserKey())
                && !uploader.equals(session.getUserKey())) {
            throw new ServiceException("会话不存在或无权访问");
        }

        boolean skipRequested = skipOcr && DocumentType.isImageType(fileType);
        boolean shouldSkipOcr = false;
        if (skipRequested) {
            ChatModelCapability capability = capabilityResolver.resolveForSession(sessionId, aiModelId);
            shouldSkipOcr = capability.multimodal();
            if (!shouldSkipOcr && !capability.image2TextEnabled()) {
                throw new ServiceException(
                    "当前对话模型未开启多模态，且系统未启用 OCR（Image2Text）模型，无法识别图片。"
                        + "请在模型管理中启用 Image2Text 模型，或为当前对话模型开启多模态后重试");
            }
        }

        // 创建附件记录
        AiChatAttachment attachment = new AiChatAttachment();
        attachment.setSessionId(sessionId);
        attachment.setFileName(originalFileName);
        attachment.setFilePath(fileName); // fileName是从/common/upload返回的文件路径
        attachment.setFileType(fileType);
        attachment.setFileSize(fileSize);
        attachment.setParseStatus(shouldSkipOcr ? "skipped" : "pending");
        if (shouldSkipOcr) {
            attachment.setParseProgress(100);
        }
        attachment.setCreateBy(StrUtil.blankToDefault(uploader, "anonymous"));
        attachment.setCreateTime(DateUtils.getNowDate());
        attachment.setUpdateTime(DateUtils.getNowDate());
        this.save(attachment);

        if (!shouldSkipOcr) {
            // 同步把状态改为 processing，前端立即看到「解析中」而不是长时间 pending
            attachment.setParseStatus("processing");
            attachment.setParseProgress(0);
            this.updateById(attachment);

            // 图片与非图片统一走异步解析：接口秒回 processing，前端轮询 GET /attachments/{id} 拿正文。
            // 注意：不能用 this.parseXxx 的 @Async 自调用（会绕过代理退化成同步），这里用显式线程池提交；
            // 复用已落库实体(含自增 id，save 已回填)而非按 id 重读，避免先于创建事务提交读到空行。
            TransmittableSecurityContext.capture();
            CompletableFuture.runAsync(() -> {
                TransmittableSecurityContext.restore();
                try {
                    parseEntity(attachment);
                } catch (Exception e) {
                    log.error("附件异步解析异常 submission: attachmentId={}", attachment.getId(), e);
                }
            }, ioThreadPool);
        }

        AttachmentUploadResponse response = new AttachmentUploadResponse();
        response.setAttachmentId(attachment.getId());
        response.setFileName(attachment.getFileName());
        response.setFileType(attachment.getFileType());
        response.setFileSize(attachment.getFileSize());
        response.setParseStatus(attachment.getParseStatus());
        response.setParseProgress(attachment.getParseProgress() != null ? attachment.getParseProgress() : 0);
        response.setContentText(attachment.getContentText());
        response.setParseError(attachment.getParseError());
        return response;
    }

    /**
     * 对已落库实体执行解析并回写结果。供异步任务（基于捕获实体，避免读竞态）复用。
     */
    private void parseEntity(AiChatAttachment attachment) {
        try {
            String contentText = attachmentDocumentParser.parse(attachment);
            applyParseResult(attachment, contentText, null);
            log.info("附件解析完成：attachmentId={}, status={}", attachment.getId(), attachment.getParseStatus());
        } catch (Exception e) {
            log.error("附件解析失败：attachmentId={}", attachment.getId(), e);
            applyParseResult(attachment, null, e.getMessage());
        }
    }

    @Override
    public void parseAttachmentAsync(Long attachmentId) {
        AiChatAttachment attachment = this.getById(attachmentId);
        if (attachment == null) {
            log.error("附件不存在：attachmentId={}", attachmentId);
            return;
        }
        // 外部兜底：按 id 重读后解析
        parseEntity(attachment);
    }

    private void applyParseResult(AiChatAttachment attachment, String contentText, String error) {
        if (contentText != null && !contentText.isBlank()) {
            attachment.setContentText(contentText.trim());
            attachment.setParseStatus("success");
            attachment.setParseError(null);
        } else {
            attachment.setContentText(null);
            attachment.setParseStatus("failed");
            attachment.setParseError(StrUtil.isNotBlank(error) ? error : "未提取到可用正文");
        }
        attachment.setParseProgress(100);
        attachment.setUpdateTime(DateUtils.getNowDate());
        this.updateById(attachment);
    }

    @Override
    public AiChatAttachment getAttachment(Long attachmentId) {
        return this.getById(attachmentId);
    }

    @Override
    public List<AiChatAttachment> getAttachmentsByIds(Collection<Long> attachmentIds) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return Collections.emptyList();
        }
        return this.listByIds(attachmentIds);
    }

    @Override
    public List<AiChatAttachment> getAttachmentsBySessionId(Long sessionId) {
        return this.list(new LambdaQueryWrapper<AiChatAttachment>()
                .eq(AiChatAttachment::getSessionId, sessionId)
                .orderByAsc(AiChatAttachment::getCreateTime));
    }

    @Override
    public List<Long> getSuccessAttachmentIdsByMessageId(Long messageId) {
        if (messageId == null) {
            return List.of();
        }
        // 只取 id 列，避免为拿 id 而把超大 content_text 全文拉进内存（百万字附件逐条传输是首字延迟的主要来源之一）。
        // 非空判断下推到 SQL：content_text IS NOT NULL 且去空格后非空串。
        List<AiChatAttachment> list = this.list(new LambdaQueryWrapper<AiChatAttachment>()
                .select(AiChatAttachment::getId)
                .eq(AiChatAttachment::getMessageId, messageId)
                .eq(AiChatAttachment::getParseStatus, "success")
                .isNotNull(AiChatAttachment::getContentText)
                .apply("TRIM(content_text) <> ''")
                .orderByAsc(AiChatAttachment::getCreateTime));
        if (list.isEmpty()) {
            return List.of();
        }
        List<Long> ids = new java.util.ArrayList<>();
        for (AiChatAttachment att : list) {
            if (att.getId() != null) {
                ids.add(att.getId());
            }
        }
        return ids;
    }

    @Override
    public List<AiChatAttachment> getAttachmentsByMessageId(Long messageId) {
        if (messageId == null) {
            return List.of();
        }
        return this.list(new LambdaQueryWrapper<AiChatAttachment>()
                .eq(AiChatAttachment::getMessageId, messageId)
                .orderByAsc(AiChatAttachment::getCreateTime));
    }

    @Override
    public List<Long> getAttachmentIdsByMessageId(Long messageId) {
        if (messageId == null) {
            return List.of();
        }
        return this.list(new LambdaQueryWrapper<AiChatAttachment>()
                        .eq(AiChatAttachment::getMessageId, messageId)
                        .eq(AiChatAttachment::getParseStatus, "success")
                        .orderByAsc(AiChatAttachment::getCreateTime))
                .stream()
                .map(AiChatAttachment::getId)
                .filter(id -> id != null && id > 0)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    @Override
    @Transactional
    public void bindAttachmentsToMessage(List<Long> attachmentIds, Long messageId) {
        if (messageId == null || attachmentIds == null || attachmentIds.isEmpty()) {
            return;
        }
        for (Long attachmentId : attachmentIds) {
            if (attachmentId == null) {
                continue;
            }
            AiChatAttachment attachment = this.getById(attachmentId);
            if (attachment == null) {
                continue;
            }
            attachment.setMessageId(messageId);
            attachment.setUpdateTime(DateUtils.getNowDate());
            this.updateById(attachment);
        }
    }

    @Override
    public void assertOwnedByUser(List<Long> attachmentIds, String userKey) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return;
        }
        for (Long attachmentId : attachmentIds) {
            if (attachmentId == null) {
                continue;
            }
            AiChatAttachment attachment = this.getById(attachmentId);
            if (attachment == null
                    || StrUtil.isBlank(attachment.getCreateBy())
                    || !attachment.getCreateBy().equals(userKey)) {
                throw new GeneralAgentException(
                        "附件不存在或无权访问", com.wanji.common.constant.HttpStatus.FORBIDDEN);
            }
        }
    }

    @Override
    @Transactional
    public List<AiChatAttachment> bindWorkbenchAttachmentsToMessage(Long sessionId, List<Long> attachmentIds,
            Long messageId) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return List.of();
        }
        if (sessionId == null || messageId == null) {
            throw new ServiceException("工作台附件绑定缺少会话或消息");
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long attachmentId : attachmentIds) {
            if (attachmentId == null || attachmentId <= 0) {
                throw new ServiceException("附件不存在、已绑定或不属于当前会话");
            }
            uniqueIds.add(attachmentId);
        }
        List<AiChatAttachment> rows = this.list(new LambdaQueryWrapper<AiChatAttachment>()
            .eq(AiChatAttachment::getSessionId, sessionId)
            .in(AiChatAttachment::getId, uniqueIds));
        if (rows.size() != uniqueIds.size()
                || rows.stream().anyMatch(row -> row.getMessageId() != null)) {
            throw new ServiceException("附件不存在、已绑定或不属于当前会话");
        }
        Map<Long, AiChatAttachment> rowsById = rows.stream()
            .collect(Collectors.toMap(AiChatAttachment::getId, row -> row));
        Date now = DateUtils.getNowDate();
        List<AiChatAttachment> ordered = new ArrayList<>(uniqueIds.size());
        for (Long attachmentId : uniqueIds) {
            int updated = baseMapper.update(null, new LambdaUpdateWrapper<AiChatAttachment>()
                .eq(AiChatAttachment::getId, attachmentId)
                .eq(AiChatAttachment::getSessionId, sessionId)
                .isNull(AiChatAttachment::getMessageId)
                .set(AiChatAttachment::getMessageId, messageId)
                .set(AiChatAttachment::getUpdateTime, now));
            if (updated != 1) {
                throw new ServiceException("附件不存在、已绑定或不属于当前会话");
            }
            AiChatAttachment attachment = rowsById.get(attachmentId);
            attachment.setMessageId(messageId);
            attachment.setUpdateTime(now);
            ordered.add(attachment);
        }
        return ordered;
    }

    @Override
    @Transactional
    public List<AiChatAttachment> claimAttachmentsForMessage(Long sessionId, List<Long> attachmentIds,
            Long messageId, String userKey) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return List.of();
        }
        if (sessionId == null || messageId == null) {
            throw new ServiceException("附件绑定缺少会话或消息");
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long attachmentId : attachmentIds) {
            if (attachmentId == null || attachmentId <= 0) {
                throw new ServiceException("附件不存在、已绑定或无权访问");
            }
            uniqueIds.add(attachmentId);
        }
        List<AiChatAttachment> rows = this.list(new LambdaQueryWrapper<AiChatAttachment>()
            .eq(AiChatAttachment::getSessionId, sessionId)
            .in(AiChatAttachment::getId, uniqueIds));
        if (rows.size() != uniqueIds.size()
                || rows.stream().anyMatch(row -> row.getMessageId() != null)) {
            throw new ServiceException("附件不存在、已绑定或无权访问");
        }
        boolean enforceUploader = StrUtil.isNotBlank(userKey) && !isLegacyAnonymousKey(userKey);
        if (enforceUploader
                && rows.stream().anyMatch(row -> !userKey.equals(row.getCreateBy()))) {
            throw new ServiceException("附件不存在、已绑定或无权访问");
        }
        Map<Long, AiChatAttachment> rowsById = rows.stream()
            .collect(Collectors.toMap(AiChatAttachment::getId, row -> row));
        Date now = DateUtils.getNowDate();
        List<AiChatAttachment> ordered = new ArrayList<>(uniqueIds.size());
        for (Long attachmentId : uniqueIds) {
            LambdaUpdateWrapper<AiChatAttachment> update = new LambdaUpdateWrapper<AiChatAttachment>()
                .eq(AiChatAttachment::getId, attachmentId)
                .eq(AiChatAttachment::getSessionId, sessionId)
                .isNull(AiChatAttachment::getMessageId)
                .set(AiChatAttachment::getMessageId, messageId)
                .set(AiChatAttachment::getUpdateTime, now);
            if (enforceUploader) {
                update.eq(AiChatAttachment::getCreateBy, userKey);
            }
            int updated = baseMapper.update(null, update);
            if (updated != 1) {
                throw new ServiceException("附件不存在、已绑定或无权访问");
            }
            AiChatAttachment attachment = rowsById.get(attachmentId);
            attachment.setMessageId(messageId);
            attachment.setUpdateTime(now);
            ordered.add(attachment);
        }
        return ordered;
    }

    /**
     * 历史匿名/未登录会话使用 default 作为 userKey，无法区分具体上传人；
     * 为兼容存量数据，这类会话不强制 uploader/createBy 匹配，新会话按真实身份严格校验。
     */
    private static boolean isLegacyAnonymousKey(String userKey) {
        return StrUtil.isBlank(userKey) || "default".equals(userKey);
    }

    @Override
    @Transactional
    public void deleteAttachment(Long attachmentId) {
        AiChatAttachment attachment = this.getById(attachmentId);
        if (attachment != null) {
            // 删除文件（如果需要）
            // TODO: 可以添加文件删除逻辑
            // 删除数据库记录
            this.removeById(attachmentId);
        }
    }

    @Override
    @Transactional
    public void cleanAttachmentsBySessionId(Long sessionId) {
        List<AiChatAttachment> attachments = getAttachmentsBySessionId(sessionId);
        for (AiChatAttachment attachment : attachments) {
            deleteAttachment(attachment.getId());
        }
    }
}
