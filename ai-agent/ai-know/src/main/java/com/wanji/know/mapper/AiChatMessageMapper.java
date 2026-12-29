package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.SessionMessageCount;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * 聊天消息Mapper接口
 *
 * @author wanji
 * @date 2026-02-03
 */
@Repository
public interface AiChatMessageMapper extends BaseMapper<AiChatMessage> {

    List<AiChatMessage> selectMessagesBySessionId(Long sessionId);

    /**
     * 分页查询：首次加载取最新 pageSize 条；上滑加载更多时 beforeMessageOrder 为当前最旧消息的 message_order
     * @param sessionId 会话ID
     * @param beforeMessageOrder 可选，不传则取最新；传则取比该值更小的（更早的）消息
     * @param limit 每页条数，默认 10
     * @return 按 message_order 升序（旧→新），便于前端追加
     */
    List<AiChatMessage> selectMessagesBySessionIdPage(@Param("sessionId") Long sessionId,
            @Param("beforeMessageOrder") Long beforeMessageOrder, @Param("limit") int limit);

    /**
     * 批量统计多个会话的消息数（GROUP BY session_id）。
     * 用于会话列表回填 messageCount，供前端长会话提示。
     */
    List<SessionMessageCount> countBySessionIds(@Param("sessionIds") Collection<Long> sessionIds);

    /** 流式中断时按 id 更新消息内容 */
    int updateContentById(@Param("id") Long id, @Param("content") String content);

    /** 重新生成完成时更新内容和引用，参数：id, content, documentIds, referencesJson, sentenceRefsJson；清空时传空串和 null */
    int updateContentAndDocumentIdsById(@Param("id") Long id, @Param("content") String content,
            @Param("documentIds") String documentIds, @Param("referencesJson") String referencesJson,
            @Param("sentenceRefsJson") String sentenceRefsJson);

    /** 重新生成完成时更新内容、引用、used_web_search、附件摘要、上下文用量及模型快照，参数：id, content, documentIds, referencesJson, usedWebSearch, chatModelName, webSearchEngine, attachmentSummaryJson, contextUsageJson, sentenceRefsJson */
    int updateContentAndDocumentIdsAndUsedWebSearchById(@Param("id") Long id, @Param("content") String content,
            @Param("documentIds") String documentIds, @Param("referencesJson") String referencesJson,
            @Param("usedWebSearch") Integer usedWebSearch,
            @Param("chatModelName") String chatModelName,
            @Param("webSearchEngine") String webSearchEngine,
            @Param("attachmentSummaryJson") String attachmentSummaryJson,
            @Param("contextUsageJson") String contextUsageJson,
            @Param("sentenceRefsJson") String sentenceRefsJson);
}
