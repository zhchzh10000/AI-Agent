package com.wanji.know.service.impl;

import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.domain.AiAgentSuggestionFeedback;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiAgentSuggestionFeedbackMapper;
import com.wanji.know.service.IAgentSuggestionFeedbackService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AgentSuggestionFeedbackServiceImpl implements IAgentSuggestionFeedbackService {

    private static final int MAX_CONTENT = 500;
    private static final int LIST_LIMIT = 100;

    private final AiAgentSuggestionFeedbackMapper feedbackMapper;
    private final AiAgentMapper agentMapper;

    @Override
    public void submit(Long agentId, String presetType, String content) {
        if (agentId == null) {
            throw new ServiceException("智能体不能为空");
        }
        if (agentMapper.selectAiAgentById(agentId) == null) {
            throw new ServiceException("智能体不存在");
        }
        String type = presetType == null ? "" : presetType.trim();
        if (!"experience".equals(type) && !"none".equals(type) && !"other".equals(type)) {
            throw new ServiceException("请选择反馈类型");
        }
        String text = content == null ? "" : content.trim();
        if ("other".equals(type) && StringUtils.isEmpty(text)) {
            throw new ServiceException("选择「其他」时必须填写建议内容");
        }
        if (text.length() > MAX_CONTENT) {
            throw new ServiceException("建议内容不能超过" + MAX_CONTENT + "字");
        }
        String userKey = SecurityUtils.getUsername();
        String userName = null;
        try {
            if (SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null) {
                userName = SecurityUtils.getLoginUser().getUser().getNickName();
            }
        } catch (Exception ignored) {
            // ignore
        }
        if (StringUtils.isEmpty(userName)) {
            userName = userKey;
        }
        AiAgentSuggestionFeedback row = AiAgentSuggestionFeedback.builder()
                .agentId(agentId)
                .userKey(userKey)
                .userName(userName)
                .presetType(type)
                .content(StringUtils.isEmpty(text) ? null : text)
                .build();
        feedbackMapper.insertFeedback(row);
    }

    @Override
    public List<Map<String, Object>> listMine(Long agentId, int limit) {
        if (agentId == null) {
            throw new ServiceException("智能体不能为空");
        }
        int lim = limit <= 0 ? LIST_LIMIT : Math.min(limit, LIST_LIMIT);
        String userKey = SecurityUtils.getUsername();
        List<AiAgentSuggestionFeedback> rows = feedbackMapper.listByAgentAndUser(agentId, userKey, lim);
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (AiAgentSuggestionFeedback r : rows) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", r.getId());
            m.put("agentId", r.getAgentId());
            m.put("presetType", r.getPresetType());
            m.put("presetLabel", presetLabel(r.getPresetType()));
            m.put("content", r.getContent());
            m.put("displayText", displayText(r));
            m.put("createTime", r.getCreateTime());
            out.add(m);
        }
        return out;
    }

    private static String presetLabel(String type) {
        if ("experience".equals(type)) return "靠经验解决";
        if ("none".equals(type)) return "暂无建议";
        if ("other".equals(type)) return "其他";
        return type == null ? "" : type;
    }

    private static String displayText(AiAgentSuggestionFeedback r) {
        String label = presetLabel(r.getPresetType());
        if (StringUtils.isNotEmpty(r.getContent())) {
            return label + "：" + r.getContent();
        }
        return label;
    }
}
