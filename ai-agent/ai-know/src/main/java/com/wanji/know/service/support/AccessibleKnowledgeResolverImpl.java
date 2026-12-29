package com.wanji.know.service.support;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.constant.HttpStatus;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.general.KnowledgeAccessContext;
import com.wanji.know.dto.response.ChatKnowledgeBaseResponse;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.util.ChatKnowledgeBaseListBuilder;
import com.wanji.system.mapper.SysUserMapper;
import com.wanji.system.service.ISysDeptService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 通用智能体动态知识库范围解析实现。
 *
 * <p>范围公式：管理员 = 全部未删除二级库；普通用户 = 本部门及子部门二级库
 * ∪ 共享给本部门且对当前部门可见的二级库。无部门用户返回空集合，不放大权限。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccessibleKnowledgeResolverImpl implements AccessibleKnowledgeResolver {

    private static final int DEFAULT_MAX_KB_IDS = 20;

    private final AiKnowledgeMapper aiKnowledgeMapper;

    private final SysUserMapper sysUserMapper;

    private final ISysDeptService sysDeptService;

    private final IGeneralAgentConfigService generalAgentConfigService;

    @Override
    public List<Long> resolveLeafIds(Long userId) {
        return resolveLeafIds(userId, KnowledgeAccessContext.disabled());
    }

    @Override
    public List<Long> resolveLeafIds(Long userId, KnowledgeAccessContext context) {
        if (userId == null) {
            return List.of();
        }
        SysUser user = sysUserMapper.selectUserById(userId);
        if (user == null) {
            return List.of();
        }
        // 账号停用或已删除：不返回任何知识库
        if (!"0".equals(user.getStatus()) || (user.getDelFlag() != null && !"0".equals(user.getDelFlag()))) {
            log.info("[KB] 通用智能体范围解析：用户不可用 userId={} status={} delFlag={}",
                    userId, user.getStatus(), user.getDelFlag());
            return List.of();
        }
        // 管理员返回全部未删除二级库（逻辑删除由 @TableLogic 自动过滤）
        if (user.isAdmin()) {
            return toIds(aiKnowledgeMapper.selectList(new LambdaQueryWrapper<AiKnowledge>()
                    .eq(AiKnowledge::getLevel, 2)
                    .orderByDesc(AiKnowledge::getUpdateTime)));
        }
        Long deptId = user.getDeptId();
        if (deptId == null) {
            // 无部门用户不返回自有库，也不放大共享范围
            return List.of();
        }
        List<Long> deptIds = sysDeptService.getDeptAndChildrenIds(deptId);
        if (CollUtil.isEmpty(deptIds)) {
            return List.of();
        }

        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        List<AiKnowledge> ownLeaves = aiKnowledgeMapper.selectList(new LambdaQueryWrapper<AiKnowledge>()
                .eq(AiKnowledge::getLevel, 2)
                .in(AiKnowledge::getDeptId, deptIds)
                .orderByDesc(AiKnowledge::getUpdateTime));
        ownLeaves.forEach(k -> ids.add(k.getId()));

        AiGeneralAgentConfig config = generalAgentConfigService.getConfig();
        if (!Boolean.FALSE.equals(config.getIncludeShared())) {
            List<AiKnowledge> sharedLeaves = aiKnowledgeMapper.selectList(new LambdaQueryWrapper<AiKnowledge>()
                    .eq(AiKnowledge::getLevel, 2)
                    .eq(AiKnowledge::getShared, 1)
                    .ne(AiKnowledge::getDeptId, deptId)
                    // 共享语义与 KnowledgeShareAccessHelper#isSharedToDept 保持一致：
                    // 无共享范围记录 = 全部其他部门；有记录则必须包含当前部门
                    .apply("(NOT EXISTS (SELECT 1 FROM ai_knowledge_share_dept s "
                                    + "WHERE s.knowledge_id = ai_knowledge.id) "
                                    + "OR EXISTS (SELECT 1 FROM ai_knowledge_share_dept s "
                                    + "WHERE s.knowledge_id = ai_knowledge.id AND s.dept_id = {0}))",
                            deptId)
                    .orderByDesc(AiKnowledge::getUpdateTime));
            sharedLeaves.forEach(k -> ids.add(k.getId()));
        }
        return new ArrayList<>(ids);
    }

    @Override
    public List<AiKnowledge> resolveLeaves(Long userId) {
        List<Long> ids = resolveLeafIds(userId);
        if (ids.isEmpty()) {
            return List.of();
        }
        return aiKnowledgeMapper.selectByIds(ids);
    }

    @Override
    public List<ChatKnowledgeBaseResponse> resolveChatKnowledgeList(Long userId) {
        List<Long> ids = resolveLeafIds(userId);
        if (ids.isEmpty()) {
            return List.of();
        }
        // 复用现有构建器补齐父级目录名，再只保留二级库，保证返回字段与普通智能体一致
        return ChatKnowledgeBaseListBuilder.build(aiKnowledgeMapper, ids).stream()
                .filter(item -> Integer.valueOf(2).equals(item.getLevel()))
                .toList();
    }

    @Override
    public List<Long> validateAndNormalize(Long userId, List<Long> requestedIds) {
        return validateAndNormalize(userId, requestedIds, KnowledgeAccessContext.disabled());
    }

    @Override
    public List<Long> validateAndNormalize(Long userId, List<Long> requestedIds, KnowledgeAccessContext context) {
        if (userId == null) {
            throw new GeneralAgentException("请先登录", HttpStatus.UNAUTHORIZED);
        }
        List<Long> accessible = resolveLeafIds(userId, context);
        if (requestedIds == null) {
            // “全部”是独立语义，不受手动选择上限影响；但受平台硬上限保护，禁止静默截断
            int hardLimit = generalAgentConfigService.getAccessibleKbHardLimit();
            if (accessible.size() > hardLimit) {
                throw new GeneralAgentException("可访问知识库超过 " + hardLimit + " 个，请手动选择",
                        HttpStatus.BAD_REQUEST);
            }
            return accessible;
        }
        if (requestedIds.isEmpty()) {
            // 用户明确取消全部选择，禁止回退为全部
            return List.of();
        }
        List<Long> normalized = requestedIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        int maxKbIds = generalAgentConfigService.getConfig().getMaxKbIds() == null
                ? DEFAULT_MAX_KB_IDS
                : generalAgentConfigService.getConfig().getMaxKbIds();
        if (normalized.size() > maxKbIds) {
            throw new GeneralAgentException("单次最多选择 " + maxKbIds + " 个知识库", HttpStatus.BAD_REQUEST);
        }
        Set<Long> accessibleSet = new HashSet<>(accessible);
        List<Long> invalid = normalized.stream()
                .filter(id -> !accessibleSet.contains(id))
                .toList();
        if (!invalid.isEmpty()) {
            throw new GeneralAgentException("知识库超出权限范围", HttpStatus.FORBIDDEN);
        }
        return normalized;
    }

    @Override
    public boolean isReadable(Long userId, Long knowledgeId) {
        return knowledgeId != null && resolveLeafIds(userId).contains(knowledgeId);
    }

    private List<Long> toIds(List<AiKnowledge> leaves) {
        return leaves.stream()
                .map(AiKnowledge::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }
}
