package com.wanji.know.service;

import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.chat.image.PreparedTurn;
import com.wanji.know.dto.request.BatchSingleTurnRequest;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.response.BatchSingleTurnResult;
import com.wanji.know.dto.response.ChatResponseRsult;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 聊天服务接口
 *
 * @author wanji
 * @date 2026-02-03
 */
public interface IAiChatService {

    /**
     * 发送消息并获取AI回复
     *
     * @param request 聊天请求
     * @return 聊天响应
     */
    ChatResponseRsult chat(ChatRequest request);

    /**
     * 流式发送消息并获取AI回复
     *
     * @param request 聊天请求
     * @return Flux<String> 流式响应
     */
    Flux<String> streamChat(ChatRequest request);

    /**
     * 流式发送消息并获取AI回复（包含元数据，符合需求文档格式）
     *
     * @param request 聊天请求
     * @return Flux<Map<String, String>> 流式响应，包含eventType和data
     */
    reactor.core.publisher.Flux<java.util.Map<String, String>> streamChatWithMetadata(ChatRequest request);

    /**
     * 内部重载：仅 Web/GENERAL 公开入口允许当前轮原图直传；外部渠道继续使用单参方法。
     *
     * @param allowDirectImageInput 是否允许当前轮图片以 Media 注入
     * @param preparedRegeneration  重新生成时预先准备好的图片上下文；新发送为 null
     */
    reactor.core.publisher.Flux<java.util.Map<String, String>> streamChatWithMetadata(
            ChatRequest request, boolean allowDirectImageInput, PreparedTurn preparedRegeneration);

    /**
     * 创建会话
     *
     * @param agentId 智能体ID
     * @param title   会话标题
     * @param userKey 用户标识
     * @return 会话对象
     */
    AiChatSession createSession(Long agentId, String title, String userKey);

    /**
     * 创建会话并写入来源
     */
    AiChatSession createSession(Long agentId, String title, String userKey, String source);

    /**
     * 按 agentId + userKey 查找最新未删除会话（工单单次访问反查）
     */
    AiChatSession getLatestSessionByAgentAndUserKey(Long agentId, String userKey);

    /**
     * 工单模式：同工单复用唯一会话，不存在则创建
     */
    AiChatSession findOrCreateSessionByUserKey(Long agentId, String title, String userKey, String source);

    /**
     * 获取会话列表
     *
     * @param agentId 智能体ID
     * @param userKey 用户标识
     * @return 会话列表
     */
    List<AiChatSession> getSessions(Long agentId, String userKey);

    /**
     * 设置会话置顶
     *
     * @param sessionId 会话ID
     * @param top       是否置顶
     */
    void setSessionTop(Long sessionId, Boolean top);

    /**
     * 获取会话消息列表
     *
     * @param sessionId 会话ID
     * @return 消息列表
     */
    List<AiChatMessage> getMessages(Long sessionId);

    /**
     * 分页获取会话消息（首屏与上滑加载更早消息共用）。
     *
     * @param sessionId          会话ID
     * @param beforeMessageOrder 可选，不传取最新一页；传则取 message_order &lt; 该值的更早一页
     * @param pageSize           每页条数，null 默认 10
     * @return {@link com.wanji.know.dto.response.MessagePageResponse}，list 旧→新升序
     */
    com.wanji.know.dto.response.MessagePageResponse getMessagesPage(Long sessionId, Long beforeMessageOrder, Integer pageSize);

    /**
     * 删除会话
     *
     * @param sessionId 会话ID
     */
    void deleteSession(Long sessionId);

    /**
     * 更新会话标题
     *
     * @param sessionId 会话ID
     * @param title     新标题
     */
    void updateSession(Long sessionId, String title);

    /**
     * 删除消息
     *
     * @param messageId 消息ID
     */
    void deleteMessage(Long messageId);

    /**
     * 重新生成回答（与首次回答共用 streamChatWithMetadata，保证格式、references 一致）
     *
     * @param messageId 消息ID
     * @param sessionId 会话ID
     * @param enableWebSearch 是否启用联网检索，可选
     * @return Flux<Map<String, String>> 流式响应，与 streamChatWithMetadata 格式一致
     */
    reactor.core.publisher.Flux<java.util.Map<String, String>> regenerateMessage(
            Long messageId, Long sessionId, Boolean enableWebSearch, String message,
            List<Long> selectedKnowledgeIdsFallback, Boolean enableKnowledgeFallback);

    /**
     * 提交反馈
     *
     * @param messageId 消息ID
     * @param type      反馈类型（like/dislike）
     * @param content   反馈内容（可选，补充说明）
     * @param versionOrder 版本序号（null/0=当前版本）
     * @param reasonTags 反馈原因标签列表（如：内容准确、易于理解）
     * @param score 试运营打分1-10，可选；未传时 like 默认 10、dislike 默认 5
     */
    void submitFeedback(Long messageId, String type, String content, Integer versionOrder, java.util.List<String> reasonTags, Integer score);

    /**
     * 取消反馈（删除该消息对应版本的点赞/拉踩记录）
     *
     * @param messageId   消息ID
     * @param versionOrder 版本序号（null/0=当前版本）
     */
    void cancelFeedback(Long messageId, Integer versionOrder);

    /**
     * 在请求线程预加载 Embedding 模型，避免首次在 SSE 的异步线程（ForkJoinPool）中加载时
     * 因 classloader/资源路径导致 AbstractEmbeddingModel 静态初始化失败。
     * 流式接口应在 runAsync 之前调用一次。
     */
    void warmupEmbeddingModel();

    /**
     * 批量评测：单轮问答，不创建会话、不写聊天消息表；检索与 prompt 与线上一致。
     * <p>
     * 不走「智能体聊天」前端页，因此不会触发试运营强反馈弹窗；亦无 messageId，无法对批跑结果走线上一对一反馈表流程。
     * </p>
     */
    BatchSingleTurnResult invokeSingleTurnNoPersist(BatchSingleTurnRequest request);

    /**
     * 手动压缩上下文：用 LLM 把会话历史总结为一段摘要，写入会话 historySummary；
     * 后续提问组装上下文时用摘要替换原始历史，使整体上下文占用降到 10% 以内。
     * <p>
     * 仅在当前上下文占用 ≥50% 时允许（已压缩过则允许重新压缩）。原文历史不动，仅组装时替换。
     *
     * @param sessionId 会话ID
     * @return 压缩后的上下文用量（基于摘要重算）
     */
    com.wanji.know.chat.ContextUsage compactSession(Long sessionId);

    /**
     * 撤销上下文压缩：清空会话 historySummary，恢复原始历史参与上下文。
     *
     * @param sessionId 会话ID
     * @return 撤销后的上下文用量（取最后一条 assistant 的原始值）
     */
    com.wanji.know.chat.ContextUsage undoCompactSession(Long sessionId);
}
