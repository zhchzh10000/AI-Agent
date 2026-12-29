package com.wanji.know.service;

import com.wanji.know.dto.request.FlowChatRequest;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 流程模型（API工作流）服务：纯标准 OpenAI 协议接入外部网关，独立分支、不检索知识库、纯文本。
 *
 * <p>多轮由上游网关自管（若支持）；我方仅发当前一条 user 文本。
 */
public interface IFlowModelService {

    /**
     * 流式调用流程模型，返回项目统一 SSE 事件流（chunk/complete/error，对齐 {@code streamChatWithMetadata} 事件格式）。
     *
     * @param req      请求（message 为纯文本）
     * @param username 登录用户名（管理端）；公开端可为 null
     * @return SSE 事件 Flux
     */
    Flux<Map<String, String>> streamFlowChat(FlowChatRequest req, String username);
}
