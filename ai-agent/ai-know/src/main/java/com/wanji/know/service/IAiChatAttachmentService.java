package com.wanji.know.service;

import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.dto.response.AttachmentUploadResponse;

import java.util.Collection;
import java.util.List;

/**
 * 聊天附件服务接口
 *
 * @author wanji
 * @date 2026-02-03
 */
public interface IAiChatAttachmentService {
    /**
     * 创建附件记录（文件已通过/common/upload上传）
     * @param sessionId 会话ID
     * @param fileName 文件路径（从/common/upload返回的fileName）
     * @param originalFileName 原始文件名
     * @param fileType 文件类型
     * @param fileSize 文件大小
     * @return 附件上传响应
     */
    AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName, String fileType, Long fileSize);

    /**
     * 创建附件记录；仅工作会话图片允许通过 skipOcr 跳过异步 OCR。
     */
    AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName,
            String fileType, Long fileSize, boolean skipOcr);

    /**
     * 创建附件记录；图片是否跳过 OCR 由服务端按有效对话模型能力判断。
     *
     * @param aiModelId 显式对话模型；为空时按会话快照/平台默认模型解析
     */
    AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName,
            String fileType, Long fileSize, boolean skipOcr, Long aiModelId);

    /**
     * 创建附件记录；uploaderKey 为服务端已鉴权的上传人/会话主体，用于 createBy 与后续附件认领校验。
     */
    AttachmentUploadResponse createAttachment(Long sessionId, String fileName, String originalFileName,
            String fileType, Long fileSize, boolean skipOcr, Long aiModelId, String uploaderKey);

    /**
     * 异步解析附件内容
     * @param attachmentId 附件ID
     */
    void parseAttachmentAsync(Long attachmentId);

    /**
     * 获取附件详情
     * @param attachmentId 附件ID
     * @return 附件对象
     */
    AiChatAttachment getAttachment(Long attachmentId);

    /**
     * 批量按 ID 取附件（单条 IN 查询，替代循环逐条 getById，避免大文本附件逐条往返）。
     */
    List<AiChatAttachment> getAttachmentsByIds(Collection<Long> attachmentIds);

    /**
     * 获取会话的所有附件
     * @param sessionId 会话ID
     * @return 附件列表
     */
    List<AiChatAttachment> getAttachmentsBySessionId(Long sessionId);

    /**
     * 将附件绑定到用户消息（发送后展示在用户气泡下方）
     */
    void bindAttachmentsToMessage(List<Long> attachmentIds, Long messageId);

    /**
     * 校验附件归属：仅通用智能体使用，防止把他人附件绑到自己的提问上。
     *
     * @param attachmentIds 附件 ID
     * @param userKey       当前会话 userKey（登录用户名）
     */
    void assertOwnedByUser(List<Long> attachmentIds, String userKey);

    /**
     * 工作台认领并绑定当前用户消息的附件，校验会话归属并防止重复绑定。
     */
    List<AiChatAttachment> bindWorkbenchAttachmentsToMessage(Long sessionId, List<Long> attachmentIds, Long messageId);

    /**
     * 新发送的严格附件认领：校验会话、上传人、未绑定状态并原子更新。
     * 发送方必须把用户消息插入与本方法放在同一短事务内。
     */
    List<AiChatAttachment> claimAttachmentsForMessage(Long sessionId, List<Long> attachmentIds,
            Long messageId, String userKey);

    /**
     * 某条用户消息上绑定的全部附件（不按解析状态过滤，按绑定顺序）。
     */
    List<AiChatAttachment> getAttachmentsByMessageId(Long messageId);

    /**
     * 用户消息上已绑定且解析成功的附件 ID（按创建时间升序）
     */
    List<Long> getAttachmentIdsByMessageId(Long messageId);

    /**
     * 某条用户消息上已绑定且解析成功的附件 ID（按绑定顺序）
     */
    List<Long> getSuccessAttachmentIdsByMessageId(Long messageId);

    /**
     * 删除附件
     * @param attachmentId 附件ID
     */
    void deleteAttachment(Long attachmentId);

    /**
     * 清理会话的所有附件
     * @param sessionId 会话ID
     */
    void cleanAttachmentsBySessionId(Long sessionId);
}
