package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiSkill;
import com.wanji.know.domain.AiSkillInstance;
import com.wanji.know.dto.skill.SkillInstanceResponse;
import com.wanji.know.mapper.AiSkillInstanceMapper;
import com.wanji.know.mapper.AiSkillMapper;
import com.wanji.know.service.IAiSkillInstanceService;
import com.wanji.know.service.ISkillWorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiSkillInstanceServiceImpl implements IAiSkillInstanceService {

    private final AiSkillInstanceMapper instanceMapper;
    private final AiSkillMapper aiSkillMapper;
    private final ISkillWorkspaceService skillWorkspaceService;

    @Override
    public List<SkillInstanceResponse> listMyInstances(String username) {
        syncOwnedInstancesForActiveTools(username);
        List<AiSkillInstance> rows = instanceMapper.selectList(
                new LambdaQueryWrapper<AiSkillInstance>()
                        .eq(AiSkillInstance::getUserKey, username)
                        .eq(AiSkillInstance::getStatus, AiSkillInstance.STATUS_ACTIVE)
                        .orderByDesc(AiSkillInstance::getUpdateTime));
        List<SkillInstanceResponse> out = new ArrayList<>();
        for (AiSkillInstance row : rows) {
            out.add(toResponse(row, username));
        }
        return out;
    }

    @Override
    public SkillInstanceResponse getInstanceDetail(Long instanceId, String username) {
        AiSkillInstance inst = requireOwnedInstance(instanceId, username);
        return toResponse(inst, username);
    }

    @Override
    public int syncDisplayNameByCatalog(Long catalogSkillId, String newDisplayName) {
        if (catalogSkillId == null || StrUtil.isBlank(newDisplayName)) {
            return 0;
        }
        LambdaUpdateWrapper<AiSkillInstance> uw = new LambdaUpdateWrapper<AiSkillInstance>()
                .eq(AiSkillInstance::getCatalogSkillId, catalogSkillId)
                .eq(AiSkillInstance::getStatus, AiSkillInstance.STATUS_ACTIVE)
                .set(AiSkillInstance::getDisplayName, newDisplayName.trim())
                .set(AiSkillInstance::getUpdateTime, new Date());
        return instanceMapper.update(null, uw);
    }

    @Override
    public AiSkillInstance requireOwnedInstance(Long instanceId, String username) {
        if (instanceId == null) {
            throw new ServiceException("实例 ID 不能为空");
        }
        AiSkillInstance inst = instanceMapper.selectById(instanceId);
        if (inst == null || !AiSkillInstance.STATUS_ACTIVE.equals(inst.getStatus())) {
            throw new ServiceException("技能实例不存在");
        }
        if (!username.equals(inst.getUserKey())) {
            throw new ServiceException("无权访问该技能实例");
        }
        return inst;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillInstance createOwnedInstanceAndPromoteWorkspace(Long catalogSkillId, String username,
            String skillName) {
        AiSkillInstance existing = instanceMapper.selectByUserAndCatalog(username, catalogSkillId);
        if (existing != null) {
            try {
                skillWorkspaceService.promoteDraftOrLegacyToInstance(username, skillName, existing.getId());
            } catch (IOException e) {
                throw new ServiceException("迁入个人工作区失败: " + e.getMessage());
            }
            return existing;
        }
        AiSkillInstance inst = insertInstanceRow(username, catalogSkillId, null, AiSkillInstance.TYPE_OWNED);
        try {
            skillWorkspaceService.promoteDraftOrLegacyToInstance(username, skillName, inst.getId());
        } catch (IOException e) {
            throw new ServiceException("迁入个人工作区失败: " + e.getMessage());
        }
        inst.setWorkspacePath(skillWorkspaceService.buildInstanceWorkspaceRelPath(username, inst.getId()));
        inst.setUpdateTime(new Date());
        instanceMapper.updateById(inst);
        return inst;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillInstance ensureOwnedInstance(Long catalogSkillId, String username, String skillName) {
        AiSkill catalog = aiSkillMapper.selectById(catalogSkillId);
        if (isToolCatalog(catalog)) {
            AiSkillInstance existing = instanceMapper.selectByUserAndCatalog(username, catalogSkillId);
            if (existing != null) {
                return existing;
            }
            return insertInstanceRow(username, catalogSkillId, null, AiSkillInstance.TYPE_OWNED);
        }
        AiSkillInstance existing = instanceMapper.selectByUserAndCatalog(username, catalogSkillId);
        if (existing != null) {
            if (!skillWorkspaceService.instanceWorkspaceExists(username, existing.getId())) {
                try {
                    skillWorkspaceService.promoteDraftOrLegacyToInstance(username, skillName, existing.getId());
                } catch (IOException e) {
                    throw new ServiceException("迁入个人工作区失败: " + e.getMessage());
                }
            }
            return existing;
        }
        return createOwnedInstanceAndPromoteWorkspace(catalogSkillId, username, skillName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long installFromCatalog(Long catalogSkillId, String username) {
        AiSkill catalog = aiSkillMapper.selectById(catalogSkillId);
        if (catalog == null || "1".equals(catalog.getDelFlag())) {
            throw new ServiceException("技能不存在");
        }
        // 作者安装/使用自己的技能：不校验公开，工具型无需工作区
        if (username.equals(catalog.getCreateBy())) {
            AiSkillInstance owned = ensureOwnedInstance(catalogSkillId, username, catalog.getName());
            return owned.getId();
        }
        if (catalog.getIsPublic() == null || catalog.getIsPublic() != 1) {
            throw new ServiceException("仅可安装公开技能");
        }
        AiSkillInstance dup = instanceMapper.selectByUserAndCatalog(username, catalogSkillId);
        if (dup != null) {
            return dup.getId();
        }
        if (isToolCatalog(catalog)) {
            AiSkillInstance inst = insertInstanceRow(username, catalogSkillId, null, AiSkillInstance.TYPE_INSTALLED);
            bumpProductCount(catalog);
            return inst.getId();
        }
        AiSkillInstance authorInst = instanceMapper.selectByUserAndCatalog(catalog.getCreateBy(), catalogSkillId);
        if (authorInst == null) {
            authorInst = ensureOwnedInstance(catalogSkillId, catalog.getCreateBy(), catalog.getName());
        }
        Path source = skillWorkspaceService.resolveUserInstanceRootPath(catalog.getCreateBy(), authorInst.getId());
        if (!skillWorkspaceService.pathExists(source)) {
            throw new ServiceException("源技能工作区不存在，无法安装");
        }
        AiSkillInstance inst = insertInstanceRow(username, catalogSkillId, authorInst.getId(),
                AiSkillInstance.TYPE_INSTALLED);
        try {
            skillWorkspaceService.copyWorkspaceTree(source,
                    skillWorkspaceService.resolveUserInstanceRootPath(username, inst.getId()));
        } catch (IOException e) {
            throw new ServiceException("复制技能工作区失败: " + e.getMessage());
        }
        inst.setWorkspacePath(skillWorkspaceService.buildInstanceWorkspaceRelPath(username, inst.getId()));
        inst.setUpdateTime(new Date());
        instanceMapper.updateById(inst);
        bumpProductCount(catalog);
        return inst.getId();
    }

    private void bumpProductCount(AiSkill catalog) {
        if (catalog == null || catalog.getId() == null) {
            return;
        }
        AiSkill update = new AiSkill();
        update.setId(catalog.getId());
        update.setProductCount((catalog.getProductCount() == null ? 0L : catalog.getProductCount()) + 1L);
        update.setUpdateTime(new Date());
        aiSkillMapper.updateById(update);
    }

    private static boolean isToolCatalog(AiSkill catalog) {
        return catalog != null && "tool".equalsIgnoreCase(StrUtil.blankToDefault(catalog.getSkillType(), ""));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void uninstallInstance(Long instanceId, String username) {
        AiSkillInstance inst = requireOwnedInstance(instanceId, username);
        if (!AiSkillInstance.TYPE_INSTALLED.equals(inst.getInstanceType())) {
            throw new ServiceException("自建技能实例不可卸载，请从技能管理删除");
        }
        try {
            skillWorkspaceService.deleteUserInstanceWorkspace(username, inst.getId());
        } catch (IOException e) {
            throw new ServiceException("删除实例工作区失败: " + e.getMessage());
        }
        inst.setStatus("removed");
        inst.setUpdateBy(username);
        inst.setUpdateTime(new Date());
        instanceMapper.deleteById(inst.getId());
    }

    @Override
    public Long resolveInstanceIdForChat(Long catalogSkillId, String username) {
        if (catalogSkillId == null) {
            throw new ServiceException("skillId 不能为空");
        }
        AiSkill catalog = aiSkillMapper.selectById(catalogSkillId);
        if (catalog == null) {
            throw new ServiceException("技能不存在");
        }
        if (username.equals(catalog.getCreateBy())) {
            AiSkillInstance owned = ensureOwnedInstance(catalogSkillId, username, catalog.getName());
            return owned.getId();
        }
        if (catalog.getIsPublic() != null && catalog.getIsPublic() == 1) {
            AiSkillInstance installed = instanceMapper.selectByUserAndCatalog(username, catalogSkillId);
            if (installed == null) {
                throw new ServiceException("请先将该公开技能安装到个人工作空间");
            }
            return installed.getId();
        }
        throw new ServiceException("无权使用该技能");
    }

    @Override
    public String resolveWorkspaceAbsolutePath(Long instanceId, String username) {
        requireOwnedInstance(instanceId, username);
        Path p = skillWorkspaceService.resolveUserInstanceRootPath(username, instanceId);
        return p.toAbsolutePath().normalize().toString();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteOwnedInstanceForCatalog(Long catalogSkillId, String username) {
        AiSkillInstance inst = instanceMapper.selectByUserAndCatalog(username, catalogSkillId);
        if (inst == null) {
            return;
        }
        try {
            skillWorkspaceService.deleteUserInstanceWorkspace(username, inst.getId());
        } catch (IOException e) {
            throw new ServiceException("删除实例工作区失败: " + e.getMessage());
        }
        instanceMapper.deleteById(inst.getId());
    }

    private AiSkillInstance insertInstanceRow(String username, Long catalogSkillId, Long sourceInstanceId,
            String instanceType) {
        AiSkill catalog = aiSkillMapper.selectById(catalogSkillId);
        Date now = new Date();
        AiSkillInstance inst = new AiSkillInstance();
        inst.setUserKey(username);
        inst.setCatalogSkillId(catalogSkillId);
        inst.setSourceInstanceId(sourceInstanceId);
        inst.setInstanceType(instanceType);
        inst.setDisplayName(catalog != null ? catalog.getDisplayName() : null);
        inst.setStatus(AiSkillInstance.STATUS_ACTIVE);
        inst.setInstalledAt(now);
        inst.setCreateBy(username);
        inst.setCreateTime(now);
        inst.setUpdateBy(username);
        inst.setUpdateTime(now);
        instanceMapper.insert(inst);
        return inst;
    }

    private SkillInstanceResponse toResponse(AiSkillInstance inst, String username) {
        SkillInstanceResponse vo = new SkillInstanceResponse();
        vo.setInstanceId(inst.getId());
        vo.setCatalogSkillId(inst.getCatalogSkillId());
        vo.setInstanceType(inst.getInstanceType());
        vo.setWorkspacePath(inst.getWorkspacePath());
        vo.setInstalled(AiSkillInstance.TYPE_INSTALLED.equals(inst.getInstanceType()));
        vo.setUpdateTime(inst.getUpdateTime());
        Path abs = skillWorkspaceService.resolveUserInstanceRootPath(username, inst.getId());
        vo.setWorkspaceAbsPath(abs.toAbsolutePath().normalize().toString());
        AiSkill catalog = aiSkillMapper.selectById(inst.getCatalogSkillId());
        if (catalog != null) {
            vo.setName(catalog.getName());
            vo.setDisplayName(StrUtil.blankToDefault(inst.getDisplayName(), catalog.getDisplayName()));
            vo.setDescription(catalog.getDescription());
            vo.setIconUrl(catalog.getIconUrl());
            vo.setSkillType(catalog.getSkillType());
            vo.setModelId(catalog.getModelId());
        }
        vo.setFileCount(skillWorkspaceService.countInstanceFiles(username, inst.getId()));
        return vo;
    }

    /** 工具型技能在目录已 active 但历史数据可能缺实例，聊天工具栏依赖实例列表 */
    private void syncOwnedInstancesForActiveTools(String username) {
        if (StrUtil.isBlank(username)) {
            return;
        }
        List<AiSkill> tools = aiSkillMapper.selectList(
                new LambdaQueryWrapper<AiSkill>()
                        .eq(AiSkill::getCreateBy, username)
                        .eq(AiSkill::getStatus, "active")
                        .eq(AiSkill::getSkillType, "tool")
                        .and(w -> w.isNull(AiSkill::getDelFlag).or().ne(AiSkill::getDelFlag, "1")));
        for (AiSkill skill : tools) {
            if (skill == null || skill.getId() == null) {
                continue;
            }
            if (instanceMapper.selectByUserAndCatalog(username, skill.getId()) != null) {
                continue;
            }
            try {
                ensureOwnedInstance(skill.getId(), username, skill.getName());
            } catch (Exception e) {
                log.warn("补建工具技能实例失败 skillId={} user={}", skill.getId(), username, e);
            }
        }
    }
}
