package com.wanji.know.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.response.ChatKnowledgeBaseResponse;
import com.wanji.know.mapper.AiKnowledgeMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 将智能体绑定的知识库 ID 解析为检索用的二级叶子库列表（与聊天页 knowledge-bases 一致）。
 */
public final class AgentKnowledgeIdResolver {

    private AgentKnowledgeIdResolver() {
    }

    public static List<Long> resolveRetrievalLeafIds(AiKnowledgeMapper aiKnowledgeMapper, AiAgent agent) {
        if (agent == null || aiKnowledgeMapper == null || StrUtil.isBlank(agent.getKnowIds())) {
            return List.of();
        }
        List<Long> boundIds = Arrays.stream(agent.getKnowIds().split(","))
                .map(String::trim)
                .filter(StrUtil::isNotBlank)
                .map(Long::parseLong)
                .distinct()
                .collect(Collectors.toList());
        if (boundIds.isEmpty()) {
            return List.of();
        }
        List<ChatKnowledgeBaseResponse> options = ChatKnowledgeBaseListBuilder.build(aiKnowledgeMapper, boundIds);
        if (CollUtil.isEmpty(options)) {
            return List.of();
        }
        List<Long> leafIds = new ArrayList<>();
        for (ChatKnowledgeBaseResponse opt : options) {
            if (opt == null || opt.getId() == null) {
                continue;
            }
            if (Integer.valueOf(2).equals(opt.getLevel())) {
                leafIds.add(opt.getId());
            }
        }
        if (!leafIds.isEmpty()) {
            return leafIds.stream().distinct().collect(Collectors.toList());
        }
        // 兜底：绑定项本身已是二级库
        List<AiKnowledge> rows = aiKnowledgeMapper.selectByIds(boundIds);
        return rows.stream()
                .filter(k -> k != null && Integer.valueOf(2).equals(k.getLevel()))
                .map(AiKnowledge::getId)
                .distinct()
                .collect(Collectors.toList());
    }

    /** 解析智能体 know_ids 字段中的原始 ID（含一级/二级）。 */
    public static Set<Long> parseBoundKnowIdSet(AiAgent agent) {
        if (agent == null || StrUtil.isBlank(agent.getKnowIds())) {
            return Set.of();
        }
        Set<Long> out = new LinkedHashSet<>();
        Arrays.stream(agent.getKnowIds().split(","))
                .map(String::trim)
                .filter(StrUtil::isNotBlank)
                .map(Long::parseLong)
                .filter(id -> id != null && id > 0)
                .forEach(out::add);
        return out;
    }

    /** 从候选 ID 中保留 DB 中存在的二级叶子库。 */
    public static List<Long> filterValidLevel2Ids(AiKnowledgeMapper aiKnowledgeMapper, List<Long> ids) {
        if (aiKnowledgeMapper == null || CollUtil.isEmpty(ids)) {
            return List.of();
        }
        List<Long> distinct = ids.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .collect(Collectors.toList());
        if (distinct.isEmpty()) {
            return List.of();
        }
        return aiKnowledgeMapper.selectList(
                        new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AiKnowledge>()
                                .in(AiKnowledge::getId, distinct)
                                .eq(AiKnowledge::getLevel, 2))
                .stream()
                .map(AiKnowledge::getId)
                .filter(id -> id != null)
                .distinct()
                .collect(Collectors.toList());
    }

    /** 智能体显式绑定的库（原始 know_ids + 解析出的二级叶子） */
    public static Set<Long> resolveAgentBoundKnowIdSet(AiKnowledgeMapper aiKnowledgeMapper, AiAgent agent) {
        Set<Long> out = new HashSet<>(parseBoundKnowIdSet(agent));
        out.addAll(resolveRetrievalLeafIds(aiKnowledgeMapper, agent));
        return out;
    }
}
