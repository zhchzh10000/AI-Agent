package com.wanji.know.service;

import com.wanji.know.dto.request.AgentSkillRagBridgeRequest;
import com.wanji.know.dto.request.PartnerStreamRequest;
import com.wanji.know.dto.request.SkillStreamRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 技能问答：使用模型管理中 {@code model_type=skill} 的对话模型流式回答。
 */
public interface ISkillStreamService {

    void streamSkill(Long skillId, SkillStreamRequest request, SseEmitter emitter, String username,
            HttpServletRequest httpRequest);

    /**
     * 非流式调用技能模型，返回助手正文（未落库）。
     */
    String completeSkillChat(Long skillId, SkillStreamRequest request, String username);

    /** 智能伙伴首页统一对话（可选技能实例上下文） */
    String completePartnerChat(PartnerStreamRequest request, String username);

    /** 对外已发布技能非流式调用 */
    String completeSkillChatForPublished(Long skillId, SkillStreamRequest request, String username);

    /**
     * 智能体聊天页「技能 + 知识库 RAG」串联：返回 SSE Flux（事件格式对齐 streamChatWithMetadata）。
     *
     * <p>选了技能时走技能模型管道：仅当 {@code enableKnowledge=true} 且检索有命中时，
     * 把 RAG 检索块拼进技能模型 user 文本；否则纯走技能模型。技能模型非流式取完整 JSON，
     * 端点对外以阶段事件 + 整体 chunk 回放形式流式推送。
     *
     * @param req      串联请求（uniqueKey/skillInstanceId 或 publishKey/message/enableKnowledge/selectedKnowledgeIds/attachmentIds）
     * @param username 当前登录用户（公开端可空，回退 externalUserKey）
     * @return SSE 事件流
     */
    Flux<Map<String, String>> streamAgentSkillRag(
            AgentSkillRagBridgeRequest req, String username, Long webSearchUserId, Long webSearchDeptId);
}
