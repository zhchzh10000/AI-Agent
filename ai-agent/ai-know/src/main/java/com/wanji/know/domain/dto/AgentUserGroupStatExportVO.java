package com.wanji.know.domain.dto;

import com.wanji.common.annotation.Excel;

/**
 * 用户分组统计 Excel 导出行
 */
public class AgentUserGroupStatExportVO {

    @Excel(name = "序号", sort = 1, width = 8)
    private Integer serialNo;

    @Excel(name = "用户名称", sort = 2, width = 24)
    private String userName;

    @Excel(name = "询问次数", sort = 3, width = 12)
    private Long queryCount;

    @Excel(name = "反馈次数", sort = 4, width = 12)
    private Long feedbackCount;

    @Excel(name = "知识分数", sort = 5, width = 12)
    private Long knowledgeScore;

    @Excel(name = "反馈建议", sort = 6, width = 40)
    private String suggestionTexts;

    public Integer getSerialNo() {
        return serialNo;
    }

    public void setSerialNo(Integer serialNo) {
        this.serialNo = serialNo;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public Long getQueryCount() {
        return queryCount;
    }

    public void setQueryCount(Long queryCount) {
        this.queryCount = queryCount;
    }

    public Long getFeedbackCount() {
        return feedbackCount;
    }

    public void setFeedbackCount(Long feedbackCount) {
        this.feedbackCount = feedbackCount;
    }

    public Long getKnowledgeScore() {
        return knowledgeScore;
    }

    public void setKnowledgeScore(Long knowledgeScore) {
        this.knowledgeScore = knowledgeScore;
    }

    public String getSuggestionTexts() {
        return suggestionTexts;
    }

    public void setSuggestionTexts(String suggestionTexts) {
        this.suggestionTexts = suggestionTexts;
    }
}
