package com.wanji.know.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.BeanUtils;
import com.wanji.common.constant.HttpStatus;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.domain.AiSkill;
import com.wanji.know.domain.AiSkillChatMessage;
import com.wanji.know.domain.AiSkillChatSession;
import com.wanji.know.domain.AiSkillFile;
import com.wanji.know.dto.SkillSaveRequest;
import com.wanji.know.dto.SkillDetailResponse;
import com.wanji.know.dto.skill.SkillFilePayload;
import com.wanji.know.dto.skill.SkillPublishInfoResponse;
import com.wanji.know.dto.skill.SkillPublicDetailResponse;
import com.wanji.know.dto.skill.PublicSkillListItemResponse;
import com.wanji.know.mapper.AiSkillChatMessageMapper;
import com.wanji.know.mapper.AiSkillChatSessionMapper;
import com.wanji.know.mapper.AiSkillFileMapper;
import com.wanji.know.mapper.AiSkillMapper;
import com.wanji.know.service.IAiSkillInstanceService;
import com.wanji.know.service.IAiSkillService;
import com.wanji.know.service.ISkillWorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiSkillServiceImpl extends ServiceImpl<AiSkillMapper, AiSkill> implements IAiSkillService {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z0-9]+([_-][a-z0-9]+)*$");

    public static final String PUBLISH_STATUS_OPEN = "open";
    public static final String PUBLISH_STATUS_CLOSE = "close";

    private static final String API_BASE_PATH = "/public/skill/chat";

    private final ISkillWorkspaceService skillWorkspaceService;
    private final AiSkillFileMapper aiSkillFileMapper;
    private final AiSkillChatSessionMapper aiSkillChatSessionMapper;
    private final AiSkillChatMessageMapper aiSkillChatMessageMapper;
    private final IAiSkillInstanceService aiSkillInstanceService;

    @Override
    public List<AiSkill> selectVisibleList(AiSkill query, String currentUsername) {
        LambdaQueryWrapper<AiSkill> w = new LambdaQueryWrapper<>();
        if (query != null && Boolean.TRUE.equals(query.getOnlyMine())) {
            w.eq(AiSkill::getCreateBy, currentUsername);
        } else {
            w.and(x -> x.eq(AiSkill::getIsPublic, 1).or().eq(AiSkill::getCreateBy, currentUsername));
        }
        /** 草稿仅服务于创建向导，不进技能中心卡片列表 */
        w.ne(AiSkill::getStatus, "pending");
        if (query != null && StringUtils.isNotEmpty(query.getSearchKeyword())) {
            String k = "%" + query.getSearchKeyword().trim() + "%";
            w.and(x -> x.like(AiSkill::getName, k)
                    .or().like(AiSkill::getDisplayName, k)
                    .or().like(AiSkill::getDescription, k)
                    .or().like(AiSkill::getTags, k));
        }
        w.orderByDesc(AiSkill::getUpdateTime);
        List<AiSkill> rows = list(w);
        attachSkillMdForList(rows);
        return rows;
    }

    @Override
    public List<AiSkill> selectPartnerPublicCatalog(String currentUsername, String searchKeyword) {
        LambdaQueryWrapper<AiSkill> w = new LambdaQueryWrapper<>();
        w.eq(AiSkill::getIsPublic, 1);
        w.ne(AiSkill::getStatus, "pending");
        if (StringUtils.isNotEmpty(currentUsername)) {
            w.ne(AiSkill::getCreateBy, currentUsername);
        }
        if (StringUtils.isNotEmpty(searchKeyword)) {
            String k = "%" + searchKeyword.trim() + "%";
            w.and(x -> x.like(AiSkill::getName, k)
                    .or().like(AiSkill::getDisplayName, k)
                    .or().like(AiSkill::getDescription, k)
                    .or().like(AiSkill::getTags, k));
        }
        w.orderByDesc(AiSkill::getUpdateTime);
        List<AiSkill> rows = list(w);
        attachSkillMdForList(rows);
        return rows;
    }

    /**
     * 列表 SKILL.md 预览：从 {@code profile/skill-workspace/{name}/SKILL.md} 读取。
     */
    private void attachSkillMdForList(List<AiSkill> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (AiSkill s : rows) {
            if (s.getName() == null) {
                continue;
            }
            try {
                String preview = skillWorkspaceService.readSkillMdPreviewLines(s.getName(), 3, s.getCreateBy());
                if (preview != null) {
                    s.setSkillMdPreview(preview);
                }
            } catch (IOException e) {
                log.debug("skill list preview name={}: {}", s.getName(), e.toString());
            }
        }
    }

    @Override
    public SkillDetailResponse getDetailWithFiles(Long id, String currentUsername) {
        AiSkill skill = getById(id);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if (!canView(skill, currentUsername)) {
            throw new ServiceException("无权查看该技能");
        }
        SkillDetailResponse vo = new SkillDetailResponse();
        BeanUtils.copyProperties(skill, vo);
        try {
            List<SkillFilePayload> payloads = skillWorkspaceService.collectFilesForDb(skill.getName(), currentUsername);
            vo.setFiles(toAiSkillFiles(id, payloads));
        } catch (IOException e) {
            throw new ServiceException("读取技能工作区失败: " + e.getMessage());
        }
        vo.setEditable(canEdit(skill, currentUsername));
        vo.setCanManagePublish(canManagePublish(skill, currentUsername));
        return vo;
    }

    private static List<AiSkillFile> toAiSkillFiles(Long skillId, List<SkillFilePayload> payloads) {
        List<AiSkillFile> list = new ArrayList<>();
        if (payloads == null) {
            return list;
        }
        for (SkillFilePayload p : payloads) {
            if (p == null || StringUtils.isEmpty(p.getPath())) {
                continue;
            }
            AiSkillFile f = new AiSkillFile();
            f.setSkillId(skillId);
            f.setFilePath(p.getPath());
            f.setFileContent(p.getContent() == null ? "" : p.getContent());
            list.add(f);
        }
        return list;
    }

    @Override
    public SkillDetailResponse getDetailForSkillStream(Long id, String currentUsername) {
        AiSkill skill = getById(id);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if (!canView(skill, currentUsername)) {
            throw new ServiceException("无权查看该技能");
        }
        SkillDetailResponse vo = new SkillDetailResponse();
        BeanUtils.copyProperties(skill, vo);
        vo.setFiles(null);
        vo.setEditable(canEdit(skill, currentUsername));
        return vo;
    }

    private boolean canView(AiSkill skill, String username) {
        if (skill.getIsPublic() != null && skill.getIsPublic() == 1) {
            return true;
        }
        return username != null && username.equals(skill.getCreateBy());
    }

    private boolean canEdit(AiSkill skill, String username) {
        if (skill.getIsPublic() != null && skill.getIsPublic() == 1) {
            return false;
        }
        return username != null && username.equals(skill.getCreateBy());
    }

    /** 发布相关操作：所有者即可（含公开技能），与是否可编辑文件无关 */
    private boolean canManagePublish(AiSkill skill, String username) {
        return username != null && username.equals(skill.getCreateBy());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createSkill(SkillSaveRequest request, String username) {
        validateRequest(request);
        String name = sanitizeName(request.getName());
        Long explicitDraftId = request.getDraftSkillId();
        if (explicitDraftId != null) {
            return finalizeDraftSkill(explicitDraftId, request, username);
        }
        AiSkill pendingSameName = lambdaQuery()
                .eq(AiSkill::getName, name)
                .eq(AiSkill::getCreateBy, username)
                .eq(AiSkill::getStatus, "pending")
                .last("LIMIT 1")
                .one();
        if (pendingSameName != null) {
            return finalizeDraftSkill(pendingSameName.getId(), request, username);
        }
        if (isNameTakenByActiveRow(name)) {
            throw new ServiceException("技能名称已存在");
        }
        AiSkill deleted = findDeletedByName(name);
        if (deleted != null) {
            if (!username.equals(deleted.getCreateBy())) {
                throw new ServiceException("技能名称已被占用");
            }
            return recoverAndFinalizeDraft(deleted, request, username);
        }
        AiSkill entity = new AiSkill();
        entity.setName(name);
        entity.setDisplayName(request.getDisplayName().trim());
        entity.setDescription(request.getDescription().trim());
        entity.setIconUrl(StrUtil.blankToDefault(request.getIconUrl(), null));
        entity.setTags(StrUtil.blankToDefault(request.getTags(), ""));
        entity.setIsPublic(Boolean.TRUE.equals(request.getIsPublic()) ? 1 : 0);
        entity.setSkillType(normalizeSkillType(request.getSkillType()));
        entity.setModelId(request.getModelId());
        entity.setStatus("pending");
        entity.setUsageCount(0L);
        entity.setProductCount(0L);
        Date now = new Date();
        entity.setCreateBy(username);
        entity.setUpdateBy(username);
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        save(entity);
        try {
            skillWorkspaceService.replaceAllWorkspaceFiles(entity.getName(), skillSaveFilesToPayloads(request.getFiles()),
                    true, username);
        } catch (IOException e) {
            throw new ServiceException("同步技能工作区失败: " + e.getMessage());
        }
        if (isReadyForActiveStatus(request)) {
            entity.setStatus("active");
            entity.setUpdateTime(new Date());
            updateById(entity);
            ensureOwnedInstanceForChat(entity.getId(), username, name, request);
        }
        return entity.getId();
    }

    /** 聊天工具栏依赖个人实例：技能型需 SKILL.md；工具型创建即建实例 */
    private void ensureOwnedInstanceForChat(Long catalogSkillId, String username, String skillName,
            SkillSaveRequest request) {
        if (catalogSkillId == null || StringUtils.isEmpty(username)) {
            return;
        }
        if (request != null && hasSkillMd(request.getFiles())) {
            aiSkillInstanceService.createOwnedInstanceAndPromoteWorkspace(catalogSkillId, username, skillName);
            return;
        }
        if (request != null && "tool".equalsIgnoreCase(normalizeSkillType(request.getSkillType()))) {
            aiSkillInstanceService.ensureOwnedInstance(catalogSkillId, username, skillName);
        }
    }

    private void ensureOwnedInstanceForChat(AiSkill skill) {
        if (skill == null || !"active".equalsIgnoreCase(StrUtil.blankToDefault(skill.getStatus(), ""))) {
            return;
        }
        if ("tool".equalsIgnoreCase(skill.getSkillType())) {
            aiSkillInstanceService.ensureOwnedInstance(skill.getId(), skill.getCreateBy(), skill.getName());
        }
    }

    private boolean hasSkillMd(List<SkillSaveRequest.SkillFileItem> files) {
        if (files == null) {
            return false;
        }
        return files.stream().anyMatch(f -> f.getPath() != null
                && "/SKILL.md".equalsIgnoreCase(normalizePath(f.getPath()))
                && StringUtils.isNotEmpty(f.getContent()));
    }

    /** 规范化技能类型：仅认 skill / tool，其余或缺省按 skill */
    private String normalizeSkillType(String skillType) {
        return "tool".equalsIgnoreCase(skillType) ? "tool" : "skill";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateSkill(Long id, SkillSaveRequest request, String username, boolean isAdmin) {
        AiSkill skill = getById(id);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if (!isAdmin && !canEdit(skill, username)) {
            throw new ServiceException("公开技能不可编辑，或您不是所有者");
        }
        validateRequest(request);
        String name = sanitizeName(request.getName());
        long dup = lambdaQuery().eq(AiSkill::getName, name).ne(AiSkill::getId, id).count();
        if (dup > 0) {
            throw new ServiceException("技能名称已被占用");
        }
        String oldName = skill.getName();
        skill.setName(name);
        skill.setDisplayName(request.getDisplayName().trim());
        skill.setDescription(request.getDescription().trim());
        skill.setIconUrl(StrUtil.blankToDefault(request.getIconUrl(), null));
        skill.setTags(StrUtil.blankToDefault(request.getTags(), ""));
        skill.setIsPublic(Boolean.TRUE.equals(request.getIsPublic()) ? 1 : 0);
        skill.setSkillType(normalizeSkillType(request.getSkillType()));
        skill.setModelId(request.getModelId());
        skill.setUpdateBy(username);
        skill.setUpdateTime(new Date());
        try {
            skillWorkspaceService.moveWorkspaceIfPresent(oldName, name);
            skillWorkspaceService.replaceAllWorkspaceFiles(name, skillSaveFilesToPayloads(request.getFiles()), false,
                    username);
        } catch (IOException e) {
            throw new ServiceException("同步技能工作区失败: " + e.getMessage());
        }
        if (isReadyForActiveStatus(request)) {
            skill.setStatus("active");
        }
        updateById(skill);
        // 技能改名后同步刷新所有已安装实例的 displayName 快照，否则聊天框技能标签仍显示旧名
        aiSkillInstanceService.syncDisplayNameByCatalog(skill.getId(), skill.getDisplayName());
        if ("active".equals(skill.getStatus())) {
            ensureOwnedInstanceForChat(skill);
            if (request != null && hasSkillMd(request.getFiles())) {
                aiSkillInstanceService.createOwnedInstanceAndPromoteWorkspace(skill.getId(), username, name);
            }
        }
        return 1;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteByIds(Long[] ids, String username, boolean isAdmin) {
        if (ids == null || ids.length == 0) {
            return 0;
        }
        int n = 0;
        for (Long id : ids) {
            AiSkill skill = getById(id);
            if (skill == null) {
                continue;
            }
            if (!isAdmin && !username.equals(skill.getCreateBy())) {
                throw new ServiceException("只能删除自己的技能");
            }
            deleteSkillServerArtifacts(skill);
            if (removeById(id)) {
                n++;
            }
        }
        return n;
    }

    /**
     * 删除技能时同步清理：磁盘工作区 {@code profile/skill-workspace/{name}/}、库内技能包文件与会话消息。
     */
    private void deleteSkillServerArtifacts(AiSkill skill) {
        try {
            skillWorkspaceService.deleteWorkspaceIfPresent(skill.getName());
            skillWorkspaceService.deleteUserDraftWorkspace(skill.getCreateBy(), skill.getName());
            aiSkillInstanceService.deleteOwnedInstanceForCatalog(skill.getId(), skill.getCreateBy());
        } catch (IOException e) {
            throw new ServiceException("删除技能工作区失败: " + e.getMessage());
        }
        Long skillId = skill.getId();
        aiSkillFileMapper.delete(new LambdaQueryWrapper<AiSkillFile>().eq(AiSkillFile::getSkillId, skillId));
        List<AiSkillChatSession> sessions = aiSkillChatSessionMapper.selectList(
                new LambdaQueryWrapper<AiSkillChatSession>().eq(AiSkillChatSession::getSkillId, skillId));
        for (AiSkillChatSession session : sessions) {
            aiSkillChatMessageMapper.delete(
                    new LambdaQueryWrapper<AiSkillChatMessage>().eq(AiSkillChatMessage::getSessionId, session.getId()));
        }
        aiSkillChatSessionMapper.delete(
                new LambdaQueryWrapper<AiSkillChatSession>().eq(AiSkillChatSession::getSkillId, skillId));
        log.info("已删除技能服务器资源 skillId={} name={}", skillId, skill.getName());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int publish(Long id, String username, boolean isAdmin) {
        AiSkill skill = getById(id);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if (!isAdmin && !canManagePublish(skill, username)) {
            throw new ServiceException("无权操作");
        }
        try {
            // 工具型技能无工作空间，跳过 SKILL.md 校验；技能型仍须配置 SKILL.md
            if (!"tool".equalsIgnoreCase(skill.getSkillType())
                    && !skillWorkspaceService.hasNonEmptySkillMd(skill.getName(), skill.getCreateBy())) {
                throw new ServiceException("请在工作区配置 SKILL.md（非空）后再发布");
            }
        } catch (IOException e) {
            throw new ServiceException("读取技能工作区失败: " + e.getMessage());
        }
        skill.setStatus("active");
        skill.setUpdateBy(username);
        skill.setUpdateTime(new Date());
        boolean ok = updateById(skill);
        if (ok) {
            ensureOwnedInstanceForChat(skill);
        }
        return ok ? 1 : 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int togglePublic(Long id, boolean isPublic, String username) {
        AiSkill skill = getById(id);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if (!username.equals(skill.getCreateBy())) {
            throw new ServiceException("仅所有者可修改可见性");
        }
        skill.setIsPublic(isPublic ? 1 : 0);
        skill.setUpdateBy(username);
        skill.setUpdateTime(new Date());
        return updateById(skill) ? 1 : 0;
    }

    @Override
    public void incUsageCount(Long id) {
        AiSkill s = getById(id);
        if (s == null) {
            return;
        }
        s.setUsageCount((s.getUsageCount() == null ? 0L : s.getUsageCount()) + 1L);
        s.setUpdateTime(new Date());
        updateById(s);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long ensureWorkspaceDraft(String nameRaw, String displayName, String description, String tags,
            Boolean isPublic, String username) {
        String name = sanitizeName(nameRaw);
        String disp = displayName != null ? displayName.trim() : "";
        if (StringUtils.isEmpty(disp)) {
            disp = name;
        }
        AiSkill existed = lambdaQuery().eq(AiSkill::getName, name).one();
        Date now = new Date();
        if (existed != null) {
            if (!username.equals(existed.getCreateBy())) {
                throw new ServiceException("技能名称已被占用");
            }
            if (!"pending".equalsIgnoreCase(StrUtil.blankToDefault(existed.getStatus(), ""))) {
                throw new ServiceException("该技能英文名已完成创建");
            }
            existed.setDisplayName(disp);
            if (description != null) {
                existed.setDescription(description.trim());
            }
            if (tags != null) {
                existed.setTags(StrUtil.blankToDefault(tags, ""));
            }
            if (isPublic != null) {
                existed.setIsPublic(Boolean.TRUE.equals(isPublic) ? 1 : 0);
            }
            existed.setUpdateBy(username);
            existed.setUpdateTime(now);
            updateById(existed);
            return existed.getId();
        }
        AiSkill deleted = findDeletedByName(name);
        if (deleted != null) {
            if (!username.equals(deleted.getCreateBy())) {
                throw new ServiceException("技能名称已被占用");
            }
            return recoverWorkspaceDraftRow(deleted, disp, description, tags, isPublic, username, now);
        }
        AiSkill entity = new AiSkill();
        entity.setName(name);
        entity.setDisplayName(disp);
        entity.setDescription(description != null ? description.trim() : "");
        entity.setTags(StrUtil.blankToDefault(tags, ""));
        entity.setIconUrl(null);
        entity.setIsPublic(Boolean.TRUE.equals(isPublic) ? 1 : 0);
        entity.setStatus("pending");
        entity.setUsageCount(0L);
        entity.setProductCount(0L);
        entity.setCreateBy(username);
        entity.setCreateTime(now);
        entity.setUpdateBy(username);
        entity.setUpdateTime(now);
        save(entity);
        return entity.getId();
    }

    @Override
    public Long findWorkspaceDraftSkillId(String nameRaw, String username) {
        if (StringUtils.isEmpty(username)) {
            return null;
        }
        try {
            String name = sanitizeName(nameRaw);
            AiSkill row = lambdaQuery().eq(AiSkill::getName, name).eq(AiSkill::getCreateBy, username)
                    .eq(AiSkill::getStatus, "pending").last("LIMIT 1").one();
            return row != null ? row.getId() : null;
        } catch (ServiceException ignored) {
            return null;
        }
    }

    private boolean isNameTakenByActiveRow(String name) {
        return lambdaQuery().eq(AiSkill::getName, name).count() > 0;
    }

    private AiSkill findDeletedByName(String name) {
        AiSkill row = baseMapper.selectByNameIncludeDeleted(name);
        if (row == null || "0".equals(StrUtil.blankToDefault(row.getDelFlag(), "0"))) {
            return null;
        }
        return row;
    }

    private Long recoverWorkspaceDraftRow(AiSkill deleted, String displayName, String description, String tags,
            Boolean isPublic, String username, Date now) {
        deleted.setDisplayName(displayName);
        deleted.setDescription(description != null ? description.trim() : "");
        deleted.setTags(StrUtil.blankToDefault(tags, ""));
        deleted.setIsPublic(Boolean.TRUE.equals(isPublic) ? 1 : 0);
        deleted.setUpdateBy(username);
        deleted.setUpdateTime(now);
        if (baseMapper.recoverAsWorkspaceDraft(deleted) <= 0) {
            throw new ServiceException("恢复技能草稿失败");
        }
        deleted.setDelFlag("0");
        deleted.setStatus("pending");
        return deleted.getId();
    }

    private Long recoverAndFinalizeDraft(AiSkill deleted, SkillSaveRequest request, String username) {
        String name = sanitizeName(request.getName());
        Date now = new Date();
        recoverWorkspaceDraftRow(deleted, request.getDisplayName().trim(), request.getDescription().trim(),
                request.getTags(), request.getIsPublic(), username, now);
        SkillSaveRequest finalizeReq = new SkillSaveRequest();
        finalizeReq.setName(name);
        finalizeReq.setDisplayName(request.getDisplayName());
        finalizeReq.setDescription(request.getDescription());
        finalizeReq.setIconUrl(request.getIconUrl());
        finalizeReq.setTags(request.getTags());
        finalizeReq.setIsPublic(request.getIsPublic());
        finalizeReq.setSkillType(request.getSkillType());
        finalizeReq.setModelId(request.getModelId());
        finalizeReq.setFiles(request.getFiles());
        return finalizeDraftSkill(deleted.getId(), finalizeReq, username);
    }

    private Long finalizeDraftSkill(Long draftSkillId, SkillSaveRequest request, String username) {
        AiSkill skill = getById(draftSkillId);
        if (skill == null) {
            throw new ServiceException("草稿不存在");
        }
        if (!username.equals(skill.getCreateBy())) {
            throw new ServiceException("无权完成该草稿");
        }
        if (!"pending".equalsIgnoreCase(StrUtil.blankToDefault(skill.getStatus(), ""))) {
            throw new ServiceException("仅能完成草稿状态的技能创建");
        }
        validateRequest(request);
        String name = sanitizeName(request.getName());
        if (!name.equals(skill.getName())) {
            throw new ServiceException("英文名与草稿不一致，请勿在本次流程中改名");
        }
        skill.setDisplayName(request.getDisplayName().trim());
        skill.setDescription(request.getDescription().trim());
        skill.setIconUrl(StrUtil.blankToDefault(request.getIconUrl(), null));
        skill.setTags(StrUtil.blankToDefault(request.getTags(), ""));
        skill.setIsPublic(Boolean.TRUE.equals(request.getIsPublic()) ? 1 : 0);
        skill.setSkillType(normalizeSkillType(request.getSkillType()));
        skill.setModelId(request.getModelId());
        Date now = new Date();
        skill.setUpdateBy(username);
        skill.setUpdateTime(now);
        try {
            skillWorkspaceService.replaceAllWorkspaceFiles(name, skillSaveFilesToPayloads(request.getFiles()), true,
                    username);
        } catch (IOException e) {
            throw new ServiceException("同步技能工作区失败: " + e.getMessage());
        }
        skill.setStatus(isReadyForActiveStatus(request) ? "active" : "pending");
        updateById(skill);
        if ("active".equals(skill.getStatus())) {
            ensureOwnedInstanceForChat(skill.getId(), username, name, request);
        }
        return skill.getId();
    }

    /** 技能型需有 SKILL.md；工具型无工作区，创建完成即 active */
    private boolean isReadyForActiveStatus(SkillSaveRequest request) {
        if (request == null) {
            return false;
        }
        if (hasSkillMd(request.getFiles())) {
            return true;
        }
        return "tool".equalsIgnoreCase(normalizeSkillType(request.getSkillType()));
    }

    private void validateRequest(SkillSaveRequest request) {
        if (request == null || StringUtils.isEmpty(request.getName()) || StringUtils.isEmpty(request.getDisplayName())
                || StringUtils.isEmpty(request.getDescription())) {
            throw new ServiceException("请填写技能名称、展示名称与描述");
        }
    }

    private String sanitizeName(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase()
                .replaceAll("[^a-z0-9_-]", "-")
                .replaceAll("-+", "-");
        s = s.replaceAll("^[_-]|[_-]$", "");
        if (StringUtils.isEmpty(s) || !NAME_PATTERN.matcher(s).matches()) {
            throw new ServiceException("技能名称仅支持小写字母、数字、连字符与下划线");
        }
        return s;
    }

    private static List<SkillFilePayload> skillSaveFilesToPayloads(List<SkillSaveRequest.SkillFileItem> files) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }
        List<SkillFilePayload> out = new ArrayList<>();
        for (SkillSaveRequest.SkillFileItem item : files) {
            if (item == null || StringUtils.isEmpty(item.getPath())) {
                continue;
            }
            String path = normalizePath(item.getPath());
            if (path.contains("..") || !path.startsWith("/")) {
                throw new ServiceException("非法文件路径: " + item.getPath());
            }
            /* null：保留工作区该路径已有内容（zip/二进制等）；非 null：按 UTF-8 写入（含空串表示清空） */
            out.add(new SkillFilePayload(path, item.getContent()));
        }
        return out;
    }

    private static String normalizePath(String path) {
        String p = path.trim().replace('\\', '/');
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return p;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SkillPublishInfoResponse openExternalPublish(Long id, String username, boolean isAdmin) {
        AiSkill skill = requireSkillForPublishManage(id, username, isAdmin);
        assertActiveForExternalPublish(skill);
        if (StrUtil.isBlank(skill.getPublishKey())) {
            skill.setPublishKey(IdUtil.fastSimpleUUID());
        }
        skill.setPublishStatus(PUBLISH_STATUS_OPEN);
        skill.setPublishUrl(buildPagePath(skill.getPublishKey()));
        skill.setUpdateBy(username);
        skill.setUpdateTime(new Date());
        updateById(skill);
        return toPublishInfo(skill);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SkillPublishInfoResponse closeExternalPublish(Long id, String username, boolean isAdmin) {
        AiSkill skill = requireSkillForPublishManage(id, username, isAdmin);
        skill.setPublishStatus(PUBLISH_STATUS_CLOSE);
        skill.setPublishUrl(null);
        skill.setUpdateBy(username);
        skill.setUpdateTime(new Date());
        updateById(skill);
        return toPublishInfo(skill);
    }

    @Override
    public SkillPublishInfoResponse getPublishInfo(Long id, String username, boolean isAdmin) {
        AiSkill skill = requireSkillForPublishManage(id, username, isAdmin);
        return toPublishInfo(skill);
    }

    @Override
    public SkillPublicDetailResponse getPublicDetailByPublishKey(String publishKey) {
        AiSkill skill = requirePublishedSkillByKey(publishKey);
        SkillPublicDetailResponse vo = new SkillPublicDetailResponse();
        vo.setSkillName(skill.getName());
        vo.setDisplayName(skill.getDisplayName());
        vo.setDescription(skill.getDescription());
        vo.setTags(skill.getTags());
        try {
            String preview = skillWorkspaceService.readSkillMdContent(skill.getName(), 65536);
            if (StrUtil.isNotBlank(preview)) {
                vo.setSkillMdPreview(preview.trim());
            }
        } catch (IOException e) {
            log.debug("publish detail skill md preview name={}: {}", skill.getName(), e.toString());
        }
        vo.setPublishedAt(skill.getUpdateTime());
        vo.setPagePath(buildPagePath(skill.getPublishKey()));
        vo.setDetailPath(buildDetailPath(skill.getPublishKey()));
        vo.setApiBasePath(API_BASE_PATH);
        vo.setLoginPath("/ai/getToken");
        vo.setUploadPath("/common/upload");
        vo.setChatSessionPath(API_BASE_PATH + "/session");
        vo.setChatMessagePath(API_BASE_PATH + "/message");
        vo.setChatSendPath(API_BASE_PATH + "/send");
        return vo;
    }

    @Override
    public SkillDetailResponse getDetailForPublishedPage(Long skillId) {
        AiSkill skill = requirePublishedSkill(skillId);
        SkillDetailResponse vo = new SkillDetailResponse();
        BeanUtils.copyProperties(skill, vo);
        vo.setFiles(null);
        vo.setEditable(false);
        return vo;
    }

    @Override
    public AiSkill requirePublishedSkill(Long skillId) {
        if (skillId == null) {
            throw notFound();
        }
        AiSkill skill = getById(skillId);
        if (skill == null || !isPublishedOpen(skill)) {
            throw notFound();
        }
        return skill;
    }

    @Override
    public AiSkill requirePublishedSkillByKey(String publishKey) {
        if (StrUtil.isBlank(publishKey)) {
            throw notFound();
        }
        AiSkill skill = lambdaQuery()
                .eq(AiSkill::getPublishKey, publishKey.trim())
                .last("LIMIT 1")
                .one();
        if (skill == null || !isPublishedOpen(skill)) {
            throw notFound();
        }
        return skill;
    }

    @Override
    public List<PublicSkillListItemResponse> listPublishedSkills() {
        List<AiSkill> skills = lambdaQuery()
                .eq(AiSkill::getPublishStatus, PUBLISH_STATUS_OPEN)
                .isNotNull(AiSkill::getPublishKey)
                .orderByAsc(AiSkill::getDisplayName)
                .list();
        List<PublicSkillListItemResponse> out = new ArrayList<>();
        for (AiSkill skill : skills) {
            if (skill == null || StrUtil.isBlank(skill.getPublishKey())) {
                continue;
            }
            PublicSkillListItemResponse item = new PublicSkillListItemResponse();
            item.setPublishKey(skill.getPublishKey());
            item.setSkillId(skill.getId());
            item.setDisplayName(skill.getDisplayName());
            item.setName(skill.getName());
            item.setDescription(skill.getDescription());
            item.setIconUrl(skill.getIconUrl());
            out.add(item);
        }
        return out;
    }

    private AiSkill requireSkillForPublishManage(Long id, String username, boolean isAdmin) {
        AiSkill skill = getById(id);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if (!isAdmin && !canManagePublish(skill, username)) {
            throw new ServiceException("无权操作");
        }
        return skill;
    }

    /**
     * 对外发布：技能须已激活。激活时已校验过 SKILL.md，此处不再重复读盘（避免公开技能/大小写等导致误拦）。
     */
    private void assertActiveForExternalPublish(AiSkill skill) {
        if (!"active".equals(skill.getStatus())) {
            throw new ServiceException("请先完善技能并激活后再对外发布");
        }
    }

    private static boolean isPublishedOpen(AiSkill skill) {
        return skill != null && PUBLISH_STATUS_OPEN.equals(skill.getPublishStatus())
                && StrUtil.isNotBlank(skill.getPublishKey());
    }

    private static ServiceException notFound() {
        return new ServiceException("无法访问", HttpStatus.NOT_FOUND);
    }

    private static String buildPagePath(String publishKey) {
        return "/publish/skill/" + publishKey;
    }

    static String buildDetailPath(String publishKey) {
        return buildPagePath(publishKey) + "/detail";
    }

    private SkillPublishInfoResponse toPublishInfo(AiSkill skill) {
        SkillPublishInfoResponse vo = new SkillPublishInfoResponse();
        vo.setSkillId(skill.getId());
        vo.setPublishKey(skill.getPublishKey());
        vo.setPublishStatus(StrUtil.blankToDefault(skill.getPublishStatus(), PUBLISH_STATUS_CLOSE));
        if (StrUtil.isNotBlank(skill.getPublishKey())) {
            vo.setDetailPath(buildDetailPath(skill.getPublishKey()));
            vo.setPagePath(buildPagePath(skill.getPublishKey()));
            vo.setApiBasePath(API_BASE_PATH);
        }
        if (PUBLISH_STATUS_OPEN.equals(skill.getPublishStatus())) {
            vo.setPublishedAt(skill.getUpdateTime());
        }
        return vo;
    }
}
