package com.wanji.know.dto.workbench;

import com.wanji.know.agent.workbench.WorkbenchSkillService;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.general.GeneralChatPrincipal;

import java.util.List;

/**
 * GENERAL 工作模式预校验结果：控制器在创建 SseEmitter 前完成全部校验。
 */
public record GeneralWorkContext(
        GeneralChatPrincipal principal,
        AiChatSession session,
        AiAgent agent,
        List<Long> selectedKnowledgeIds,
        boolean enableKnowledge,
        boolean enableWebSearch,
        List<WorkbenchSkillService.EnabledSkill> skills,
        Long modelId) {
}
