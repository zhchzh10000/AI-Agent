package com.wanji.know.integration.feishu;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiExternalChannelSession;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.mapper.AiExternalChannelSessionMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 飞书侧：智能体绑定知识库的选择、持久化与校验。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FeishuKbSelectionService {

    /** 用户发关键词时：是否仅弹卡片，或先清空已选再弹卡片 */
    public enum KbPickerKeywordIntent {
        NONE,
        /** 弹出知识库卡片（可与已选并存，点按钮为切换多选） */
        SHOW_PICKER,
        /** 清空当前会话已选知识库后再弹卡片 */
        RESET_AND_SHOW
    }

    private static final Pattern PAT_KB_CMD = Pattern.compile(
            "^kb\\s*[:：]\\s*([\\d,，\\s]+)$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final AiExternalChannelSessionMapper sessionMapper;
    private final AiKnowledgeMapper knowledgeMapper;

    /**
     * 飞书选择器展示用：将智能体绑定的知识库归并为「一级父节点」。
     * 绑定的是二级叶子时取其 parent_id；绑定的是一级则自身即父级。
     */
    public List<AiKnowledge> listParentKbBoundToAgent(AiAgent agent) {
        List<Long> ids = parseAgentKnowledgeIds(agent);
        if (CollUtil.isEmpty(ids)) {
            return List.of();
        }
        List<AiKnowledge> bound = knowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, ids));
        if (CollUtil.isEmpty(bound)) {
            return List.of();
        }
        LinkedHashSet<Long> parentIds = new LinkedHashSet<>();
        for (AiKnowledge k : bound) {
            if (k == null || k.getLevel() == null) {
                continue;
            }
            if (k.getLevel() == 2 && k.getParentId() != null) {
                parentIds.add(k.getParentId());
            } else if (k.getLevel() == 1) {
                parentIds.add(k.getId());
            }
        }
        if (parentIds.isEmpty()) {
            return List.of();
        }
        List<AiKnowledge> parents = knowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>()
                        .in(AiKnowledge::getId, parentIds)
                        .eq(AiKnowledge::getLevel, 1));
        parents.sort((a, b) -> Long.compare(a.getId(), b.getId()));
        return parents;
    }

    /**
     * 仅解析「整句为 kb:1,2」的命令；返回 null 表示不是命令。
     */
    public List<Long> parseKbCommandLine(String text) {
        if (StrUtil.isBlank(text)) {
            return null;
        }
        String t = text.trim();
        Matcher m = PAT_KB_CMD.matcher(t);
        if (!m.matches()) {
            return null;
        }
        String raw = m.group(1).replace('，', ',');
        String[] parts = raw.split(",");
        List<Long> ids = new ArrayList<>();
        for (String p : parts) {
            if (StrUtil.isBlank(p)) {
                continue;
            }
            try {
                long id = Long.parseLong(p.trim());
                if (id > 0) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
                return List.of();
            }
        }
        return ids.isEmpty() ? List.of() : ids;
    }

    /**
     * 校验并落库；返回 null 表示非法。
     */
    public List<Long> validateAndSaveSelection(Long channelId, String openId, String chatId,
            AiAgent agent, List<Long> requestedIds) {
        List<Long> allowed = parseAgentKnowledgeIds(agent);
        if (CollUtil.isEmpty(allowed)) {
            return List.of();
        }
        Set<Long> allowedSet = new HashSet<>(allowed);
        List<AiKnowledge> allowedRows = knowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, allowed));
        Set<Long> selectableParentIds = new HashSet<>();
        if (CollUtil.isNotEmpty(allowedRows)) {
            for (AiKnowledge row : allowedRows) {
                if (row == null || row.getLevel() == null) {
                    continue;
                }
                if (row.getLevel() == 2 && row.getParentId() != null) {
                    selectableParentIds.add(row.getParentId());
                } else if (row.getLevel() == 1) {
                    selectableParentIds.add(row.getId());
                }
            }
        }

        LinkedHashSet<Long> set = new LinkedHashSet<>();
        for (Long id : requestedIds) {
            if (id == null || id <= 0) {
                continue;
            }
            if (allowedSet.contains(id)) {
                set.add(id);
                continue;
            }
            if (selectableParentIds.contains(id)) {
                AiKnowledge k = knowledgeMapper.selectById(id);
                if (k != null && k.getLevel() != null && k.getLevel() == 1) {
                    set.add(id);
                }
            }
        }
        if (set.isEmpty()) {
            log.warn("知识库选择校验未通过 agentId={} requestedIds={} allowedLeafOrDirect={} selectableParentIds={}",
                    agent != null ? agent.getId() : null, requestedIds, allowed, selectableParentIds);
            return null;
        }
        List<Long> saved = new ArrayList<>(set);
        upsertSelectedKnowledgeIds(channelId, openId, chatId, saved);
        return saved;
    }

    /**
     * 飞书卡片按钮：切换多选。已在选中集中则取消该项，否则加入；全部取消后清空落库。
     *
     * @return 切换后的已选 ID 列表（可能为空）；{@code null} 表示本次操作非法（如加入的库未绑定智能体）
     */
    public List<Long> toggleKbInSelection(Long channelId, String openId, String chatId, AiAgent agent,
            Long toggleKbId) {
        if (toggleKbId == null || toggleKbId <= 0) {
            return null;
        }
        AiExternalChannelSession row = findMapping(channelId, openId, chatId);
        List<Long> current = readSelectedIds(row);
        LinkedHashSet<Long> next = new LinkedHashSet<>();
        if (CollUtil.isNotEmpty(current)) {
            next.addAll(current);
        }
        if (next.contains(toggleKbId)) {
            next.remove(toggleKbId);
        } else {
            next.add(toggleKbId);
        }
        if (next.isEmpty()) {
            upsertSelectedKnowledgeIds(channelId, openId, chatId, List.of());
            return List.of();
        }
        return validateAndSaveSelection(channelId, openId, chatId, agent, new ArrayList<>(next));
    }

    public AiExternalChannelSession findMapping(Long channelId, String openId, String chatId) {
        return sessionMapper.selectOne(
                new LambdaQueryWrapper<AiExternalChannelSession>()
                        .eq(AiExternalChannelSession::getChannelId, channelId)
                        .eq(AiExternalChannelSession::getFeishuOpenId, openId)
                        .eq(AiExternalChannelSession::getChatId, chatId)
                        .last("LIMIT 1"));
    }

    public List<Long> readSelectedIds(AiExternalChannelSession row) {
        if (row == null || StrUtil.isBlank(row.getSelectedKnowledgeIds())) {
            return null;
        }
        try {
            return Arrays.stream(row.getSelectedKnowledgeIds().split(","))
                    .map(String::trim)
                    .filter(StrUtil::isNotBlank)
                    .map(Long::parseLong)
                    .filter(id -> id > 0)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析是否应因关键词弹出知识库卡片（顺序：长词优先，避免「重选」被拆成「选」）。
     */
    public KbPickerKeywordIntent resolveKbPickerKeywordIntent(String text) {
        if (StrUtil.isBlank(text)) {
            return KbPickerKeywordIntent.NONE;
        }
        String t = text.trim();
        if (t.contains("重选知识库")) {
            return KbPickerKeywordIntent.RESET_AND_SHOW;
        }
        if (t.contains("选择知识库")) {
            return KbPickerKeywordIntent.SHOW_PICKER;
        }
        if (t.contains("选知识库")) {
            return KbPickerKeywordIntent.SHOW_PICKER;
        }
        if (isExactNihao(t)) {
            return KbPickerKeywordIntent.SHOW_PICKER;
        }
        return KbPickerKeywordIntent.NONE;
    }

    private static boolean isExactNihao(String t) {
        String s = t.trim();
        s = s.replaceAll("[。，、！？!?]+$", "");
        return "你好".equals(s);
    }

    /** 清空本渠道+用户+会话下已选知识库（用于「重选知识库」） */
    public void clearSelectedKnowledge(Long channelId, String openId, String chatId) {
        AiExternalChannelSession row = findMapping(channelId, openId, chatId);
        if (row != null) {
            row.setSelectedKnowledgeIds(null);
            sessionMapper.updateById(row);
        }
    }

    public void upsertSelectedKnowledgeIds(Long channelId, String openId, String chatId, List<Long> kbIds) {
        String csv = kbIds == null || kbIds.isEmpty()
                ? null
                : kbIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        AiExternalChannelSession row = findMapping(channelId, openId, chatId);
        if (row == null) {
            AiExternalChannelSession ins = new AiExternalChannelSession();
            ins.setChannelId(channelId);
            ins.setFeishuOpenId(openId);
            ins.setChatId(chatId);
            ins.setSessionId(null);
            ins.setSelectedKnowledgeIds(csv);
            sessionMapper.insert(ins);
        } else {
            row.setSelectedKnowledgeIds(csv);
            sessionMapper.updateById(row);
        }
    }

    public String buildKbPickerHint(List<AiKnowledge> kbs) {
        return buildKbPickerHint(kbs, null);
    }

    /**
     * @param selectedKbIds 非空时在文首回显当前已选（与卡片多选一致）；知识库超过 5 个时仅走文本引导。
     */
    public String buildKbPickerHint(List<AiKnowledge> kbs, List<Long> selectedKbIds) {
        if (CollUtil.isEmpty(kbs)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (CollUtil.isNotEmpty(selectedKbIds)) {
            sb.append("✅ 当前已选：").append(joinParentKbNames(kbs, selectedKbIds)).append("\n\n");
        }
        sb.append("请先选择要使用的知识库，再提问。\n\n");
        int i = 1;
        for (AiKnowledge k : kbs) {
            String name = StrUtil.blankToDefault(k.getName(), "知识库" + k.getId());
            sb.append(i++).append(". ").append(name).append("\n");
        }
        sb.append("\n请回复：`kb:知识库ID`，多个用英文逗号分隔（ID 见上方列表对应的一级知识库）");
        return sb.toString().trim();
    }

    /** 一级知识库列表 + 已选 ID，顿号拼接名称（顺序与 selectedKbIds 去重后一致） */
    private static String joinParentKbNames(List<AiKnowledge> kbs, List<Long> selectedKbIds) {
        LinkedHashSet<Long> uniq = new LinkedHashSet<>();
        for (Long id : selectedKbIds) {
            if (id != null && id > 0) {
                uniq.add(id);
            }
        }
        if (uniq.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (Long id : uniq) {
            if (i++ > 0) {
                sb.append("、");
            }
            String name = null;
            for (AiKnowledge k : kbs) {
                if (k != null && id.equals(k.getId())) {
                    name = StrUtil.blankToDefault(k.getName(), "知识库" + k.getId());
                    break;
                }
            }
            sb.append(name != null ? name : ("知识库 " + id));
        }
        return sb.toString();
    }

    /**
     * 智能体 {@code knowIds} 原始列表（逗号分隔）。用于飞书侧无一级知识库卡片、但未配置会话选择时的检索回退。
     */
    public List<Long> listRawAgentKnowledgeIds(AiAgent agent) {
        List<Long> ids = parseAgentKnowledgeIds(agent);
        return ids == null ? List.of() : ids;
    }

    private static List<Long> parseAgentKnowledgeIds(AiAgent agent) {
        if (agent == null || StrUtil.isBlank(agent.getKnowIds())) {
            return null;
        }
        try {
            return Arrays.stream(agent.getKnowIds().split(","))
                    .map(String::trim)
                    .filter(StrUtil::isNotBlank)
                    .map(Long::parseLong)
                    .filter(id -> id != null && id > 0)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 卡片回调：value JSON 形如 {"channelId":1,"kbId":123}
     */
    public void applyKbFromCardValue(String openId, String chatId, Long channelId, Long kbId, AiAgent agent) {
        if (channelId == null || kbId == null || agent == null) {
            return;
        }
        validateAndSaveSelection(channelId, openId, chatId, agent, List.of(kbId));
    }
}
