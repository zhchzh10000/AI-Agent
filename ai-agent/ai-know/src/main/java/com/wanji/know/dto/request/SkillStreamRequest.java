package com.wanji.know.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 技能「立即使用」流式提问（与 {@code POST /know/skill/{id}/mock-stream} 对应）
 */
@Data
public class SkillStreamRequest {

    /** 个人技能实例 ID（优先于路径参数 skillId） */
    private Long instanceId;

    /**
     * 技能会话 id；SimpleClaw server 模式下与 {@code X-SimpleClaw-Session} 对齐（{@code skill-{id}}）。
     */
    private Long sessionId;

    /** 用户输入（纯文本） */
    private String message;

    /**
     * 用户上传附件经 /common/upload 等得到的访问路径。
     * 发送前会拷贝到 {@code users/{user}/.sessions/{sessionId}/attachments/}，再经 SimpleClaw 头传给技能模型。
     */
    private List<String> attachmentUrls = new ArrayList<>();

    /** 前端「对话编辑」标记（预留服务端扩展语义） */
    @JsonAlias("refine_skill")
    private Boolean refineSkill;

    /**
     * 为 true 时请求头带 {@code X-SimpleClaw-Session-Reset}，清空 SimpleClaw 侧历史
     * （新会话首条、清空后首条等；未传时服务端按会话内 user 消息数推断）。
     */
    private Boolean sessionReset;
}
