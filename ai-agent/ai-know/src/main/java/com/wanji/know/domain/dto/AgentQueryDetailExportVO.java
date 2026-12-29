package com.wanji.know.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.wanji.common.annotation.Excel;

import java.util.Date;

/**
 * 询问统计-用户提问详情 Excel 导出行
 */
public class AgentQueryDetailExportVO {

    @Excel(name = "问题", sort = 1, width = 40)
    private String question;

    @Excel(name = "回答", sort = 2, width = 40)
    private String answer;

    @Excel(name = "绑定知识库(父级)", sort = 3, width = 28)
    private String boundKnowledgeParents;

    @Excel(name = "参考来源", sort = 4)
    private String referenceSource;

    @Excel(name = "大模型", sort = 5, width = 24)
    private String chatModelName;

    @Excel(name = "搜索引擎", sort = 6, width = 36)
    private String webSearchEngine;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "提问时间", sort = 7, width = 20, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date createTime;

    @Excel(name = "提问人", sort = 8)
    private String userKey;

    public static AgentQueryDetailExportVO fromDto(AgentQueryDetailDTO d) {
        if (d == null) {
            return null;
        }
        AgentQueryDetailExportVO v = new AgentQueryDetailExportVO();
        v.setQuestion(d.getQuestion());
        v.setAnswer(d.getAnswer());
        v.setReferenceSource(d.getReferenceSource());
        v.setChatModelName(d.getChatModelName());
        v.setWebSearchEngine(d.getWebSearchEngine());
        v.setCreateTime(d.getCreateTime());
        v.setUserKey(d.getUserKey());
        return v;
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
