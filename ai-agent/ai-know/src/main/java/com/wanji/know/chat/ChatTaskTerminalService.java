package com.wanji.know.chat;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatTask;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

/**
 * 任务模式回答的终态闸门。
 *
 * <p>{@code persistAndFinish} 必须在本类事务内先锁 {@code ai_chat_task} 行并复核
 * {@code status=running}，再插入 assistant 消息并置 done。若已被超时清理置为
 * {@code aborted}，不得再写回答，避免“超时后晚写消息”。</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ChatTaskTerminalService {

    private final AiChatTaskMapper aiChatTaskMapper;
    private final AiChatMessageMapper aiChatMessageMapper;

    /**
     * 仅当任务模式仍为 running 时落库回答并置 done。
     *
     * @return true 表示已落库；false 表示任务已中止/已完成，未写回答
     */
    @Transactional
    public boolean finishIfRunning(Long taskId,
                                   String content,
                                   String referencesJson,
                                   String documentIds,
                                   String attachmentSummaryJson,
                                   String contextUsageJson,
                                   Integer usedWebSearch,
                                   String sentenceRefsJson) {
        AiChatTask task = aiChatTaskMapper.selectByIdForUpdate(taskId);
        if (task == null || !"running".equals(task.getStatus())) {
            log.warn("[TaskTerminal] 任务已不是 running，跳过回答落库 taskId={} status={}",
                    taskId, task == null ? "null" : task.getStatus());
            return false;
        }

        AiChatMessage msg = new AiChatMessage();
        msg.setSessionId(task.getSessionId());
        msg.setRole("assistant");
        msg.setContent(StrUtil.nullToEmpty(content));
        msg.setMessageOrder(getNextMessageOrder(task.getSessionId()));
        msg.setCreateTime(new Date());
        msg.setReferencesJson(referencesJson);
        msg.setDocumentIds(documentIds);
        msg.setAttachmentSummaryJson(attachmentSummaryJson);
        msg.setContextUsageJson(contextUsageJson);
        msg.setSentenceRefsJson(sentenceRefsJson);
        msg.setUsedWebSearch(usedWebSearch == null ? 0 : usedWebSearch);
        aiChatMessageMapper.insert(msg);

        AiChatTask update = new AiChatTask();
        update.setId(taskId);
        update.setStatus("done");
        update.setProductText(StrUtil.nullToEmpty(content));
        update.setMessageId(msg.getId());
        aiChatTaskMapper.updateById(update);
        return true;
    }

    private Integer getNextMessageOrder(Long sessionId) {
        AiChatMessage last = aiChatMessageMapper.selectOne(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 1"));
        return last != null && last.getMessageOrder() != null
                ? last.getMessageOrder() + 1
                : 1;
    }
}
