package com.wanji.know.domain.dto;

import lombok.Data;

/**
 * 智能体统计：用户分组（按会话 user_key），询问次数、有效打分反馈次数、知识审核分
 */
@Data
public class AgentUserGroupStatDTO {

    /** 会话侧用户标识 */
    private String userKey;

    /** 展示名：优先系统用户昵称/账号，否则为 user_key */
    private String userName;

    /** 所选时间内该用户对该智能体的用户提问条数 */
    private Long queryCount;

    /** 所选时间内该用户对该智能体产生的数值打分反馈条数（与打分明细口径一致） */
    private Long feedbackCount;

    /**
     * 所选时间内该用户作为文档申请人、审核通过且 score∈{1..5} 的知识分求和（驳回 0 不计入）
     */
    private Long knowledgeScore;

    /** 所选时间内该用户对该智能体提交的建议反馈（换行拼接，仅列表/导出展示） */
    private String suggestionTexts;
}
