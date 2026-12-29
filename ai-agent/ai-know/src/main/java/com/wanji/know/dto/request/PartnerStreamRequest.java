package com.wanji.know.dto.request;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能伙伴首页对话请求（非流式模型调用）
 */
@Data
public class PartnerStreamRequest {

    private Long sessionId;

    private String message;

    /** 本回合选用的技能实例；为空则为通用对话 */
    private Long instanceId;

    private List<String> attachmentUrls = new ArrayList<>();

    /**
     * 为 true 时请求头带 {@code X-SimpleClaw-Session-Reset}，清空 SimpleClaw 侧会话历史
     * （新会话首条、新话题、清空上下文、切换技能上下文等）。
     */
    private Boolean sessionReset;
}
