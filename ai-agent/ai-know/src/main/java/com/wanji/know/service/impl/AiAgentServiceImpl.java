package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.annotation.DataScope;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.exception.base.BaseException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.system.service.ISysDeptService;
import com.wanji.know.constant.AgentScopeMode;
import com.wanji.know.constant.AgentStatus;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.request.SearchRequest;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IAiAgentService;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IAiSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 智能体管理Service业务层处理
 *
 * @author wanji
 * @date 2026-01-07
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiAgentServiceImpl extends ServiceImpl<AiAgentMapper, AiAgent> implements IAiAgentService {

    private final AiKnowledgeMapper aiKnowledgeMapper;

    private final IAiDocumentsService aiDocumentsService;

    private final IAiSearchService aiSearchService;

    private final ISysDeptService sysDeptService;

    @Override
    public List<KbDocumentResponse> search(SearchRequest searchRequest) {
        log.info("开始搜索：{}", searchRequest.getContent());
        AiAgent aiAgent = new AiAgent();
        aiAgent.setUniqueKey(searchRequest.getUniqueKey());
        List<AiAgent> aiAgents = this.selectAiAgentList(aiAgent);

        if (CollUtil.isEmpty(aiAgents)) {
            throw new RuntimeException("您没有可用的智能体！");
        }

        String agentKnowIds = aiAgents.get(0).getKnowIds();
        if (StrUtil.isBlank(agentKnowIds)) {
            return Collections.emptyList();
        }
        List<Long> knowIdList = Arrays.stream(agentKnowIds.split(","))
                .map(String::trim)
                .filter(StrUtil::isNotBlank)
                .map(Long::parseLong)
                .collect(Collectors.toList());
        if (CollUtil.isEmpty(knowIdList)) {
            return Collections.emptyList();
        }
        // 转换为未删除的知识库
        List<String> aiKnowledge = aiKnowledgeMapper.selectByIds(knowIdList).stream().map(AiKnowledge::getId).map(String::valueOf).filter(StrUtil::isNotBlank).toList();
        if (CollUtil.isEmpty(aiKnowledge)) {
            return Collections.emptyList();
        }
        if (aiKnowledge.size() != knowIdList.size()) {
            // 1. 提取数据库中实际存在的 ID 集合
            Set<String> existingIds = knowIdList.stream()
                    .map(String::valueOf)
                    .collect(Collectors.toSet());

            // 3. 找出缺失的 ID：输入中有，但数据库中没有
            List<String> missingIds = existingIds.stream()
                    .filter(id -> !aiKnowledge.contains(id))
                    .toList();

            log.warn("知识库ID数量不匹配！期望: {}, 实际: {}, 缺失的ID: {}",
                    knowIdList.size(), aiKnowledge.size(), missingIds);

        }

        List<KbDocument> kbDocuments = aiSearchService.search(aiKnowledge, searchRequest.getContent());
        
        if (CollUtil.isEmpty(kbDocuments)) {
            return Collections.emptyList();
        }

        // 批量查询文档详情，避免N+1查询问题
        List<String> esDocIds = kbDocuments.stream()
                .map(KbDocument::getId)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toList());

        java.util.Map<String, com.wanji.know.domain.AiDocuments> documentsMap = 
                this.aiDocumentsService.getDocumentsByEsIds(esDocIds);

        return kbDocuments.stream()
                .map(kbDocument -> {
                    KbDocumentResponse response = new KbDocumentResponse(kbDocument);
                    com.wanji.know.domain.AiDocuments doc = documentsMap.get(kbDocument.getId());
                    if (doc != null) {
                        response.setTitle(doc.getTitle());
                        response.setDocumentId(doc.getId());
                    }
                    return response;
                })
                .filter(kbDocumentResponse -> kbDocumentResponse.getDocumentId() != null)
                .toList();
    }


    /**
     * 查询智能体管理
     *
     * @param id 智能体管理主键
     * @return 智能体管理
     */
    @Override
    public AiAgent selectAiAgentById(Long id) {
        AiAgent aiAgent = getBaseMapper().selectAiAgentById(id);
        if (aiAgent == null) {
            return null;
        }
        // 通用智能体不绑定固定知识库，know_ids 为空时返回空 knowList，避免 split 空指针
        if (StrUtil.isBlank(aiAgent.getKnowIds())) {
            aiAgent.setKnowList(Collections.emptyList());
        } else {
            attachKnowListIfPresent(aiAgent);
        }
        return aiAgent;
    }

    /**
     * 查询智能体管理列表
     *
     * @param aiAgent 智能体管理
     * @return 智能体管理
     */
    @Override
    @DataScope(deptAlias = "ai_agent")
    public List<AiAgent> selectAiAgentList(AiAgent aiAgent) {
        List<AiAgent> aiAgents = getBaseMapper().selectAiAgentList(aiAgent);
        aiAgents.forEach(this::attachKnowListIfPresent);
        return aiAgents;
    }

    @Override
    public List<AiAgent> listPartnerOpenAgents() {
        LambdaQueryWrapper<AiAgent> w = new LambdaQueryWrapper<>();
        w.eq(AiAgent::getStatus, AgentStatus.OPEN.getStatus());
        // 通用智能体不出现在「智能伙伴」列表；COALESCE 兼容历史数据 agent_type 为空
        w.apply("COALESCE(agent_type, 'NORMAL') <> 'GENERAL'");
        SysUser user = null;
        try {
            user = SecurityUtils.getLoginUser().getUser();
        } catch (Exception e) {
            log.warn("listPartnerOpenAgents: 无法获取登录用户");
        }
        if (user != null && !user.isAdmin()) {
            Long deptId = user.getDeptId();
            if (deptId == null) {
                return Collections.emptyList();
            }
            List<Long> deptIds = sysDeptService.getDeptAndChildrenIds(deptId);
            String username = user.getUserName();
            w.and(q -> q.in(AiAgent::getDeptId, deptIds)
                    .or(StrUtil.isNotBlank(username), x -> x.eq(AiAgent::getCreateBy, username)));
        }
        w.orderByDesc(AiAgent::getUpdateTime);
        return list(w);
    }

    private void attachKnowListIfPresent(AiAgent agent) {
        if (agent == null || StrUtil.isBlank(agent.getKnowIds())) {
            return;
        }
        List<Long> ids = Arrays.stream(agent.getKnowIds().split(","))
                .map(String::trim)
                .filter(StrUtil::isNotBlank)
                .map(Long::parseLong)
                .toList();
        if (ids.isEmpty()) {
            return;
        }
        agent.setKnowList(aiKnowledgeMapper.selectByIds(ids));
    }

    /**
     * 新增智能体管理
     *
     * @param aiAgent 智能体管理
     * @return 结果
     */
    @Override
    public int insertAiAgent(AiAgent aiAgent) {
        // 通用智能体只能由初始化脚本创建，禁止通过普通智能体接口绕过
        if (AgentType.GENERAL.equals(aiAgent.getAgentType())
                || AgentScopeMode.DYNAMIC.equals(aiAgent.getScopeMode())) {
            throw new ServiceException("通用智能体只能通过初始化脚本创建");
        }
        aiAgent.setAgentType(AgentType.NORMAL);
        aiAgent.setScopeMode(AgentScopeMode.FIXED);
        checkKnowledge(aiAgent);
        aiAgent.setCreateTime(DateUtils.getNowDate());
        if (aiAgent.getDeptId() == null) {
            aiAgent.setDeptId(SecurityUtils.getDeptId());
        }
        aiAgent.setStatus(AgentStatus.CLOSE.getStatus());
        validatePublishButton(aiAgent);
        return getBaseMapper().insertAiAgent(aiAgent);
    }

    /** 发布页按钮配置：仅支持完整 http/https 链接；显示时必须同时提供名称与地址。 */
    private void validatePublishButton(AiAgent aiAgent) {
        String text = aiAgent.getPublishButtonText() == null
                ? null : aiAgent.getPublishButtonText().trim();
        String url = aiAgent.getPublishButtonUrl() == null
                ? null : aiAgent.getPublishButtonUrl().trim();
        aiAgent.setPublishButtonText(text);
        aiAgent.setPublishButtonUrl(url);
        if (text != null && text.length() > 32) {
            throw new ServiceException("发布页按钮名称长度不能超过32个字符");
        }
        if (url != null && url.length() > 500) {
            throw new ServiceException("发布页按钮跳转地址长度不能超过500个字符");
        }
        if (StrUtil.isNotBlank(url) && !url.matches("^https?://[^\\s]+$")) {
            throw new ServiceException("发布页按钮跳转地址必须是完整的 http:// 或 https:// 链接");
        }
        if (Boolean.TRUE.equals(aiAgent.getPublishButtonVisible())) {
            if (StrUtil.isBlank(text)) {
                throw new ServiceException("显示发布页按钮时必须填写按钮名称");
            }
            if (StrUtil.isBlank(url)) {
                throw new ServiceException("显示发布页按钮时必须填写跳转地址");
            }
        }
    }

    private void checkKnowledge(AiAgent aiAgent) {
        if (StrUtil.isNotBlank(aiAgent.getKnowIds())) {
            String[] knowIds = aiAgent.getKnowIds().split(",");
            if (knowIds.length != 0) {
                List<AiKnowledge> aiKnowledge = aiKnowledgeMapper.selectByIds(Arrays.stream(knowIds).map(Long::parseLong).toList());
                if (CollUtil.isEmpty(aiKnowledge)) {
                    throw new BaseException("绑定的知识库不存在或已删除，请重新选择二级知识库！");
                }
                if (aiKnowledge.size() != knowIds.length) {
                    throw new BaseException("部分绑定的知识库不存在或已删除，请重新选择！");
                }
                aiKnowledge.forEach(e -> {
                    if (e.getLevel() != 2) {
                        throw new BaseException("知识库必须是二级的！");
                    }
                });
            }
        }
    }

    /**
     * 修改智能体管理
     *
     * @param aiAgent 智能体管理
     * @return 结果
     */
    @Override
    public int updateAiAgent(AiAgent aiAgent) {
        AiAgent existing = aiAgent.getId() == null ? null : getBaseMapper().selectAiAgentById(aiAgent.getId());
        if (existing == null) {
            throw new ServiceException("智能体不存在");
        }
        if (AgentType.GENERAL.equals(existing.getAgentType())) {
            throw new ServiceException("通用智能体不可通过普通智能体接口修改");
        }
        if (AgentType.GENERAL.equals(aiAgent.getAgentType())
                || AgentScopeMode.DYNAMIC.equals(aiAgent.getScopeMode())) {
            throw new ServiceException("不允许把普通智能体改为通用智能体");
        }
        checkKnowledge(aiAgent);
        validatePublishButton(aiAgent);
        aiAgent.setUpdateTime(DateUtils.getNowDate());
        // 确保url字段能够被更新，即使为空字符串
        // MyBatis的<if test="url != null">会匹配空字符串，所以这里不需要特殊处理
        return getBaseMapper().updateAiAgent(aiAgent);
    }

    /**
     * 批量删除智能体管理
     *
     * @param ids 需要删除的智能体管理主键
     * @return 结果
     */
    @Override
    public int deleteAiAgentByIds(Long[] ids) {
        List<AiAgent> targets = listByIds(Arrays.asList(ids));
        if (targets.stream().anyMatch(a -> AgentType.GENERAL.equals(a.getAgentType()))) {
            throw new ServiceException("通用智能体不可删除");
        }
        return getBaseMapper().deleteAiAgentByIds(ids);
    }

    /**
     * 删除智能体管理信息
     *
     * @param id 智能体管理主键
     * @return 结果
     */
    @Override
    public int deleteAiAgentById(Long id) {
        AiAgent existing = getBaseMapper().selectAiAgentById(id);
        if (existing != null && AgentType.GENERAL.equals(existing.getAgentType())) {
            throw new ServiceException("通用智能体不可删除");
        }
        return getBaseMapper().deleteAiAgentById(id);
    }
}
