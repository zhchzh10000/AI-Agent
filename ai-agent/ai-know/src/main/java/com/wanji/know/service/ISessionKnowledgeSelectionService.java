package com.wanji.know.service;

import java.util.List;
import java.util.Map;

/**
 * 会话级知识库选择与联网检索开关（Redis 持久化）
 *
 * @author wanji
 */
public interface ISessionKnowledgeSelectionService {

    /**
     * 加载会话的知识库选择与联网检索开关
     *
     * @param sessionId 会话 ID
     * @return Map：selectedKnowledgeIds(List&lt;Long&gt;)、enableWebSearch(Boolean)，无数据时返回空 Map
     */
    Map<String, Object> loadSelection(Long sessionId);

    /**
     * 保存会话的知识库选择与联网检索开关
     *
     * @param sessionId       会话 ID
     * @param selectedIds     选中的知识库 ID 列表
     * @param enableWebSearch 是否开启联网检索，null 表示不更新
     */
    void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch);

    /**
     * 保存会话的知识库选择与联网检索开关
     *
     * @param enableKnowledge 是否启用知识库检索，null 表示不更新
     */
    void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch, Boolean enableKnowledge);

    /**
     * 保存会话的知识库选择、联网检索开关与选中技能（instanceId 或 publishKey 字符串）
     *
     * @param selectedSkillKey 当前会话选中的技能 key，空字符串表示清除；null 表示不更新该字段
     */
    void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch, Boolean enableKnowledge,
            String selectedSkillKey);

    /**
     * 保存会话知识库选择，并记录三态：ALL（默认全部）/EXPLICIT（显式子集）/NONE（明确空选择）。
     *
     * @param selectionMode 三态；null 表示不更新
     */
    void saveSelection(Long sessionId, List<Long> selectedIds, Boolean enableWebSearch, Boolean enableKnowledge,
            String selectedSkillKey, String selectionMode);
}
