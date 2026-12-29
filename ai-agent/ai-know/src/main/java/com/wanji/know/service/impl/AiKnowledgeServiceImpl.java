package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.annotation.DataScope;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.TreeUtils;
import com.wanji.common.utils.sql.SqlUtil;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.request.CreateKnowledgeRequest;
import com.wanji.know.dto.response.TreeKnowledgeResponse;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IAiKnowledgeService;
import com.wanji.know.service.IKnowledgeBaseService;
import com.wanji.know.util.KnowledgeShareAccessHelper;
import com.wanji.common.core.domain.entity.SysDept;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.system.mapper.SysDeptMapper;
import com.wanji.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiKnowledgeServiceImpl extends ServiceImpl<AiKnowledgeMapper, AiKnowledge> implements IAiKnowledgeService {

    private final IKnowledgeBaseService knowledgeBaseService;

    private final AiDocumentsMapper aiDocumentsMapper;

    private final AiAgentMapper aiAgentMapper;

    private final SysUserMapper sysUserMapper;

    private final SysDeptMapper sysDeptMapper;

    private final com.wanji.know.mapper.AiKnowledgeShareDeptMapper knowledgeShareDeptMapper;


    @Override
    @DataScope(deptAlias = "ai_knowledge")
    public List<AiKnowledge> selectAiKnowledgeList(AiKnowledge aiKnowledge) {
        LambdaQueryWrapper<AiKnowledge> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.isNull(AiKnowledge::getParentId);
        queryWrapper.eq(AiKnowledge::getLevel, 1);
        // 按归属部门过滤（管理员选择某部门时；普通用户已被 @DataScope 限定本部门，无需此条件）
        queryWrapper.eq(aiKnowledge.getDeptId() != null, AiKnowledge::getDeptId, aiKnowledge.getDeptId());
        queryWrapper.like(StrUtil.isNotBlank(aiKnowledge.getName()), AiKnowledge::getName, aiKnowledge.getName())
                .orderByDesc(AiKnowledge::getUpdateTime);

        SqlUtil.dataScope(aiKnowledge, queryWrapper);
        List<AiKnowledge> list = list(queryWrapper);
        if (list.isEmpty()) {
            return list;
        }
        List<Long> parentIds = list.stream().map(AiKnowledge::getId).collect(Collectors.toList());
        List<Map<String, Object>> countList = baseMapper.countEnabledDocsByParentIds(parentIds);
        Map<Long, Integer> docCountMap = new HashMap<>();
        for (Map<String, Object> row : countList) {
            Object pid = row.get("parent_id");
            Object cnt = row.get("doc_count");
            if (pid != null && cnt != null) {
                docCountMap.put(((Number) pid).longValue(), ((Number) cnt).intValue());
            }
        }
        for (AiKnowledge k : list) {
            k.setDocCount(docCountMap.getOrDefault(k.getId(), 0));
        }
        fillCreateByName(list);
        return list;
    }

    @Override
    public List<AiKnowledge> selectSharedKnowledgeList(AiKnowledge aiKnowledge) {
        Long currentDeptId = SecurityUtils.getDeptId();
        String orderByColumn = aiKnowledge != null && aiKnowledge.getParams() != null
                ? (String) aiKnowledge.getParams().get("orderByColumn") : null;
        String isAsc = aiKnowledge != null && aiKnowledge.getParams() != null
                ? (String) aiKnowledge.getParams().get("isAsc") : null;
        if (StrUtil.isBlank(orderByColumn)) {
            orderByColumn = "update_time";
        }
        if (StrUtil.isBlank(isAsc)) {
            isAsc = "desc";
        }
        String name = aiKnowledge != null ? aiKnowledge.getName() : null;
        Long ownerDeptId = aiKnowledge != null ? aiKnowledge.getDeptId() : null;
        List<AiKnowledge> list = baseMapper.selectSharedKnowledgeIndex(
                name, currentDeptId, ownerDeptId, orderByColumn, isAsc.toLowerCase());
        if (list.isEmpty()) {
            return list;
        }
        List<Long> parentIds = list.stream().map(AiKnowledge::getId).collect(Collectors.toList());
        List<Map<String, Object>> countList = baseMapper.countSharedDocsByParentIds(parentIds, currentDeptId);
        Map<Long, Integer> docCountMap = new HashMap<>();
        for (Map<String, Object> row : countList) {
            Object pid = row.get("parent_id");
            Object cnt = row.get("doc_count");
            if (pid != null && cnt != null) {
                docCountMap.put(((Number) pid).longValue(), ((Number) cnt).intValue());
            }
        }
        for (AiKnowledge k : list) {
            int sharedCount = docCountMap.getOrDefault(k.getId(), 0);
            k.setSharedDocCount(sharedCount);
            k.setDocCount(sharedCount);
        }
        fillCreateByName(list);
        return list;
    }

    /**
     * 按 createBy（user_name）批量回填 createByName（nick_name）。
     * 列表已带 createBy；查不到昵称时回退为 createBy 本身，确保前端 @创建人 始终有值。
     */
    private void fillCreateByName(List<AiKnowledge> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<String> userNames = list.stream()
                .map(AiKnowledge::getCreateBy)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .collect(Collectors.toList());
        if (userNames.isEmpty()) {
            return;
        }
        Map<String, String> nameMap = new HashMap<>();
        try {
            for (SysUser u : sysUserMapper.selectNickNameByUserNames(userNames)) {
                if (u != null && StrUtil.isNotBlank(u.getUserName())) {
                    nameMap.put(u.getUserName(), u.getNickName());
                }
            }
        } catch (Exception e) {
            log.warn("回填知识库创建人昵称失败，回退为 user_name: {}", e.getMessage());
        }
        for (AiKnowledge k : list) {
            String uname = k.getCreateBy();
            k.setCreateByName(StrUtil.isNotBlank(uname) ? nameMap.getOrDefault(uname, uname) : null);
        }
    }

    @DataScope(deptAlias = "ai_knowledge")
    @Override
    public List<TreeKnowledgeResponse> selectAiKnowledgeTree(AiKnowledge aiKnowledge) {
        if (aiKnowledge == null || aiKnowledge.getParentId() == null) {
            throw new IllegalArgumentException("参数错误");
        }
        AiKnowledge parent = getById(aiKnowledge.getParentId());
        if (parent == null || parent.getLevel() != 1) {
            throw new IllegalArgumentException("知识库不存在或已被删除或者不是根节点");
        }
        LambdaQueryWrapper<AiKnowledge> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.eq(AiKnowledge::getParentId, aiKnowledge.getParentId());
        queryWrapper.eq(AiKnowledge::getLevel, 2);
        queryWrapper.like(StrUtil.isNotBlank(aiKnowledge.getName()), AiKnowledge::getName, aiKnowledge.getName())
                .orderByDesc(AiKnowledge::getUpdateTime);
        SqlUtil.dataScope(aiKnowledge, queryWrapper);
        List<AiKnowledge> list = list(queryWrapper);
        list.add(parent);
        List<TreeKnowledgeResponse> knowledgeTree = list.stream().map(TreeKnowledgeResponse::new).toList();
        return TreeUtils.makeTree(knowledgeTree, TreeKnowledgeResponse::getParentId, TreeKnowledgeResponse::getId, x -> x.getParentId() == null, TreeKnowledgeResponse::setChildren);
    }

    @Override
    public List<TreeKnowledgeResponse> selectSharedKnowledgeTree(AiKnowledge aiKnowledge) {
        if (aiKnowledge == null || aiKnowledge.getParentId() == null) {
            throw new IllegalArgumentException("参数错误");
        }
        AiKnowledge parent = getById(aiKnowledge.getParentId());
        if (parent == null || parent.getLevel() != 1) {
            throw new IllegalArgumentException("知识库不存在或已被删除或者不是根节点");
        }
        Long currentDeptId = SecurityUtils.getDeptId();
        if (currentDeptId != null && currentDeptId.equals(parent.getDeptId())) {
            throw new IllegalArgumentException("本部门知识库请使用常规接口");
        }
        LambdaQueryWrapper<AiKnowledge> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.eq(AiKnowledge::getParentId, aiKnowledge.getParentId());
        queryWrapper.eq(AiKnowledge::getLevel, 2);
        queryWrapper.eq(AiKnowledge::getShared, 1);
        queryWrapper.like(StrUtil.isNotBlank(aiKnowledge.getName()), AiKnowledge::getName, aiKnowledge.getName())
                .orderByDesc(AiKnowledge::getUpdateTime);
        List<AiKnowledge> children = list(queryWrapper);
        children = filterSharedVisibleToDept(children, currentDeptId);
        if (children.isEmpty()) {
            throw new IllegalArgumentException("该知识库下暂无共享目录");
        }
        fillDeptNames(children);
        if (parent.getDeptName() == null && parent.getDeptId() != null) {
            SysDept dept = sysDeptMapper.selectDeptById(parent.getDeptId());
            if (dept != null) {
                parent.setDeptName(dept.getDeptName());
            }
        }
        List<AiKnowledge> list = new ArrayList<>(children);
        list.add(parent);
        List<TreeKnowledgeResponse> knowledgeTree = list.stream().map(TreeKnowledgeResponse::new).toList();
        return TreeUtils.makeTree(knowledgeTree, TreeKnowledgeResponse::getParentId, TreeKnowledgeResponse::getId, x -> x.getParentId() == null, TreeKnowledgeResponse::setChildren);
    }

    @DataScope(deptAlias = "ai_knowledge")
    @Override
    public List<TreeKnowledgeResponse> useKnowledgeTree(AiKnowledge aiKnowledge) {
        LambdaQueryWrapper<AiKnowledge> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.like(StrUtil.isNotBlank(aiKnowledge.getName()), AiKnowledge::getName, aiKnowledge.getName())
                .orderByDesc(AiKnowledge::getUpdateTime);
        SqlUtil.dataScope(aiKnowledge, queryWrapper);
        List<AiKnowledge> ownList = list(queryWrapper);

        Long currentDeptId = SecurityUtils.getDeptId();
        LambdaQueryWrapper<AiKnowledge> sharedWrapper = Wrappers.lambdaQuery();
        sharedWrapper.eq(AiKnowledge::getLevel, 2);
        sharedWrapper.eq(AiKnowledge::getShared, 1);
        if (currentDeptId != null) {
            sharedWrapper.ne(AiKnowledge::getDeptId, currentDeptId);
        }
        sharedWrapper.like(StrUtil.isNotBlank(aiKnowledge.getName()), AiKnowledge::getName, aiKnowledge.getName())
                .orderByDesc(AiKnowledge::getUpdateTime);
        List<AiKnowledge> sharedLeaves = filterSharedVisibleToDept(list(sharedWrapper), currentDeptId);
        appendSharedBranches(ownList, sharedLeaves);
        fillDeptNames(ownList);

        List<TreeKnowledgeResponse> knowledgeTree = ownList.stream().map(TreeKnowledgeResponse::new).toList();
        return TreeUtils.makeTree(knowledgeTree, TreeKnowledgeResponse::getParentId, TreeKnowledgeResponse::getId, x -> x.getParentId() == null, TreeKnowledgeResponse::setChildren);
    }

    private List<AiKnowledge> filterSharedVisibleToDept(List<AiKnowledge> sharedLeaves, Long currentDeptId) {
        if (sharedLeaves == null || sharedLeaves.isEmpty()) {
            return List.of();
        }
        return sharedLeaves.stream()
                .filter(Objects::nonNull)
                .filter(k -> KnowledgeShareAccessHelper.isSharedToDept(
                        k, currentDeptId, knowledgeShareDeptMapper.selectDeptIdsByKnowledgeId(k.getId())))
                .collect(Collectors.toList());
    }

    private void appendSharedBranches(List<AiKnowledge> ownList, List<AiKnowledge> sharedLeaves) {
        if (sharedLeaves == null || sharedLeaves.isEmpty()) {
            return;
        }
        Map<Long, AiKnowledge> ownById = ownList.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(AiKnowledge::getId, k -> k, (a, b) -> a, LinkedHashMap::new));
        List<Long> parentIds = sharedLeaves.stream()
                .map(AiKnowledge::getParentId)
                .filter(Objects::nonNull)
                .distinct()
                .filter(pid -> !ownById.containsKey(pid))
                .collect(Collectors.toList());
        if (!parentIds.isEmpty()) {
            List<AiKnowledge> foreignParents = listByIds(parentIds);
            for (AiKnowledge parent : foreignParents) {
                if (parent != null && !ownById.containsKey(parent.getId())) {
                    ownList.add(parent);
                    ownById.put(parent.getId(), parent);
                }
            }
        }
        for (AiKnowledge leaf : sharedLeaves) {
            if (leaf != null && !ownById.containsKey(leaf.getId())) {
                ownList.add(leaf);
                ownById.put(leaf.getId(), leaf);
            }
        }
    }

    private void fillDeptNames(List<AiKnowledge> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (AiKnowledge k : list) {
            Long deptId = k.getDeptId();
            if (deptId == null || k.getDeptName() != null) {
                continue;
            }
            if (!nameMap.containsKey(deptId)) {
                SysDept dept = sysDeptMapper.selectDeptById(deptId);
                nameMap.put(deptId, dept != null ? dept.getDeptName() : null);
            }
            k.setDeptName(nameMap.get(deptId));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void toggleShare(Long id, boolean shared, List<Long> deptIds) {
        AiKnowledge knowledge = getById(id);
        if (knowledge == null) {
            throw new IllegalArgumentException("知识库不存在或已被删除");
        }
        if (knowledge.getLevel() == null || knowledge.getLevel() != 2) {
            throw new IllegalArgumentException("仅二级知识库目录可设置共享");
        }
        if (!canManageShare(knowledge)) {
            throw new com.wanji.common.exception.ServiceException("无权限操作共享设置");
        }
        this.update(new LambdaUpdateWrapper<AiKnowledge>()
                .set(AiKnowledge::getShared, shared ? 1 : 0)
                .set(AiKnowledge::getUpdateBy, SecurityUtils.getUsername())
                .eq(AiKnowledge::getId, id));
        knowledgeShareDeptMapper.deleteByKnowledgeId(id);
        if (!shared) {
            return;
        }
        // deptIds 空/null：全部其他部门；非空：仅所列部门（不含本知识库归属部门）
        if (deptIds == null || deptIds.isEmpty()) {
            return;
        }
        List<Long> unique = deptIds.stream()
                .filter(Objects::nonNull)
                .filter(d -> knowledge.getDeptId() == null || !d.equals(knowledge.getDeptId()))
                .distinct()
                .collect(Collectors.toList());
        if (unique.isEmpty()) {
            throw new com.wanji.common.exception.ServiceException(
                    "指定部门不能仅为知识库归属部门，请选择其他部门；若要对全部其他部门开放请选择「全部其他部门」");
        }
        knowledgeShareDeptMapper.insertBatch(id, unique);
    }

    @Override
    public List<Long> getShareDeptIds(Long knowledgeId) {
        if (knowledgeId == null) {
            return List.of();
        }
        List<Long> ids = knowledgeShareDeptMapper.selectDeptIdsByKnowledgeId(knowledgeId);
        return ids != null ? ids : List.of();
    }

    @Override
    public void assertKnowledgeReadable(Long knowledgeId) {
        if (knowledgeId == null) {
            throw new IllegalArgumentException("知识库id不能为空");
        }
        AiKnowledge knowledge = getById(knowledgeId);
        if (knowledge == null) {
            throw new IllegalArgumentException("知识库不存在或已被删除");
        }
        List<Long> scopes = knowledgeShareDeptMapper.selectDeptIdsByKnowledgeId(knowledgeId);
        if (!KnowledgeShareAccessHelper.isReadableByDept(knowledge, SecurityUtils.getDeptId(), scopes)) {
            throw new com.wanji.common.exception.ServiceException("无权限访问该知识库");
        }
    }

    private boolean canManageShare(AiKnowledge knowledge) {
        if (SecurityUtils.isAdmin()) {
            return true;
        }
        Long userId = SecurityUtils.getUserId();
        Long deptId = knowledge.getDeptId();
        if (userId == null || deptId == null) {
            return false;
        }
        return sysUserMapper.selectIsDeptLeader(userId, deptId) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createKnowledge(CreateKnowledgeRequest dto) {
        Long parentId = dto.getParentId();

        int level;
        if (parentId == null) {
            level = 1;
        } else {
            AiKnowledge parent = this.getById(parentId);
            if (parent == null || parent.getLevel() != 1) {
                throw new IllegalArgumentException("父节点必须是一级知识库");
            }
            dto.setDeptId(parent.getDeptId());
            level = 2;
        }

        boolean exists = this.exists(new LambdaQueryWrapper<AiKnowledge>()
                .eq(AiKnowledge::getParentId, parentId)
                .eq(AiKnowledge::getName, dto.getName()));
        if (exists) {
            throw new IllegalArgumentException("同级下已存在同名知识库");
        }

        AiKnowledge knowledge = new AiKnowledge()
                .setParentId(parentId)
                .setName(dto.getName())
                .setDescription(dto.getDescription())
                .setLevel(level)
                .setDeptId(dto.getDeptId())
                .setShared(0);
        knowledge.setCreateBy(SecurityUtils.getUsername());
        this.save(knowledge);
        if (level == 2) {
            knowledgeBaseService.createKnowledgeBase(knowledge.getId());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateKnowledge(Long id, CreateKnowledgeRequest dto) {
        AiKnowledge old = this.getById(id);
        if (old == null) {
            throw new IllegalArgumentException("知识库不存在或已被删除");
        }

        if (StrUtil.isNotBlank(dto.getName())) {
            boolean nameConflict = this.exists(new LambdaQueryWrapper<AiKnowledge>()
                    .eq(AiKnowledge::getParentId, old.getParentId())
                    .eq(AiKnowledge::getName, dto.getName())
                    .ne(AiKnowledge::getId, id));
            if (nameConflict) {
                throw new IllegalArgumentException("同级下已存在同名知识库");
            }
        }

        boolean isLevel1 = (old.getLevel() == 1);

        Long finalDeptId = null;

        if (dto.getDeptId() != null) {
            if (isLevel1) {
                finalDeptId = dto.getDeptId();

                this.update(new LambdaUpdateWrapper<AiKnowledge>()
                        .set(AiKnowledge::getDeptId, finalDeptId)
                        .set(AiKnowledge::getUpdateBy, SecurityUtils.getUsername())
                        .eq(AiKnowledge::getParentId, id));
            }
        }


        LambdaUpdateWrapper<AiKnowledge> updateWrapper = Wrappers.lambdaUpdate();
        updateWrapper.eq(AiKnowledge::getId, id);
        updateWrapper.set(AiKnowledge::getUpdateBy, SecurityUtils.getUsername());
        updateWrapper.set(finalDeptId != null, AiKnowledge::getDeptId, finalDeptId);
        updateWrapper.set(StrUtil.isNotBlank(dto.getName()), AiKnowledge::getName, dto.getName());
        updateWrapper.set(StrUtil.isNotBlank(dto.getDescription()), AiKnowledge::getDescription, dto.getDescription());

        this.update(updateWrapper);
    }

    @Override
    public void deleteKnowledge(Long id) {
        AiKnowledge knowledge = this.getById(id);
        if (knowledge == null) {
            throw new IllegalArgumentException("知识库不存在或已被删除");
        }

        boolean hasChildren = this.exists(new LambdaQueryWrapper<AiKnowledge>()
                .eq(AiKnowledge::getParentId, id));
        if (hasChildren) {
            throw new IllegalStateException("知识库包含子节点，无法删除");
        }

        boolean hasDocuments = aiDocumentsMapper.exists(new LambdaQueryWrapper<AiDocuments>()
                .eq(AiDocuments::getKnowledgeId, id));
        if (hasDocuments) {
            throw new IllegalStateException("知识库包含文档，无法删除");
        }

        // 叶子（二级）目录无文档时，即使有智能体绑定也允许删除；删除后清理智能体 know_ids 中的失效引用，避免残留死引用
        List<AiAgent> aiAgents = aiAgentMapper.selectList(Wrappers.lambdaQuery(AiAgent.class).apply("FIND_IN_SET({0}, know_ids) > 0", id));
        if (!aiAgents.isEmpty()) {
            String target = String.valueOf(id);
            for (AiAgent agent : aiAgents) {
                String knowIds = agent.getKnowIds();
                if (StrUtil.isBlank(knowIds)) {
                    continue;
                }
                List<String> remain = new ArrayList<>();
                for (String k : knowIds.split(",")) {
                    if (!Objects.equals(k.trim(), target)) {
                        remain.add(k.trim());
                    }
                }
                aiAgentMapper.update(null, Wrappers.lambdaUpdate(AiAgent.class)
                        .eq(AiAgent::getId, agent.getId())
                        .set(AiAgent::getKnowIds, String.join(",", remain)));
            }
        }


        this.removeById(knowledge.getId());

        knowledgeBaseService.deleteKnowledgeBase(knowledge.getId());
    }
}
