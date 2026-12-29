package com.wanji.know.domain.dto;

import java.util.Date;

/**
 * 智能体打分统计 - 用户提问/反馈详情分页行
 */
public class FeedbackDetailDTO {

    private String question;
    private String answer;
    /** 紧邻该条助手消息的前一条用户消息的 bound_knowledge_parents 快照 */
    private String boundKnowledgeParents;
    private Integer score;
    private String satisfaction;
    private String referenceSource;
    /** 该条回答使用的对话模型（落库快照） */
    private String chatModelName;
    /** 参考来源含网络时，使用的联网检索模型（落库快照） */
    private String webSearchEngine;
    /** like / dislike */
    private String feedbackType;
    /** 逗号分隔的原因标签，对应库字段 reason_tags */
    private String reasonTags;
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

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public String getSatisfaction() {
        return satisfaction;
    }

    public void setSatisfaction(String satisfaction) {
        this.satisfaction = satisfaction;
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

    public String getFeedbackType() {
        return feedbackType;
    }

    public void setFeedbackType(String feedbackType) {
        this.feedbackType = feedbackType;
    }

    public String getReasonTags() {
        return reasonTags;
    }

    public void setReasonTags(String reasonTags) {
        this.reasonTags = reasonTags;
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
