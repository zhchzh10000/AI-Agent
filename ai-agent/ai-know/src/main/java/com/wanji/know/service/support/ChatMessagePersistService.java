package com.wanji.know.service.support;

import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.service.IAiChatAttachmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 用户消息落库与附件认领的短事务边界。
 *
 * <p>消息插入与附件严格认领必须同事务：认领失败时用户消息一并回滚，避免留下“有提问、无附件”的脏消息。</p>
 */
@Service
@RequiredArgsConstructor
public class ChatMessagePersistService {

    private final AiChatMessageMapper aiChatMessageMapper;

    private final IAiChatAttachmentService attachmentService;

    @Transactional
    public void insertAndClaim(AiChatMessage message, List<Long> attachmentIds, String userKey) {
        aiChatMessageMapper.insert(message);
        attachmentService.claimAttachmentsForMessage(
                message.getSessionId(), attachmentIds, message.getId(), userKey);
    }
}
