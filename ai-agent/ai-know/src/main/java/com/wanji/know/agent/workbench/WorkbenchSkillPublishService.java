package com.wanji.know.agent.workbench;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.common.core.domain.entity.SysDept;
import com.wanji.common.core.domain.entity.SysRole;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillFile;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.domain.AiWorkbenchSkillPublishLog;
import com.wanji.know.domain.AiWorkbenchSkillPublishRequest;
import com.wanji.know.dto.workbench.WorkbenchFileContent;
import com.wanji.know.dto.workbench.WorkbenchFileData;
import com.wanji.know.dto.workbench.WorkbenchFileManifestEntry;
import com.wanji.know.dto.workbench.WorkbenchPublishLogView;
import com.wanji.know.dto.workbench.WorkbenchPublishRequestView;
import com.wanji.know.dto.workbench.WorkbenchPublishReviewerView;
import com.wanji.know.dto.workbench.WorkbenchPublishStatusView;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import com.wanji.know.mapper.AiWorkbenchSkillPublishLogMapper;
import com.wanji.know.mapper.AiWorkbenchSkillPublishRequestMapper;
import com.wanji.system.mapper.SysDeptMapper;
import com.wanji.system.mapper.SysRoleMapper;
import com.wanji.system.mapper.SysUserMapper;
import com.wanji.system.mapper.SysUserRoleMapper;
import com.wanji.system.service.ISysConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工作台技能公开申请、审核与生命周期服务。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchSkillPublishService {

    private static final String VISIBILITY_PUBLIC = "PUBLIC";

    private static final String VISIBILITY_PRIVATE = "PRIVATE";

    private static final String PUBLISH_NONE = "NONE";

    private static final String PUBLISH_PENDING = "PENDING";

    private static final String PUBLISH_APPROVED = "APPROVED";

    private static final String PUBLISH_REJECTED = "REJECTED";

    private static final String PUBLISH_OFFLINE = "OFFLINE";

    private static final String REQUEST_PENDING = "PENDING";

    private static final String REQUEST_APPROVED = "APPROVED";

    private static final String REQUEST_REJECTED = "REJECTED";

    private static final String REQUEST_CANCELLED = "CANCELLED";

    private static final String REQUEST_OFFLINE = "OFFLINE";

    private static final String REVIEW_MODE_REVIEW = "REVIEW";

    private static final String REVIEW_MODE_EXEMPT = "EXEMPT";

    private static final String REVIEW_PERMISSION = "know:workbench:skill:publish:review";

    private static final String REVIEW_ROLE_CONFIG_KEY = "know.workbench.skill.publish.review_role_keys";

    private static final String DEFAULT_SCOPE_CONFIG_KEY = "know.workbench.skill.publish.default_scope";

    private static final String ROLE_SCOPE_CONFIG_KEY = "know.workbench.skill.publish.role_scope";

    private static final String REVIEW_MODE_CONFIG_KEY = "know.workbench.skill.publish.mode";

    private final AiWorkbenchSkillMapper skillMapper;

    private final AiWorkbenchSkillFileMapper fileMapper;

    private final AiWorkbenchSkillInstanceMapper instanceMapper;

    private final AiWorkbenchSkillPublishRequestMapper requestMapper;

    private final AiWorkbenchSkillPublishLogMapper logMapper;

    private final WorkbenchSkillService skillService;

    private final WorkbenchAdminGuard adminGuard;

    private final WorkbenchProperties properties;

    private final ISysConfigService sysConfigService;

    private final SysUserMapper sysUserMapper;

    private final SysDeptMapper sysDeptMapper;

    private final SysRoleMapper sysRoleMapper;

    private final SysUserRoleMapper sysUserRoleMapper;

    private final ObjectMapper objectMapper;

    /**
     * 当前用户是否具备审核资格。
     */
    public boolean canReview(String userKey) {
        return adminGuard.isSuperAdmin(userKey) || isReviewAdmin(userKey);
    }

    /**
     * 审核人候选（按当前登录人部门解析）。
     */
    public List<WorkbenchPublishReviewerView> reviewers(String userKey) {
        return reviewersFor(userKey, currentDeptId());
    }

    private List<WorkbenchPublishReviewerView> reviewersFor(String applicantUserKey, Long applicantDeptId) {
        List<WorkbenchPublishReviewerView> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String scope = configValue(DEFAULT_SCOPE_CONFIG_KEY,
            properties.getSkill().getPublishReviewDefaultScope(), "dept");
        List<SysUser> globalReviewers = globalReviewUsers();

        if (!"global".equalsIgnoreCase(scope)) {
            addDeptCandidates(out, seen, applicantUserKey, applicantDeptId, applicantDeptId, "DEPT_REVIEWER");
            addReviewUsersForDept(out, seen, applicantUserKey, applicantDeptId,
                globalReviewers, applicantDeptId, "GLOBAL_REVIEWER");
            if (properties.getSkill().isPublishReviewAllowParentDept()) {
                Long parentId = parentDeptId(applicantDeptId);
                int depth = 0;
                while (parentId != null && depth < 3) {
                    addDeptCandidates(out, seen, applicantUserKey, applicantDeptId, parentId, "PARENT_DEPT_REVIEWER");
                    addReviewUsersForDept(out, seen, applicantUserKey, applicantDeptId,
                        globalReviewers, parentId, "PARENT_DEPT_REVIEWER");
                    parentId = parentDeptId(parentId);
                    depth++;
                }
            }
        }

        addReviewUsersForDept(out, seen, applicantUserKey, applicantDeptId,
            globalReviewers, null, "GLOBAL_REVIEWER");
        addSuperAdminCandidate(out, seen, applicantUserKey, applicantDeptId);

        for (int i = 0; i < out.size(); i++) {
            out.get(i).setDefaultReviewer(i == 0);
        }
        return out;
    }

    private void addDeptCandidates(List<WorkbenchPublishReviewerView> out, Set<String> seen,
            String applicantUserKey, Long applicantDeptId, Long deptId, String source) {
        if (deptId == null) {
            return;
        }
        List<SysUser> leaders = sysUserMapper.selectDeptLeadersByDeptId(deptId);
        if (leaders == null) {
            return;
        }
        String deptName = deptName(deptId);
        for (SysUser user : leaders) {
            SysUser full = sysUserMapper.selectUserByUserName(user.getUserName());
            if (!hasReviewRole(full)) {
                continue;
            }
            addCandidate(out, seen, applicantUserKey, applicantDeptId, full, deptId, deptName, source);
        }
    }

    private void addReviewUsersForDept(List<WorkbenchPublishReviewerView> out, Set<String> seen,
            String applicantUserKey, Long applicantDeptId, List<SysUser> users, Long deptId, String source) {
        for (SysUser user : users) {
            if (deptId != null && !Objects.equals(user.getDeptId(), deptId)) {
                continue;
            }
            Long userDeptId = user.getDeptId();
            addCandidate(out, seen, applicantUserKey, applicantDeptId, user,
                userDeptId, deptName(userDeptId), source);
        }
    }

    private List<SysUser> globalReviewUsers() {
        Set<String> roleKeys = reviewRoleKeys();
        if (roleKeys.isEmpty()) {
            return List.of();
        }
        List<SysRole> roles = sysRoleMapper.selectRoleAll();
        if (roles == null || roles.isEmpty()) {
            return List.of();
        }
        List<Long> roleIds = roles.stream()
            .filter(role -> role != null && "0".equals(role.getStatus())
                && roleKeys.contains(role.getRoleKey()))
            .map(SysRole::getRoleId)
            .filter(Objects::nonNull)
            .toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        List<Long> userIds = sysUserRoleMapper.selectUserIdsByRoleIds(roleIds);
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        List<SysUser> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Long userId : new LinkedHashSet<>(userIds)) {
            SysUser user = sysUserMapper.selectUserById(userId);
            if (isActiveUser(user) && user.getUserName() != null && seen.add(user.getUserName())) {
                out.add(user);
            }
        }
        out.sort(Comparator.comparing(SysUser::getUserId));
        return out;
    }

    private void addSuperAdminCandidate(List<WorkbenchPublishReviewerView> out, Set<String> seen,
            String applicantUserKey, Long applicantDeptId) {
        SysUser user = sysUserMapper.selectUserById(1L);
        if (!isActiveUser(user) || applicantUserKey.equals(user.getUserName())) {
            return;
        }
        Long deptId = user.getDeptId();
        addCandidate(out, seen, applicantUserKey, applicantDeptId, user, deptId, deptName(deptId), "SUPER_ADMIN");
    }

    private void addCandidate(List<WorkbenchPublishReviewerView> out, Set<String> seen,
            String applicantUserKey, Long applicantDeptId, SysUser user, Long deptId, String deptName, String source) {
        if (user == null || user.getUserName() == null || user.getUserName().isBlank()
            || applicantUserKey.equals(user.getUserName()) || !seen.add(user.getUserName())) {
            return;
        }
        WorkbenchPublishReviewerView view = new WorkbenchPublishReviewerView();
        view.setUserKey(user.getUserName());
        view.setNickName(user.getNickName() != null ? user.getNickName() : user.getUserName());
        view.setDeptId(deptId);
        view.setDeptName(deptName);
        view.setSameDept(Objects.equals(deptId, applicantDeptId));
        view.setSource(source);
        view.setDefaultReviewer(false);
        out.add(view);
    }

    private String deptName(Long deptId) {
        if (deptId == null) {
            return null;
        }
        SysDept dept = sysDeptMapper.selectDeptById(deptId);
        return dept == null ? null : dept.getDeptName();
    }

    private Long parentDeptId(Long deptId) {
        if (deptId == null) {
            return null;
        }
        SysDept dept = sysDeptMapper.selectDeptById(deptId);
        if (dept == null || dept.getParentId() == null || dept.getParentId() <= 0
            || Objects.equals(dept.getParentId(), deptId)) {
            return null;
        }
        return dept.getParentId();
    }

    /**
     * 申请公开。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long apply(String userKey, Long instanceId, String reason, String reviewerUserKey) {
        AiWorkbenchSkillInstance instance = ownedInstance(instanceId, userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        requireOwnerPrivate(skill, userKey);
        if (pendingRequest(skill.getId()) != null) {
            throw new ServiceException("该技能已有待审核申请");
        }
        if (existsPublicNameExcept(skill.getName(), skill.getId())) {
            throw new ServiceException("与公开技能同名，请先重命名");
        }
        List<WorkbenchPublishReviewerView> candidates = reviewersFor(userKey, currentDeptId());
        WorkbenchPublishReviewerView chosen;
        if (reviewerUserKey != null && !reviewerUserKey.isBlank()) {
            chosen = candidates.stream()
                .filter(candidate -> reviewerUserKey.equals(candidate.getUserKey()))
                .findFirst()
                .orElseThrow(() -> new ServiceException("指定的审核人不在候选范围内"));
        } else {
            chosen = candidates.isEmpty() ? null : candidates.get(0);
        }
        if (chosen == null) {
            throw new ServiceException("没有可指定的非本人审核管理员，请联系超级管理员");
        }
        if (userKey.equals(chosen.getUserKey())) {
            throw new ServiceException("不能指定本人为审核人");
        }

        Snapshot snapshot = snapshot(skill.getId());
        Date now = new Date();
        AiWorkbenchSkillPublishRequest request = new AiWorkbenchSkillPublishRequest();
        request.setSkillId(skill.getId());
        request.setSkillName(skill.getName());
        request.setApplicantUserKey(userKey);
        request.setApplicantDeptId(currentDeptId());
        request.setStatus(REQUEST_PENDING);
        request.setReviewMode(REVIEW_MODE_REVIEW);
        request.setApplyReason(trimToLimit(reason, 1024));
        request.setAssignedReviewerUserKey(chosen.getUserKey());
        request.setAssignedReviewerDeptId(chosen.getDeptId());
        request.setAssignedTime(now);
        request.setSkillVersion(skill.getVersion());
        request.setContentHash(snapshot.hash());
        request.setContentManifest(snapshot.manifestJson());
        request.setCreateTime(now);
        request.setUpdateTime(now);
        requestMapper.insert(request);

        skill.setPublishStatus(PUBLISH_PENDING);
        skill.setUpdateBy(userKey);
        skill.setUpdateTime(now);
        skillMapper.updateById(skill);
        writeLog(request.getId(), skill, "APPLY", userKey, null, null, request.getApplyReason(), null);
        return request.getId();
    }

    /**
     * 撤回待审核申请。
     */
    @Transactional(rollbackFor = Exception.class)
    public void cancel(String userKey, Long instanceId) {
        AiWorkbenchSkillInstance instance = ownedInstance(instanceId, userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        requireOwnerPrivate(skill, userKey);
        AiWorkbenchSkillPublishRequest request = pendingRequest(skill.getId());
        if (request == null) {
            throw new ServiceException("没有待审核的申请");
        }
        Date now = new Date();
        request.setStatus(REQUEST_CANCELLED);
        request.setUpdateTime(now);
        requestMapper.updateById(request);
        skill.setPublishStatus(PUBLISH_NONE);
        skill.setUpdateBy(userKey);
        skill.setUpdateTime(now);
        skillMapper.updateById(skill);
        writeLog(request.getId(), skill, "CANCEL", userKey, null, null, null, null);
    }

    /**
     * 申请人查询本人技能的状态与历史。
     */
    public WorkbenchPublishStatusView status(String userKey, Long instanceId) {
        AiWorkbenchSkillInstance instance = ownedInstance(instanceId, userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if (!userKey.equals(skill.getOwnerUserKey()) && !adminGuard.isSuperAdmin(userKey)) {
            throw new ServiceException("技能不存在");
        }
        List<AiWorkbenchSkillPublishRequest> history = requestMapper.selectList(
            new LambdaQueryWrapper<AiWorkbenchSkillPublishRequest>()
                .eq(AiWorkbenchSkillPublishRequest::getSkillId, skill.getId())
                .orderByDesc(AiWorkbenchSkillPublishRequest::getCreateTime));
        WorkbenchPublishStatusView view = new WorkbenchPublishStatusView();
        view.setSkillId(skill.getId());
        view.setSkillName(skill.getName());
        view.setVisibility(skill.getVisibility());
        view.setPublishStatus(skill.getPublishStatus());
        view.setHistory(history.stream().map(request -> toView(request, userKey)).toList());
        view.setLatestRequest(view.getHistory().isEmpty() ? null : view.getHistory().get(0));
        return view;
    }

    /**
     * 审核侧队列。
     */
    public IPage<WorkbenchPublishRequestView> adminList(String userKey, String status, boolean reviewerMe,
            Long deptId, String keyword, long pageNum, long pageSize) {
        boolean superAdmin = adminGuard.isSuperAdmin(userKey);
        if (!superAdmin && !isReviewAdmin(userKey)) {
            throw new ServiceException("无审核权限");
        }
        LambdaQueryWrapper<AiWorkbenchSkillPublishRequest> query =
            new LambdaQueryWrapper<AiWorkbenchSkillPublishRequest>();
        if (!superAdmin) {
            String mode = reviewMode();
            Long currentDept = currentDeptId();
            boolean globalAll = "dept-pool".equalsIgnoreCase(mode)
                && isGlobalReviewer(userKey) && "all".equalsIgnoreCase(roleScope());
            if (!globalAll) {
                query.and(wrapper -> {
                    wrapper.eq(AiWorkbenchSkillPublishRequest::getAssignedReviewerUserKey, userKey);
                    if ("dept-pool".equalsIgnoreCase(mode) && currentDept != null) {
                        wrapper.or().eq(AiWorkbenchSkillPublishRequest::getApplicantDeptId, currentDept);
                    }
                });
            }
        }
        if (status != null && !status.isBlank()) {
            query.eq(AiWorkbenchSkillPublishRequest::getStatus, status);
        }
        if (reviewerMe) {
            query.eq(AiWorkbenchSkillPublishRequest::getAssignedReviewerUserKey, userKey);
        }
        if (deptId != null) {
            query.eq(AiWorkbenchSkillPublishRequest::getApplicantDeptId, deptId);
        }
        if (keyword != null && !keyword.isBlank()) {
            query.like(AiWorkbenchSkillPublishRequest::getSkillName, keyword.trim());
        }
        query.orderByDesc(AiWorkbenchSkillPublishRequest::getCreateTime);
        Page<AiWorkbenchSkillPublishRequest> page = new Page<>(Math.max(1, pageNum), Math.max(1, pageSize));
        return requestMapper.selectPage(page, query).convert(request -> toView(request, userKey));
    }

    /**
     * 审核侧详情。
     */
    public WorkbenchPublishRequestView adminDetail(String userKey, Long requestId) {
        AiWorkbenchSkillPublishRequest request = requestMapper.selectById(requestId);
        if (request == null || !canViewRequest(request, userKey)) {
            throw new ServiceException("申请不存在");
        }
        return toView(request, userKey);
    }

    /**
     * 申请操作日志。
     */
    public List<WorkbenchPublishLogView> logs(String userKey, Long requestId) {
        AiWorkbenchSkillPublishRequest request = requestMapper.selectById(requestId);
        if (request == null || !canViewRequest(request, userKey)) {
            throw new ServiceException("申请不存在");
        }
        return logMapper.selectList(new LambdaQueryWrapper<AiWorkbenchSkillPublishLog>()
                .eq(AiWorkbenchSkillPublishLog::getRequestId, requestId)
                .orderByAsc(AiWorkbenchSkillPublishLog::getCreateTime))
            .stream()
            .map(log -> {
                WorkbenchPublishLogView view = new WorkbenchPublishLogView();
                view.setId(log.getId());
                view.setRequestId(log.getRequestId());
                view.setSkillId(log.getSkillId());
                view.setSkillName(log.getSkillName());
                view.setAction(log.getAction());
                view.setOperatorUserKey(log.getOperatorUserKey());
                view.setFromReviewerUserKey(log.getFromReviewerUserKey());
                view.setToReviewerUserKey(log.getToReviewerUserKey());
                view.setReason(log.getReason());
                view.setDetail(log.getDetail());
                view.setCreateTime(log.getCreateTime());
                return view;
            })
            .toList();
    }

    /**
     * 审核侧读取申请对应技能的单个文本文件。
     */
    public WorkbenchFileContent requestFileContent(String userKey, Long requestId, String path) {
        AiWorkbenchSkillPublishRequest request = requestMapper.selectById(requestId);
        if (request == null || !canViewRequest(request, userKey)) {
            throw new ServiceException("申请不存在");
        }
        if (!adminGuard.isSuperAdmin(userKey) && !REQUEST_PENDING.equals(request.getStatus())) {
            throw new ServiceException("申请已处理，不能读取文件");
        }
        return skillService.fileContent(request.getSkillId(), path);
    }

    public WorkbenchFileData requestFileDownload(String userKey, Long requestId, String path) {
        AiWorkbenchSkillPublishRequest request = requestMapper.selectById(requestId);
        if (request == null || !canViewRequest(request, userKey)) {
            throw new ServiceException("申请不存在");
        }
        if (!adminGuard.isSuperAdmin(userKey) && !REQUEST_PENDING.equals(request.getStatus())) {
            throw new ServiceException("申请已处理，不能读取文件");
        }
        return skillService.fileData(request.getSkillId(), path);
    }

    /**
     * 通过 / 驳回。
     */
    @Transactional(rollbackFor = Exception.class)
    public void review(String userKey, Long requestId, String action, String comment, String checklistJson) {
        AiWorkbenchSkillPublishRequest request = requestMapper.selectById(requestId);
        if (request == null) {
            throw new ServiceException("申请不存在");
        }
        if (!REQUEST_PENDING.equals(request.getStatus())) {
            throw new ServiceException("申请已处理");
        }
        if (userKey.equals(request.getApplicantUserKey())) {
            throw new ServiceException("禁止审核本人申请");
        }
        if (!canReviewRequest(request, userKey)) {
            throw new ServiceException("无权限审核该申请");
        }
        AiWorkbenchSkill skill = skillMapper.selectById(request.getSkillId());
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        Snapshot current = snapshot(skill.getId());
        if (!Objects.equals(request.getContentHash(), current.hash())
            || !manifestPathsMatch(request.getContentManifest(), current.manifest())) {
            throw new ServiceException("审核对象内容已变化，请驳回并要求重新申请");
        }

        String normalized = action == null ? "" : action.trim().toUpperCase();
        if (!"APPROVE".equals(normalized) && !"REJECT".equals(normalized)) {
            throw new ServiceException("审核动作只能为 APPROVE 或 REJECT");
        }
        String reviewComment = trimToLimit(comment, 1024);
        if ("REJECT".equals(normalized) && (reviewComment == null || reviewComment.isBlank())) {
            throw new ServiceException("驳回时必须填写原因");
        }

        Date now = new Date();
        Long reviewerDeptId = currentDeptId();
        if ("APPROVE".equals(normalized)) {
            if (existsPublicNameExcept(skill.getName(), skill.getId())) {
                throw new ServiceException("公开命名空间中已存在同名技能");
            }
            resolveConflicts(skill, userKey, now);

            skill.setVisibility(VISIBILITY_PUBLIC);
            skill.setPublishStatus(PUBLISH_APPROVED);
            skill.setPublishedAt(now);
            skill.setPublishedBy(userKey);
            skill.setUpdateBy(userKey);
            skill.setUpdateTime(now);
            skillMapper.updateById(skill);

            request.setStatus(REQUEST_APPROVED);
            request.setReviewMode(REVIEW_MODE_REVIEW);
            request.setReviewerUserKey(userKey);
            request.setReviewerDeptId(reviewerDeptId);
            request.setReviewTime(now);
            request.setReviewComment(reviewComment);
            request.setUpdateTime(now);
            requestMapper.updateById(request);
            writeLog(requestId, skill, "PASS", userKey, null, null, reviewComment, checklistJson);
        } else {
            request.setStatus(REQUEST_REJECTED);
            request.setReviewMode(REVIEW_MODE_REVIEW);
            request.setReviewerUserKey(userKey);
            request.setReviewerDeptId(reviewerDeptId);
            request.setReviewTime(now);
            request.setReviewComment(reviewComment);
            request.setUpdateTime(now);
            requestMapper.updateById(request);

            skill.setPublishStatus(PUBLISH_REJECTED);
            skill.setUpdateBy(userKey);
            skill.setUpdateTime(now);
            skillMapper.updateById(skill);
            writeLog(requestId, skill, "REJECT", userKey, null, null, reviewComment, checklistJson);
        }
    }

    /**
     * 超级管理员改派审核人。
     */
    @Transactional(rollbackFor = Exception.class)
    public void reassign(String userKey, Long requestId, String reviewerUserKey, String reason) {
        if (!adminGuard.isSuperAdmin(userKey)) {
            throw new ServiceException("仅超级管理员可改派审核人");
        }
        if (reviewerUserKey == null || reviewerUserKey.isBlank()) {
            throw new ServiceException("请选择新的审核人");
        }
        if (reason == null || reason.isBlank()) {
            throw new ServiceException("请填写改派原因");
        }
        AiWorkbenchSkillPublishRequest request = requestMapper.selectById(requestId);
        if (request == null) {
            throw new ServiceException("申请不存在");
        }
        if (!REQUEST_PENDING.equals(request.getStatus())) {
            throw new ServiceException("申请已处理");
        }
        if (reviewerUserKey.equals(request.getApplicantUserKey())) {
            throw new ServiceException("不能指定申请人为审核人");
        }
        List<WorkbenchPublishReviewerView> candidates =
            reviewersFor(request.getApplicantUserKey(), request.getApplicantDeptId());
        WorkbenchPublishReviewerView chosen = candidates.stream()
            .filter(candidate -> reviewerUserKey.equals(candidate.getUserKey()))
            .findFirst()
            .orElseThrow(() -> new ServiceException("指定的审核人不在候选范围内"));

        String from = request.getAssignedReviewerUserKey();
        Date now = new Date();
        request.setAssignedReviewerUserKey(chosen.getUserKey());
        request.setAssignedReviewerDeptId(chosen.getDeptId());
        request.setAssignedTime(now);
        request.setUpdateTime(now);
        requestMapper.updateById(request);

        AiWorkbenchSkill skill = skillMapper.selectById(request.getSkillId());
        writeLog(requestId, skill, "REASSIGN", userKey, from, chosen.getUserKey(), reason, null);
    }

    /**
     * 超级管理员免审公开本人私有技能。
     */
    @Transactional(rollbackFor = Exception.class)
    public void exemptPublish(String userKey, Long skillId, String reason) {
        if (!adminGuard.isSuperAdmin(userKey)) {
            throw new ServiceException("仅超级管理员可免审公开");
        }
        if (!properties.getSkill().isSuperAdminExemptPublishEnabled()) {
            throw new ServiceException("免审公开已关闭");
        }
        if (reason == null || reason.isBlank()) {
            throw new ServiceException("请填写公开原因");
        }
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill == null || !VISIBILITY_PRIVATE.equals(skill.getVisibility())
            || !userKey.equals(skill.getOwnerUserKey()) || !"active".equals(skill.getStatus())) {
            throw new ServiceException("只能公开本人的私有技能");
        }
        if (pendingRequest(skill.getId()) != null) {
            throw new ServiceException("该技能已有待审核申请");
        }
        if (existsPublicNameExcept(skill.getName(), skill.getId())) {
            throw new ServiceException("公开命名空间中已存在同名技能");
        }
        Snapshot snapshot = snapshot(skill.getId());
        Date now = new Date();
        resolveConflicts(skill, userKey, now);

        skill.setVisibility(VISIBILITY_PUBLIC);
        skill.setPublishStatus(PUBLISH_APPROVED);
        skill.setPublishedAt(now);
        skill.setPublishedBy(userKey);
        skill.setUpdateBy(userKey);
        skill.setUpdateTime(now);
        skillMapper.updateById(skill);

        AiWorkbenchSkillPublishRequest request = new AiWorkbenchSkillPublishRequest();
        request.setSkillId(skill.getId());
        request.setSkillName(skill.getName());
        request.setApplicantUserKey(userKey);
        request.setApplicantDeptId(currentDeptId());
        request.setStatus(REQUEST_APPROVED);
        request.setReviewMode(REVIEW_MODE_EXEMPT);
        request.setApplyReason(trimToLimit(reason, 1024));
        request.setReviewComment(trimToLimit(reason, 1024));
        request.setReviewTime(now);
        request.setSkillVersion(skill.getVersion());
        request.setContentHash(snapshot.hash());
        request.setContentManifest(snapshot.manifestJson());
        request.setCreateTime(now);
        request.setUpdateTime(now);
        requestMapper.insert(request);

        writeLog(request.getId(), skill, "EXEMPT_PUBLISH", userKey, null, null, reason, null);
    }

    /**
     * 所有者下架本人公开技能。
     */
    @Transactional(rollbackFor = Exception.class)
    public void offline(String userKey, Long instanceId, String reason) {
        AiWorkbenchSkillInstance instance = ownedInstance(instanceId, userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        if (skill == null || !VISIBILITY_PUBLIC.equals(skill.getVisibility())
            || !userKey.equals(skill.getOwnerUserKey())) {
            throw new ServiceException("技能不存在");
        }
        doOffline(userKey, skill, reason);
    }

    /**
     * 超级管理员下架任意公开技能。
     */
    @Transactional(rollbackFor = Exception.class)
    public void adminOffline(String userKey, Long skillId, String reason) {
        if (!adminGuard.isSuperAdmin(userKey)) {
            throw new ServiceException("仅超级管理员可下架任意公开技能");
        }
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill == null || !VISIBILITY_PUBLIC.equals(skill.getVisibility())) {
            throw new ServiceException("技能不存在或不是公开技能");
        }
        doOffline(userKey, skill, reason);
    }

    private void doOffline(String operator, AiWorkbenchSkill skill, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ServiceException("请填写下架原因");
        }
        Date now = new Date();
        if (skill.getOwnerUserKey() == null || skill.getOwnerUserKey().isBlank()) {
            skill.setStatus("disabled");
            skill.setPublishStatus(PUBLISH_OFFLINE);
        } else {
            AiWorkbenchSkill conflict = skillMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkill>()
                .eq(AiWorkbenchSkill::getOwnerUserKey, skill.getOwnerUserKey())
                .eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PRIVATE)
                .eq(AiWorkbenchSkill::getName, skill.getName())
                .ne(AiWorkbenchSkill::getId, skill.getId())
                .last("LIMIT 1"));
            if (conflict != null) {
                throw new ServiceException("存在同名私有技能「" + conflict.getName()
                    + "」（技能ID " + conflict.getId() + "，所有者 " + conflict.getOwnerUserKey()
                    + "），无法下架；请先重命名或删除该私有技能");
            }
            skill.setVisibility(VISIBILITY_PRIVATE);
            skill.setPublishStatus(PUBLISH_OFFLINE);
        }
        skill.setUpdateBy(operator);
        skill.setUpdateTime(now);
        skill.setPublishedBy(operator);
        skillMapper.updateById(skill);

        String owner = skill.getOwnerUserKey() == null ? "" : skill.getOwnerUserKey();
        instanceMapper.update(null, new LambdaUpdateWrapper<AiWorkbenchSkillInstance>()
            .eq(AiWorkbenchSkillInstance::getSkillId, skill.getId())
            .ne(AiWorkbenchSkillInstance::getUserKey, owner)
            .set(AiWorkbenchSkillInstance::getStatus, "removed")
            .set(AiWorkbenchSkillInstance::getUpdateTime, now));

        AiWorkbenchSkillPublishRequest latest = requestMapper.selectOne(
            new LambdaQueryWrapper<AiWorkbenchSkillPublishRequest>()
                .eq(AiWorkbenchSkillPublishRequest::getSkillId, skill.getId())
                .eq(AiWorkbenchSkillPublishRequest::getStatus, REQUEST_APPROVED)
                .orderByDesc(AiWorkbenchSkillPublishRequest::getCreateTime)
                .last("LIMIT 1"));
        if (latest != null) {
            latest.setStatus(REQUEST_OFFLINE);
            latest.setUpdateTime(now);
            requestMapper.updateById(latest);
        }
        writeLog(latest == null ? null : latest.getId(), skill, "OFFLINE", operator, null, null, reason, null);
    }

    /**
     * 私有技能重命名（同步更新 SKILL.md frontmatter）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void rename(String userKey, Long instanceId, String newName) {
        AiWorkbenchSkillInstance instance = ownedInstance(instanceId, userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        requireOwnerPrivate(skill, userKey);
        if (PUBLISH_PENDING.equals(skill.getPublishStatus())) {
            throw new ServiceException("技能正在审核中，不能重命名");
        }
        String normalized = newName == null ? "" : newName.trim().toLowerCase();
        if (!normalized.matches("^[a-z0-9][a-z0-9-]{0,63}$")) {
            throw new ServiceException("技能名不合规：须匹配 ^[a-z0-9][a-z0-9-]{0,63}$");
        }
        if (normalized.equals(skill.getName())) {
            return;
        }
        Long duplicate = skillMapper.selectCount(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getOwnerUserKey, userKey)
            .eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PRIVATE)
            .eq(AiWorkbenchSkill::getName, normalized)
            .ne(AiWorkbenchSkill::getId, skill.getId()));
        if (duplicate != null && duplicate > 0) {
            throw new ServiceException("本人已存在同名私有技能");
        }
        if (existsPublicNameExcept(normalized, skill.getId())) {
            throw new ServiceException("与公开技能同名");
        }

        skill.setName(normalized);
        skill.setUpdateBy(userKey);
        skill.setUpdateTime(new Date());
        skillMapper.updateById(skill);

        AiWorkbenchSkillFile skillMd = fileMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
            .eq(AiWorkbenchSkillFile::getSkillId, skill.getId())
            .eq(AiWorkbenchSkillFile::getFilePath, "/SKILL.md")
            .last("LIMIT 1"));
        if (skillMd != null && skillMd.getFileContent() != null) {
            String content = skillMd.getFileContent().replaceAll("(?m)^name:\\s*.*$", "name: " + normalized);
            skillMd.setFileContent(content);
            fileMapper.updateById(skillMd);
        }
        skillService.refreshMaterialized(skill.getId());
    }

    private void resolveConflicts(AiWorkbenchSkill published, String operator, Date now) {
        List<AiWorkbenchSkill> conflicts = skillMapper.selectList(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getName, published.getName())
            .eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PRIVATE)
            .eq(AiWorkbenchSkill::getStatus, "active")
            .ne(AiWorkbenchSkill::getId, published.getId()));
        for (AiWorkbenchSkill conflict : conflicts) {
            instanceMapper.update(null, new LambdaUpdateWrapper<AiWorkbenchSkillInstance>()
                .eq(AiWorkbenchSkillInstance::getSkillId, conflict.getId())
                .set(AiWorkbenchSkillInstance::getEnabled, 0)
                .set(AiWorkbenchSkillInstance::getUpdateTime, now));
            List<AiWorkbenchSkillPublishRequest> pending = requestMapper.selectList(
                new LambdaQueryWrapper<AiWorkbenchSkillPublishRequest>()
                    .eq(AiWorkbenchSkillPublishRequest::getSkillId, conflict.getId())
                    .eq(AiWorkbenchSkillPublishRequest::getStatus, REQUEST_PENDING));
            for (AiWorkbenchSkillPublishRequest item : pending) {
                item.setStatus(REQUEST_REJECTED);
                item.setReviewComment("同名公开技能已上线，请改名后重新申请");
                item.setReviewerUserKey(operator);
                item.setReviewTime(now);
                item.setUpdateTime(now);
                requestMapper.updateById(item);
                writeLog(item.getId(), conflict, "CONFLICT_REJECT", operator, null, null,
                    "同名公开技能已上线，请改名后重新申请", null);
            }
            conflict.setPublishStatus(PUBLISH_REJECTED);
            conflict.setUpdateTime(now);
            skillMapper.updateById(conflict);
            writeLog(null, conflict, "CONFLICT_REJECT", operator, null, null,
                "同名公开技能已上线，自动停用", null);
        }
    }

    private Snapshot snapshot(Long skillId) {
        List<AiWorkbenchSkillFile> files = fileMapper.selectList(
            new LambdaQueryWrapper<AiWorkbenchSkillFile>()
                .eq(AiWorkbenchSkillFile::getSkillId, skillId)
                .orderByAsc(AiWorkbenchSkillFile::getFilePath));
        List<WorkbenchFileManifestEntry> manifest = new ArrayList<>();
        MessageDigest total;
        try {
            total = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new ServiceException("计算内容哈希失败");
        }
        for (AiWorkbenchSkillFile file : files) {
            String path = file.getFilePath() == null ? "" : file.getFilePath();
            byte[] bytes = file.getFileData() != null
                ? file.getFileData()
                : (file.getFileContent() == null ? new byte[0] : file.getFileContent().getBytes(StandardCharsets.UTF_8));
            String sha = sha256(bytes);
            boolean binary = file.getFileData() != null;
            WorkbenchFileManifestEntry entry = new WorkbenchFileManifestEntry();
            entry.setPath(path);
            entry.setSize((long) bytes.length);
            entry.setSha256(sha);
            entry.setBinary(binary);
            entry.setMime(mimeOf(path, binary));
            manifest.add(entry);
            total.update((path + "\0" + sha).getBytes(StandardCharsets.UTF_8));
        }
        String manifestJson;
        try {
            manifestJson = objectMapper.writeValueAsString(manifest);
        } catch (Exception e) {
            throw new ServiceException("生成文件清单失败");
        }
        return new Snapshot(HexFormat.of().formatHex(total.digest()), manifestJson, manifest);
    }

    private boolean manifestPathsMatch(String storedJson, List<WorkbenchFileManifestEntry> current) {
        if (storedJson == null || storedJson.isBlank()) {
            return false;
        }
        List<WorkbenchFileManifestEntry> stored;
        try {
            stored = objectMapper.readValue(storedJson,
                new TypeReference<List<WorkbenchFileManifestEntry>>() { });
        } catch (Exception e) {
            return false;
        }
        Set<String> storedPaths = stored.stream()
            .map(WorkbenchFileManifestEntry::getPath)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(HashSet::new));
        Set<String> currentPaths = current.stream()
            .map(WorkbenchFileManifestEntry::getPath)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(HashSet::new));
        return storedPaths.equals(currentPaths);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new ServiceException("计算文件哈希失败");
        }
    }

    private static String mimeOf(String path, boolean binary) {
        if (!binary) {
            return "text/plain";
        }
        String lower = path == null ? "" : path.toLowerCase();
        if (lower.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        return "application/octet-stream";
    }

    private WorkbenchPublishRequestView toView(AiWorkbenchSkillPublishRequest request, String userKey) {
        WorkbenchPublishRequestView view = new WorkbenchPublishRequestView();
        view.setId(request.getId());
        view.setSkillId(request.getSkillId());
        view.setSkillName(request.getSkillName());
        view.setApplicantUserKey(request.getApplicantUserKey());
        view.setApplicantDeptId(request.getApplicantDeptId());
        view.setStatus(request.getStatus());
        view.setReviewMode(request.getReviewMode());
        view.setApplyReason(request.getApplyReason());
        view.setAssignedReviewerUserKey(request.getAssignedReviewerUserKey());
        view.setAssignedReviewerDeptId(request.getAssignedReviewerDeptId());
        view.setAssignedTime(request.getAssignedTime());
        view.setReviewComment(request.getReviewComment());
        view.setReviewerUserKey(request.getReviewerUserKey());
        view.setReviewerDeptId(request.getReviewerDeptId());
        view.setReviewTime(request.getReviewTime());
        view.setContentHash(request.getContentHash());
        view.setCreateTime(request.getCreateTime());
        view.setUpdateTime(request.getUpdateTime());
        view.setReviewerUnavailable(request.getAssignedReviewerUserKey() != null
            && !isActiveUser(request.getAssignedReviewerUserKey()));
        view.setCanReview(canReviewRequest(request, userKey));
        try {
            view.setFiles(request.getContentManifest() == null || request.getContentManifest().isBlank()
                ? List.of()
                : objectMapper.readValue(request.getContentManifest(),
                    new TypeReference<List<WorkbenchFileManifestEntry>>() { }));
        } catch (Exception e) {
            view.setFiles(List.of());
        }
        return view;
    }

    private boolean canReviewRequest(AiWorkbenchSkillPublishRequest request, String userKey) {
        if (request == null || !REQUEST_PENDING.equals(request.getStatus())
            || userKey == null || userKey.equals(request.getApplicantUserKey())) {
            return false;
        }
        if (adminGuard.isSuperAdmin(userKey)) {
            return true;
        }
        if (!isReviewAdmin(userKey) || !isActiveUser(userKey)) {
            return false;
        }
        if (userKey.equals(request.getAssignedReviewerUserKey())) {
            return true;
        }
        if ("dept-pool".equalsIgnoreCase(reviewMode())) {
            if (Objects.equals(currentDeptId(), request.getApplicantDeptId())) {
                return true;
            }
            if (isGlobalReviewer(userKey) && "all".equalsIgnoreCase(roleScope())) {
                return true;
            }
        }
        return false;
    }

    private boolean canViewRequest(AiWorkbenchSkillPublishRequest request, String userKey) {
        if (request == null || userKey == null) {
            return false;
        }
        if (adminGuard.isSuperAdmin(userKey)) {
            return true;
        }
        if (userKey.equals(request.getAssignedReviewerUserKey())) {
            return true;
        }
        if ("dept-pool".equalsIgnoreCase(reviewMode()) && isReviewAdmin(userKey)) {
            return Objects.equals(currentDeptId(), request.getApplicantDeptId())
                || (isGlobalReviewer(userKey) && "all".equalsIgnoreCase(roleScope()));
        }
        return false;
    }

    private boolean isReviewAdmin(String userKey) {
        if (adminGuard.isSuperAdmin(userKey)) {
            return true;
        }
        Set<String> roleKeys = reviewRoleKeys();
        if (roleKeys.isEmpty()) {
            return false;
        }
        try {
            if (!SecurityUtils.hasPermi(REVIEW_PERMISSION)) {
                return false;
            }
        } catch (Exception e) {
            return false;
        }
        SysUser user = sysUserMapper.selectUserByUserName(userKey);
        if (user == null || !hasReviewRole(user)) {
            return false;
        }
        return true;
    }

    private boolean hasReviewRole(SysUser user) {
        if (user == null) {
            return false;
        }
        if (SecurityUtils.isAdmin(user.getUserId())) {
            return true;
        }
        Set<String> roleKeys = reviewRoleKeys();
        if (roleKeys.isEmpty() || user.getRoles() == null) {
            return false;
        }
        return user.getRoles().stream()
            .anyMatch(role -> role != null && roleKeys.contains(role.getRoleKey()));
    }

    private Set<String> reviewRoleKeys() {
        String raw = configValue(REVIEW_ROLE_CONFIG_KEY, properties.getSkill().getPublishReviewRoleKeys(), "");
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String reviewMode() {
        return configValue(REVIEW_MODE_CONFIG_KEY, properties.getSkill().getPublishReviewMode(), "assigned");
    }

    private String roleScope() {
        return configValue(ROLE_SCOPE_CONFIG_KEY, properties.getSkill().getPublishReviewRoleScope(), "all");
    }

    private boolean isGlobalReviewer(String userKey) {
        SysUser user = sysUserMapper.selectUserByUserName(userKey);
        if (user == null || user.getRoles() == null) {
            return false;
        }
        Set<String> roleKeys = reviewRoleKeys();
        return !roleKeys.isEmpty() && user.getRoles().stream()
            .anyMatch(role -> role != null && roleKeys.contains(role.getRoleKey()));
    }

    private String configValue(String key, String fallback, String defaultValue) {
        try {
            String value = sysConfigService.selectConfigByKey(key);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        } catch (Exception e) {
            log.debug("读取 sys_config 失败: {}", key, e);
        }
        return fallback == null || fallback.isBlank() ? defaultValue : fallback.trim();
    }

    private Long currentDeptId() {
        try {
            return SecurityUtils.getDeptId();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isActiveUser(String userKey) {
        if (userKey == null || userKey.isBlank()) {
            return false;
        }
        return isActiveUser(sysUserMapper.selectUserByUserName(userKey));
    }

    private boolean isActiveUser(SysUser user) {
        return user != null && "0".equals(user.getStatus()) && "0".equals(user.getDelFlag());
    }

    private AiWorkbenchSkillInstance ownedInstance(Long instanceId, String userKey) {
        AiWorkbenchSkillInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null || !userKey.equals(instance.getUserKey())) {
            throw new ServiceException("技能实例不存在");
        }
        return instance;
    }

    private void requireOwnerPrivate(AiWorkbenchSkill skill, String userKey) {
        if (skill == null || !VISIBILITY_PRIVATE.equals(skill.getVisibility())
            || !userKey.equals(skill.getOwnerUserKey()) || !"active".equals(skill.getStatus())) {
            throw new ServiceException("仅本人的私有技能可执行该操作");
        }
    }

    private AiWorkbenchSkillPublishRequest pendingRequest(Long skillId) {
        return requestMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkillPublishRequest>()
            .eq(AiWorkbenchSkillPublishRequest::getSkillId, skillId)
            .eq(AiWorkbenchSkillPublishRequest::getStatus, REQUEST_PENDING)
            .last("LIMIT 1"));
    }

    private boolean existsPublicNameExcept(String name, Long skillId) {
        if (name == null || name.isBlank()) {
            return false;
        }
        LambdaQueryWrapper<AiWorkbenchSkill> query = new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getName, name)
            .eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PUBLIC);
        if (skillId != null) {
            query.ne(AiWorkbenchSkill::getId, skillId);
        }
        Long count = skillMapper.selectCount(query);
        return count != null && count > 0;
    }

    private void writeLog(Long requestId, AiWorkbenchSkill skill, String action, String operator,
            String fromReviewer, String toReviewer, String reason, String detail) {
        AiWorkbenchSkillPublishLog logEntry = new AiWorkbenchSkillPublishLog();
        logEntry.setRequestId(requestId);
        logEntry.setSkillId(skill == null ? null : skill.getId());
        logEntry.setSkillName(skill == null ? null : skill.getName());
        logEntry.setAction(action);
        logEntry.setOperatorUserKey(operator);
        logEntry.setFromReviewerUserKey(fromReviewer);
        logEntry.setToReviewerUserKey(toReviewer);
        logEntry.setReason(trimToLimit(reason, 1024));
        logEntry.setDetail(trimToLimit(detail, 8192));
        logEntry.setCreateTime(new Date());
        logMapper.insert(logEntry);
    }

    private static String trimToLimit(String value, int limit) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= limit ? trimmed : trimmed.substring(0, limit);
    }

    private record Snapshot(String hash, String manifestJson, List<WorkbenchFileManifestEntry> manifest) {
    }
}
