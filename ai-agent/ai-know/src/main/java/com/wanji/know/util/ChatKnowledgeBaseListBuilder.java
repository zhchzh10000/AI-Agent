package com.wanji.know.util;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.response.ChatKnowledgeBaseResponse;
import com.wanji.know.mapper.AiKnowledgeMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 智能体聊天：组装可选知识库列表（绑定一级时自动带上其下二级叶子）
 */
public final class ChatKnowledgeBaseListBuilder {

    private ChatKnowledgeBaseListBuilder() {
    }

    public static List<ChatKnowledgeBaseResponse> build(AiKnowledgeMapper aiKnowledgeMapper, List<Long> knowIdList) {
        if (knowIdList == null || knowIdList.isEmpty()) {
            return List.of();
        }
        List<AiKnowledge> knowledgeList = aiKnowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, knowIdList));
        if (knowledgeList.isEmpty()) {
            return List.of();
        }

        LinkedHashSet<Long> expandedIds = new LinkedHashSet<>(knowIdList);
        for (AiKnowledge k : knowledgeList) {
            if (k.getLevel() != null && k.getLevel() == 1) {
                List<AiKnowledge> children = aiKnowledgeMapper.selectList(
                        new LambdaQueryWrapper<AiKnowledge>()
                                .eq(AiKnowledge::getParentId, k.getId())
                                .eq(AiKnowledge::getLevel, 2));
                for (AiKnowledge c : children) {
                    expandedIds.add(c.getId());
                }
            }
        }
        // 绑定二级时一并带上其父级一级，便于聊天树勾选一级目录
        for (AiKnowledge k : knowledgeList) {
            if (k.getLevel() != null && k.getLevel() == 2 && k.getParentId() != null) {
                expandedIds.add(k.getParentId());
            }
        }
        if (expandedIds.size() > knowIdList.size()) {
            knowledgeList = aiKnowledgeMapper.selectList(
                    new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, expandedIds));
        }

        Set<Long> parentIds = knowledgeList.stream()
                .filter(k -> k.getLevel() != null && k.getLevel() == 2 && k.getParentId() != null)
                .map(AiKnowledge::getParentId)
                .collect(Collectors.toSet());
        Map<Long, String> parentNameMap = new HashMap<>();
        if (!parentIds.isEmpty()) {
            List<AiKnowledge> parents = aiKnowledgeMapper.selectList(
                    new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, parentIds));
            for (AiKnowledge p : parents) {
                parentNameMap.put(p.getId(), p.getName());
            }
        }

        List<ChatKnowledgeBaseResponse> result = new ArrayList<>();
        for (AiKnowledge k : knowledgeList) {
            result.add(ChatKnowledgeBaseResponse.from(k, parentNameMap.get(k.getParentId())));
        }
        return result;
    }
}
