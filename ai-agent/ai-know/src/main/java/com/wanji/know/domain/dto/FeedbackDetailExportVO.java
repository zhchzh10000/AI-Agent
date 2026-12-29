package com.wanji.know.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.wanji.common.annotation.Excel;
import com.wanji.common.annotation.Excel.ColumnType;

import java.util.Date;

/**
 * 用户提问详情 Excel 导出行（与列表筛选条件一致）
 */
public class FeedbackDetailExportVO {

    @Excel(name = "问题", sort = 1, width = 40)
    private String question;

    @Excel(name = "回答", sort = 2, width = 40)
    private String answer;

    @Excel(name = "绑定知识库(父级)", sort = 3, width = 28)
    private String boundKnowledgeParents;

    @Excel(name = "分值", sort = 4, cellType = ColumnType.NUMERIC)
    private Integer score;

    @Excel(name = "满意度", sort = 5)
    private String satisfaction;

    @Excel(name = "参考来源", sort = 6)
    private String referenceSource;

    @Excel(name = "搜索引擎", sort = 7, width = 36)
    private String webSearchEngine;

    @Excel(name = "大模型", sort = 8, width = 24)
    private String chatModelName;

    @Excel(name = "反馈类型", sort = 9)
    private String feedbackTypeLabel;

    @Excel(name = "原因标签", sort = 10, width = 24)
    private String reasonTags;

    @Excel(name = "反馈原因", sort = 11, width = 28)
    private String feedbackContent;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "创建时间", sort = 12, width = 20, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date createTime;

    @Excel(name = "提问人", sort = 13)
    private String userKey;

    public static FeedbackDetailExportVO fromDto(FeedbackDetailDTO d) {
        if (d == null) {
            return null;
        }
        FeedbackDetailExportVO v = new FeedbackDetailExportVO();
        v.setQuestion(d.getQuestion());
        v.setAnswer(d.getAnswer());
        v.setScore(d.getScore());
        v.setSatisfaction(d.getSatisfaction());
        v.setReferenceSource(d.getReferenceSource());
        v.setChatModelName(d.getChatModelName());
        v.setWebSearchEngine(concatModelNameAndSearchEngine(d.getChatModelName(), d.getWebSearchEngine()));
        v.setFeedbackTypeLabel(formatFeedbackType(d.getFeedbackType()));
        v.setReasonTags(d.getReasonTags());
        v.setFeedbackContent(d.getFeedbackContent());
        v.setCreateTime(d.getCreateTime());
        v.setUserKey(d.getUserKey());
        return v;
    }

    /** 搜索引擎列：拼接对话模型名称与联网检索引擎（与后台「修改模型」中模型名称、搜索引擎一致） */
    private static String concatModelNameAndSearchEngine(String modelName, String searchEngine) {
        String m = modelName == null ? "" : modelName.trim();
        String s = searchEngine == null ? "" : searchEngine.trim();
        if (!m.isEmpty() && !s.isEmpty()) {
            return m + " / " + s;
        }
        if (!m.isEmpty()) {
            return m;
        }
        if (!s.isEmpty()) {
            return s;
        }
        return "";
    }

    private static String formatFeedbackType(String type) {
        if (type == null || type.isEmpty()) {
            return "";
        }
        if ("like".equalsIgnoreCase(type)) {
            return "点赞";
        }
        if ("dislike".equalsIgnoreCase(type)) {
            return "踩";
        }
        return type;
    }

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

    public String getFeedbackTypeLabel() {
        return feedbackTypeLabel;
    }

    public void setFeedbackTypeLabel(String feedbackTypeLabel) {
        this.feedbackTypeLabel = feedbackTypeLabel;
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
