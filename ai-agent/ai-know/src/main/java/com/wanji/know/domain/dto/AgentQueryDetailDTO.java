package com.wanji.know.domain.dto;

import java.io.Serializable;
import java.util.Date;

/**
 * 询问统计 — 用户提问详情行（与 StatisticsMapper.listAgentQueryDetails 一致）
 */
public class AgentQueryDetailDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String question;
    private String answer;
    /** 本次提问勾选知识库父级名称快照（与 ai_chat_message.bound_knowledge_parents 一致，顿号分隔） */
    private String boundKnowledgeParents;
    private String referenceSource;
    private String chatModelName;
    private String webSearchEngine;
    /** 对应该条助手回复的最新一条反馈分数字段，可为 null */
    private Integer feedbackScore;
    /** 对应该条助手回复的最新一条反馈文本，可为 null */
    private String feedbackContent;
    private Date createTime;
    private String userKey;

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public String getBoundKnowledgeParents() {
        return boundKnowledgeParents;
    }

    public void setBoundKnowledgeParents(String boundKnowledgeParents) {
        this.boundKnowledgeParents = boundKnowledgeParents;
    }

    public String getReferenceSource() {
        return referenceSource;
    }

    public void setReferenceSource(String referenceSource) {
        this.referenceSource = referenceSource;
    }

    public String getChatModelName() {
        return chatModelName;
    }

    public void setChatModelName(String chatModelName) {
        this.chatModelName = chatModelName;
    }

    public String getWebSearchEngine() {
        return webSearchEngine;
    }

    public void setWebSearchEngine(String webSearchEngine) {
        this.webSearchEngine = webSearchEngine;
    }

    public Integer getFeedbackScore() {
        return feedbackScore;
    }

    public void setFeedbackScore(Integer feedbackScore) {
        this.feedbackScore = feedbackScore;
    }

    public String getFeedbackContent() {
        return feedbackContent;
    }

    public void setFeedbackContent(String feedbackContent) {
        this.feedbackContent = feedbackContent;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public String getUserKey() {
        return userKey;
    }

    public void setUserKey(String userKey) {
        this.userKey = userKey;
    }
}
