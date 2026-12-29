package com.wanji.know.service;

import com.wanji.know.domain.AiAgentSuggestionFeedback;

import java.util.List;
import java.util.Map;

public interface IAgentSuggestionFeedbackService {

    void submit(Long agentId, String presetType, String content);

    List<Map<String, Object>> listMine(Long agentId, int limit);
}
