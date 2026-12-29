package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiAgentSuggestionFeedback;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface AiAgentSuggestionFeedbackMapper extends BaseMapper<AiAgentSuggestionFeedback> {

    int insertFeedback(AiAgentSuggestionFeedback row);

    List<AiAgentSuggestionFeedback> listByAgentAndUser(@Param("agentId") Long agentId,
                                                       @Param("userKey") String userKey,
                                                       @Param("limit") int limit);
}
