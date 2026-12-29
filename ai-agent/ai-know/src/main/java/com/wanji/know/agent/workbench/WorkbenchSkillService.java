package com.wanji.know.agent.workbench;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillFile;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.dto.workbench.WorkbenchAdminSkillView;
import com.wanji.know.dto.workbench.WorkbenchFileContent;
import com.wanji.know.dto.workbench.WorkbenchFileData;
import com.wanji.know.dto.workbench.WorkbenchFileManifestEntry;
import com.wanji.know.dto.workbench.WorkbenchSkillDetailView;
import com.wanji.know.dto.workbench.WorkbenchSkillView;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 工作台技能服务：内置技能同步、用户实例、启用状态、生成技能保存。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchSkillService {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,63}$");

    private static final Pattern DESCRIPTION_PATTERN = Pattern.compile("(?m)^description:\\s*(.+)$");

    private static final Pattern NAME_FRONTMATTER_PATTERN = Pattern.compile("(?m)^name:\\s*(.+)$");

    private static final Pattern PRODUCES_FILES_PATTERN = Pattern.compile("(?m)^produces-files:\\s*(true|false)\\s*$",
        Pattern.CASE_INSENSITIVE);

    private static final Pattern REQUIRES_MCP_PATTERN = Pattern.compile("(?m)^requires-mcp:\\s*\\[?([^\\]\\n]*)\\]?\\s*$");

    private static final int MAX_DESCRIPTION_CHARS = 1024;

    private static final int MAX_CONTENT_CHARS = 128 * 1024;

    private static final int MAX_FILES = 20;

    private static final long MAX_FILE_BYTES = 1024 * 1024;

    private static final long MAX_ZIP_BYTES = 5 * 1024 * 1024;

    private static final int MAX_ZIP_ENTRIES = 100;

    private static final long MAX_ZIP_UNCOMPRESSED_BYTES = 5 * 1024 * 1024;

    private static final Set<String> IMPORT_TEXT_EXTS = Set.of(
        "md", "txt", "py", "sh", "bat", "cmd", "ps1", "js", "ts", "json", "yaml", "yml",
        "csv", "html", "xml");

    /** 允许随技能包上传的二进制文件类型；当前仅支持 docx。 */
    private static final Set<String> IMPORT_BINARY_EXTS = Set.of("docx");

    private static final long MAX_BINARY_FILE_BYTES = 5 * 1024 * 1024;

    private static final int MAX_EXTERNAL_FILES = 500;

    private static final long MAX_EXTERNAL_MANIFEST_BYTES = 20L * 1024 * 1024;

    private static final long MAX_EXTERNAL_FILE_BYTES = 20L * 1024 * 1024;

    private static final String VISIBILITY_PUBLIC = "PUBLIC";

    private static final String VISIBILITY_PRIVATE = "PRIVATE";

    private static final String PUBLISH_NONE = "NONE";

    private static final String PUBLISH_PENDING = "PENDING";

    private static final String PUBLISH_APPROVED = "APPROVED";

    private final AiWorkbenchSkillMapper skillMapper;

    private final AiWorkbenchSkillFileMapper fileMapper;

    private final AiWorkbenchSkillInstanceMapper instanceMapper;

    private final WorkbenchPaths paths;

    private final WorkbenchAdminGuard adminGuard;

    private final WorkbenchProperties properties;

    private final WorkbenchMcpService mcpService;

    private final Map<String, Object> userLocks = new ConcurrentHashMap<>();

    /**
     * 本地执行器模式下，只有超级管理员可以上传/生成技能。
     */
    public boolean isSuperAdmin(String userKey) {
        return adminGuard.isSuperAdmin(userKey);
    }

    public boolean isAdmin(String userKey) {
        return adminGuard.isAdmin(userKey);
    }

    /**
     * 当前用户是否允许上传技能。
     */
    public boolean canImport(String userKey) {
        boolean remote = properties.isRemoteExecutorConfigured();
        if (isSuperAdmin(userKey)) {
            return remote || properties.getSkill().isSuperAdminLocalImportEnabled();
        }
        if (remote) {
            return isAdmin(userKey) || properties.getSkill().isUserImportEnabled();
        }
        return isAdmin(userKey) && !properties.getSkill().isAdminImportRequiresRemoteExecutor();
    }

    /**
     * 当前用户是否允许对话生成技能。
     */
    public boolean canGenerate(String userKey) {
        if (isSuperAdmin(userKey)) {
            return true;
        }
        return properties.isRemoteExecutorConfigured() && properties.getSkill().isUserGenerateEnabled();
    }

    private void requireImportAllowed(String userKey) {
        if (!canImport(userKey)) {
            throw new ServiceException("当前环境不允许上传技能：普通用户需配置远程执行器；管理员本地导入需显式放行");
        }
    }

    private void requireGenerateAllowed(String userKey) {
        if (!canGenerate(userKey)) {
            throw new ServiceException("当前环境不允许生成技能：需配置远程执行器并开启 user-generate-enabled");
        }
    }

    /**
     * 确保当前用户拥有所有 active 内置技能的实例，并物化到工作区。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<AiWorkbenchSkillInstance> ensureUserInstances(String userKey) {
        synchronized (lockFor(userKey)) {
            List<AiWorkbenchSkill> skills = visibleSkills(userKey);
            List<AiWorkbenchSkillInstance> out = new ArrayList<>();
            int enabledCount = (int) countEnabled(userKey);
            for (AiWorkbenchSkill skill : skills) {
                AiWorkbenchSkillInstance instance = instanceMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
                    .eq(AiWorkbenchSkillInstance::getUserKey, userKey)
                    .eq(AiWorkbenchSkillInstance::getSkillId, skill.getId())
                    .last("LIMIT 1"));
                if (instance == null) {
                    instance = new AiWorkbenchSkillInstance();
                    instance.setUserKey(userKey);
                    instance.setSkillId(skill.getId());
                    // 外部技能默认不自动开启，避免重型技能占用所有用户的技能名额；
                    // 新公开的用户技能也默认关闭，避免公开技能增长导致工具集自动膨胀。
                    boolean nameConflict = VISIBILITY_PRIVATE.equals(skill.getVisibility())
                        && existsPublicName(skill.getName());
                    boolean userPublic = VISIBILITY_PUBLIC.equals(skill.getVisibility())
                        && ("IMPORTED".equals(skill.getSource()) || "GENERATED".equals(skill.getSource()))
                        && !"system".equals(skill.getPublishedBy());
                    boolean autoEnable = !nameConflict && !userPublic && enabledCount < maxEnabledSkills()
                        && !"EXTERNAL".equals(skill.getSource());
                    instance.setEnabled(autoEnable ? 1 : 0);
                    if (autoEnable) {
                        enabledCount++;
                    }
                    instance.setStatus("active");
                    instance.setDelFlag("0");
                    Date now = new Date();
                    instance.setCreateTime(now);
                    instance.setUpdateTime(now);
                    instanceMapper.insert(instance);
                    instance.setWorkspacePath(paths.relativeToProfile(paths.skillDir(userKey, instance.getId())));
                    instanceMapper.updateById(instance);
                } else if ("removed".equals(instance.getStatus())) {
                    // 公开技能重新公开后复活实例，默认不自动开启
                    instance.setStatus("active");
                    instance.setEnabled(0);
                    instance.setUpdateTime(new Date());
                    instanceMapper.updateById(instance);
                }
                if (!"EXTERNAL".equals(skill.getSource())
                    || (instance.getEnabled() != null && instance.getEnabled() == 1)) {
                    materialize(userKey, instance, skill);
                }
                out.add(instance);
            }
            return out;
        }
    }

    public List<WorkbenchSkillView> listSkills(String userKey) {
        List<AiWorkbenchSkillInstance> instances = ensureUserInstances(userKey);
        boolean superAdmin = isSuperAdmin(userKey);
        boolean allowGenerate = canGenerate(userKey);
        List<WorkbenchSkillView> views = new ArrayList<>();
        for (AiWorkbenchSkillInstance instance : instances) {
            AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
            if (skill == null || !isVisible(skill, userKey)) {
                continue;
            }
            if (!superAdmin && !allowGenerate && "skill-crafter".equals(skill.getName())) {
                continue;
            }
            boolean owner = userKey.equals(skill.getOwnerUserKey());
            boolean privateSkill = VISIBILITY_PRIVATE.equals(skill.getVisibility());
            boolean pending = PUBLISH_PENDING.equals(skill.getPublishStatus());
            boolean nameConflict = privateSkill && existsPublicName(skill.getName());
            views.add(WorkbenchSkillView.builder()
                .instanceId(instance.getId())
                .skillId(skill.getId())
                .name(skill.getName())
                .displayName(skill.getDisplayName())
                .description(skill.getDescription())
                .source(skill.getSource())
                .visibility(skill.getVisibility())
                .isOwner(owner)
                .publishStatus(skill.getPublishStatus())
                .canApplyPublish(privateSkill && owner && !pending && !nameConflict)
                .canDelete(privateSkill && owner && !pending)
                .canOffline(VISIBILITY_PUBLIC.equals(skill.getVisibility()) && owner
                    && skill.getOwnerUserKey() != null && !skill.getOwnerUserKey().isBlank())
                .nameConflict(nameConflict)
                .enabled(instance.getEnabled() != null && instance.getEnabled() == 1)
                .producesFiles(skill.getProducesFiles() != null && skill.getProducesFiles() == 1)
                .build());
        }
        views.sort(Comparator.comparing(WorkbenchSkillView::getInstanceId));
        return views;
    }

    public void setEnabled(Long instanceId, boolean enabled, String userKey) {
        AiWorkbenchSkillInstance instance = requireOwnedInstance(instanceId, userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        if (skill == null || !isVisible(skill, userKey)) {
            throw new ServiceException("技能实例不存在");
        }
        synchronized (lockFor(userKey)) {
            if (enabled && (instance.getEnabled() == null || instance.getEnabled() != 1)) {
                if (VISIBILITY_PRIVATE.equals(skill.getVisibility()) && existsPublicName(skill.getName())) {
                    throw new ServiceException("存在同名公开技能，请先重命名私有技能后再开启");
                }
                if (countEnabled(userKey) >= maxEnabledSkills()) {
                    throw new ServiceException("最多同时开启 " + maxEnabledSkills() + " 个技能，请先关闭其他技能");
                }
            }
            LambdaUpdateWrapper<AiWorkbenchSkillInstance> update = new LambdaUpdateWrapper<AiWorkbenchSkillInstance>()
                .eq(AiWorkbenchSkillInstance::getId, instance.getId())
                .set(AiWorkbenchSkillInstance::getEnabled, enabled ? 1 : 0)
                .set(AiWorkbenchSkillInstance::getUpdateTime, new Date());
            instanceMapper.update(null, update);
        }
    }

    public int getMaxEnabledSkills() {
        return maxEnabledSkills();
    }

    private int maxEnabledSkills() {
        return Math.max(1, properties.getMaxEnabledSkills());
    }

    private long countEnabled(String userKey) {
        Long count = instanceMapper.countVisibleEnabled(userKey);
        return count == null ? 0 : count;
    }

    /**
     * 用户可见技能：公开技能 ∪ 本人私有技能。
     */
    private LambdaQueryWrapper<AiWorkbenchSkill> visibleSkillQuery(String userKey) {
        LambdaQueryWrapper<AiWorkbenchSkill> query = new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getStatus, "active");
        if (userKey == null || userKey.isBlank()) {
            query.eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PUBLIC);
        } else {
            query.and(w -> w.eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PUBLIC)
                .or()
                .eq(AiWorkbenchSkill::getOwnerUserKey, userKey));
        }
        return query;
    }

    private List<AiWorkbenchSkill> visibleSkills(String userKey) {
        return skillMapper.selectList(visibleSkillQuery(userKey).orderByAsc(AiWorkbenchSkill::getId));
    }

    private boolean isVisible(AiWorkbenchSkill skill, String userKey) {
        if (skill == null || !"active".equals(skill.getStatus())) {
            return false;
        }
        if (VISIBILITY_PUBLIC.equals(skill.getVisibility())) {
            return true;
        }
        return userKey != null && userKey.equals(skill.getOwnerUserKey());
    }

    private boolean existsPublicName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        Long count = skillMapper.selectCount(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getName, name)
            .eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PUBLIC));
        return count != null && count > 0;
    }

    private AiWorkbenchSkill findOwnPrivateByName(String userKey, String name) {
        return skillMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getOwnerUserKey, userKey)
            .eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PRIVATE)
            .eq(AiWorkbenchSkill::getName, name)
            .last("LIMIT 1"));
    }

    private AiWorkbenchSkill findPublicByName(String name) {
        return skillMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getVisibility, VISIBILITY_PUBLIC)
            .eq(AiWorkbenchSkill::getName, name)
            .last("LIMIT 1"));
    }

    private void checkPrivateCount(String userKey) {
        int max = Math.max(1, properties.getSkill().getMaxPrivateSkillsPerUser());
        if (skillMapper.countPrivateByOwner(userKey) >= max) {
            throw new ServiceException("私有技能数量已达上限 " + max + " 个");
        }
    }

    private void checkPrivateStorage(String userKey) {
        long max = properties.getSkill().getMaxPrivateStorageBytesPerUser();
        if (max <= 0) {
            return;
        }
        if (skillMapper.sumPrivateBytesByOwner(userKey) > max) {
            throw new ServiceException("私有技能存储已超过上限 " + max + " 字节");
        }
    }

    private Object lockFor(String userKey) {
        return userLocks.computeIfAbsent(userKey == null ? "" : userKey, key -> new Object());
    }

    private boolean mcpDependenciesAvailable(String userKey, AiWorkbenchSkill skill) {
        String requires = skill.getRequiresMcp();
        if (requires == null || requires.isBlank()) {
            return true;
        }
        for (String item : requires.split(",")) {
            String serverName = item.trim();
            if (!serverName.isEmpty() && !mcpService.isServerUsable(userKey, serverName)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 解析本轮启用的技能目录。未传 skillIds 时返回空列表。
     */
    public List<EnabledSkill> resolveEnabledSkills(String userKey, List<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            return List.of();
        }
        if (instanceIds.size() > maxEnabledSkills()) {
            throw new ServiceException("单轮技能数量不能超过 " + maxEnabledSkills() + " 个");
        }
        List<AiWorkbenchSkillInstance> instances = instanceMapper.selectList(
            new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
                .eq(AiWorkbenchSkillInstance::getUserKey, userKey)
                .eq(AiWorkbenchSkillInstance::getEnabled, 1)
                .eq(AiWorkbenchSkillInstance::getStatus, "active")
                .in(AiWorkbenchSkillInstance::getId, instanceIds));
        List<EnabledSkill> out = new ArrayList<>();
        boolean superAdmin = isSuperAdmin(userKey);
        boolean allowGenerate = canGenerate(userKey);
        List<ResolvedSkill> resolved = new ArrayList<>();
        for (AiWorkbenchSkillInstance instance : instances) {
            AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
            if (skill == null || !"active".equals(skill.getStatus()) || !isVisible(skill, userKey)) {
                continue;
            }
            if (!superAdmin && !allowGenerate && "skill-crafter".equals(skill.getName())) {
                continue;
            }
            if (!mcpDependenciesAvailable(userKey, skill)) {
                log.warn("技能依赖的 MCP 不可用，跳过: user={}, skill={}, requiresMcp={}",
                    userKey, skill.getName(), skill.getRequiresMcp());
                continue;
            }
            resolved.add(new ResolvedSkill(skill, instance));
        }
        resolved.sort(Comparator.comparing(item ->
            VISIBILITY_PUBLIC.equals(item.skill().getVisibility()) ? 0 : 1));
        Set<String> emittedNames = new java.util.HashSet<>();
        for (ResolvedSkill item : resolved) {
            AiWorkbenchSkill skill = item.skill();
            if (!emittedNames.add(skill.getName())) {
                log.warn("同名技能已装配，跳过重复技能: user={}, skill={}, visibility={}",
                    userKey, skill.getName(), skill.getVisibility());
                continue;
            }
            AiWorkbenchSkillInstance instance = item.instance();
            materialize(userKey, instance, skill);
            out.add(new EnabledSkill(instance.getId(), skill.getId(), skill.getName(),
                skill.getDisplayName(), skill.getDescription(),
                skill.getProducesFiles() != null && skill.getProducesFiles() == 1,
                paths.skillDir(userKey, instance.getId())));
        }
        return out;
    }

    /**
     * GENERAL 工作模式技能：复用用户已启用实例；首期无 MCP，过滤 requiresMcp 非空技能与 skill-crafter。
     */
    public List<EnabledSkill> resolveGeneralWorkSkills(String userKey, List<Long> instanceIds) {
        List<EnabledSkill> enabled = resolveEnabledSkills(userKey, instanceIds);
        List<EnabledSkill> out = new ArrayList<>();
        for (EnabledSkill item : enabled) {
            if ("skill-crafter".equals(item.name())) {
                continue;
            }
            AiWorkbenchSkill skill = item.skillId() == null ? null : skillMapper.selectById(item.skillId());
            if (skill == null) {
                continue;
            }
            String requires = skill.getRequiresMcp();
            if (requires != null && !requires.isBlank()) {
                log.info("GENERAL 首期未开放 MCP，跳过依赖 MCP 的技能: user={}, skill={}, requiresMcp={}",
                    userKey, skill.getName(), requires);
                continue;
            }
            out.add(item);
        }
        return out;
    }

    /**
     * 管理端技能列表：全局技能目录，不限当前用户实例。
     */
    public List<WorkbenchAdminSkillView> adminList(String userKey) {
        requireSuperAdmin(userKey);
        List<AiWorkbenchSkill> skills = skillMapper.selectList(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .orderByAsc(AiWorkbenchSkill::getId));
        List<WorkbenchAdminSkillView> out = new ArrayList<>();
        for (AiWorkbenchSkill skill : skills) {
            Long count = instanceMapper.selectCount(new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
                .eq(AiWorkbenchSkillInstance::getSkillId, skill.getId()));
            out.add(toAdminView(skill, count == null ? 0 : count.intValue()));
        }
        return out;
    }

    public WorkbenchSkillDetailView adminDetail(String userKey, Long skillId) {
        requireSuperAdmin(userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        Long count = instanceMapper.selectCount(new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
            .eq(AiWorkbenchSkillInstance::getSkillId, skill.getId()));
        return WorkbenchSkillDetailView.builder()
            .skill(toAdminView(skill, count == null ? 0 : count.intValue()))
            .files(detailFiles(skill))
            .fileList(fileManifest(skill.getId()))
            .build();
    }

    /**
     * 用户侧技能详情：公开技能或本人私有技能。
     */
    public WorkbenchSkillDetailView userDetail(String userKey, Long instanceId) {
        AiWorkbenchSkillInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null || !userKey.equals(instance.getUserKey())) {
            throw new ServiceException("技能实例不存在");
        }
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        if (!isVisible(skill, userKey)) {
            throw new ServiceException("技能不存在");
        }
        Long count = instanceMapper.selectCount(new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
            .eq(AiWorkbenchSkillInstance::getSkillId, skill.getId()));
        return WorkbenchSkillDetailView.builder()
            .skill(toAdminView(skill, count == null ? 0 : count.intValue()))
            .files(detailFiles(skill))
            .fileList(fileManifest(skill.getId()))
            .build();
    }

    public WorkbenchFileContent userFileContent(String userKey, Long instanceId, String path) {
        AiWorkbenchSkillInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null || !userKey.equals(instance.getUserKey())) {
            throw new ServiceException("技能实例不存在");
        }
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        if (!isVisible(skill, userKey)) {
            throw new ServiceException("技能不存在");
        }
        return fileContent(skill.getId(), path);
    }

    public WorkbenchFileContent adminFileContent(String userKey, Long skillId, String path) {
        requireSuperAdmin(userKey);
        return fileContent(skillId, path);
    }

    public WorkbenchFileData userFileDownload(String userKey, Long instanceId, String path) {
        AiWorkbenchSkillInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null || !userKey.equals(instance.getUserKey())) {
            throw new ServiceException("技能实例不存在");
        }
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        if (!isVisible(skill, userKey)) {
            throw new ServiceException("技能不存在");
        }
        return fileData(skill.getId(), path);
    }

    public WorkbenchFileData adminFileDownload(String userKey, Long skillId, String path) {
        requireSuperAdmin(userKey);
        return fileData(skillId, path);
    }

    public WorkbenchFileData fileData(Long skillId, String path) {
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill != null && "EXTERNAL".equals(skill.getSource())) {
            return externalFileData(skill, path);
        }
        AiWorkbenchSkillFile file = fileMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
            .eq(AiWorkbenchSkillFile::getSkillId, skillId)
            .eq(AiWorkbenchSkillFile::getFilePath, path)
            .last("LIMIT 1"));
        if (file == null) {
            throw new ServiceException("文件不存在");
        }
        WorkbenchFileData data = new WorkbenchFileData();
        data.setPath(path);
        data.setBytes(file.getFileData() != null
            ? file.getFileData()
            : (file.getFileContent() == null ? new byte[0] : file.getFileContent().getBytes(StandardCharsets.UTF_8)));
        data.setMime(file.getFileData() == null ? "text/plain" : "application/octet-stream");
        return data;
    }

    public WorkbenchFileContent fileContent(Long skillId, String path) {
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill != null && "EXTERNAL".equals(skill.getSource())) {
            return externalFileContent(skill, path);
        }
        AiWorkbenchSkillFile file = fileMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
            .eq(AiWorkbenchSkillFile::getSkillId, skillId)
            .eq(AiWorkbenchSkillFile::getFilePath, path)
            .last("LIMIT 1"));
        if (file == null) {
            throw new ServiceException("文件不存在");
        }
        byte[] bytes = file.getFileData() != null
            ? file.getFileData()
            : (file.getFileContent() == null ? new byte[0] : file.getFileContent().getBytes(StandardCharsets.UTF_8));
        WorkbenchFileContent view = new WorkbenchFileContent();
        view.setPath(path);
        view.setBinary(file.getFileData() != null);
        view.setSha256(sha256Hex(bytes));
        if (file.getFileData() == null && file.getFileContent() != null) {
            boolean truncated = file.getFileContent().length() > MAX_CONTENT_CHARS;
            view.setContent(truncated ? file.getFileContent().substring(0, MAX_CONTENT_CHARS) : file.getFileContent());
            view.setTruncated(truncated);
        }
        return view;
    }

    private List<WorkbenchFileManifestEntry> fileManifest(Long skillId) {
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill != null && "EXTERNAL".equals(skill.getSource())) {
            return externalFileManifest(skill);
        }
        return fileMapper.selectList(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
                .eq(AiWorkbenchSkillFile::getSkillId, skillId)
                .orderByAsc(AiWorkbenchSkillFile::getFilePath))
            .stream()
            .map(file -> {
                byte[] bytes = file.getFileData() != null
                    ? file.getFileData()
                    : (file.getFileContent() == null
                        ? new byte[0]
                        : file.getFileContent().getBytes(StandardCharsets.UTF_8));
                WorkbenchFileManifestEntry entry = new WorkbenchFileManifestEntry();
                entry.setPath(file.getFilePath());
                entry.setSize((long) bytes.length);
                entry.setSha256(sha256Hex(bytes));
                entry.setBinary(file.getFileData() != null);
                entry.setMime(file.getFileData() == null ? "text/plain" : "application/octet-stream");
                return entry;
            })
            .toList();
    }

    private WorkbenchFileData externalFileData(AiWorkbenchSkill skill, String path) {
        ExternalFile file = readExternalFile(skill, path);
        WorkbenchFileData data = new WorkbenchFileData();
        data.setPath(file.path());
        data.setBytes(file.bytes());
        data.setMime(file.binary() ? mimeOf(file.path()) : "text/plain");
        return data;
    }

    private WorkbenchFileContent externalFileContent(AiWorkbenchSkill skill, String path) {
        ExternalFile file = readExternalFile(skill, path);
        WorkbenchFileContent view = new WorkbenchFileContent();
        view.setPath(file.path());
        view.setBinary(file.binary());
        view.setSha256(sha256Hex(file.bytes()));
        if (!file.binary()) {
            String text = new String(file.bytes(), StandardCharsets.UTF_8);
            boolean truncated = text.length() > MAX_CONTENT_CHARS;
            view.setContent(truncated ? text.substring(0, MAX_CONTENT_CHARS) : text);
            view.setTruncated(truncated);
        }
        return view;
    }

    private ExternalFile readExternalFile(AiWorkbenchSkill skill, String path) {
        Path root = externalSkillPath(skill);
        if (root == null) {
            throw new ServiceException("外部技能目录不可用");
        }
        String relative = path == null ? "" : path.replace('\\', '/');
        while (relative.startsWith("/")) {
            relative = relative.substring(1);
        }
        if (relative.isBlank() || relative.contains("..") || hasHiddenSegment(relative)) {
            throw new ServiceException("文件不存在");
        }
        Path target = root.resolve(relative).normalize();
        try {
            if (!target.startsWith(root) || !Files.isRegularFile(target)) {
                throw new ServiceException("文件不存在");
            }
            if (Files.size(target) > MAX_EXTERNAL_FILE_BYTES) {
                throw new ServiceException("外部技能文件过大，无法在线预览");
            }
            byte[] bytes = Files.readAllBytes(target);
            boolean binary = !IMPORT_TEXT_EXTS.contains(extOf(relative));
            return new ExternalFile("/" + relative, bytes, binary);
        } catch (IOException e) {
            throw new ServiceException("读取外部技能文件失败：" + relative);
        }
    }

    private List<WorkbenchFileManifestEntry> externalFileManifest(AiWorkbenchSkill skill) {
        Path root = externalSkillPath(skill);
        if (root == null) {
            return List.of();
        }
        List<WorkbenchFileManifestEntry> out = new ArrayList<>();
        long total = 0;
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                if (out.size() >= MAX_EXTERNAL_FILES) {
                    break;
                }
                String relative = root.relativize(file).toString().replace('\\', '/');
                if (hasHiddenSegment(relative)) {
                    continue;
                }
                long size = Files.size(file);
                if (total + size > MAX_EXTERNAL_MANIFEST_BYTES) {
                    break;
                }
                total += size;
                boolean binary = !IMPORT_TEXT_EXTS.contains(extOf(relative));
                WorkbenchFileManifestEntry entry = new WorkbenchFileManifestEntry();
                entry.setPath("/" + relative);
                entry.setSize(size);
                entry.setSha256(null);
                entry.setBinary(binary);
                entry.setMime(binary ? mimeOf(relative) : "text/plain");
                out.add(entry);
            }
        } catch (IOException e) {
            log.warn("读取外部技能文件清单失败: {}", root, e);
        }
        out.sort(Comparator.comparing(WorkbenchFileManifestEntry::getPath));
        return out;
    }

    private static String mimeOf(String path) {
        String lower = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        return IMPORT_TEXT_EXTS.contains(extOf(lower)) ? "text/plain" : "application/octet-stream";
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new ServiceException("计算文件哈希失败");
        }
    }

    private List<WorkbenchSkillDetailView.FileView> detailFiles(AiWorkbenchSkill skill) {
        if ("EXTERNAL".equals(skill.getSource())) {
            return externalDetailFiles(skill);
        }
        return fileMapper.selectList(
                new LambdaQueryWrapper<AiWorkbenchSkillFile>()
                    .eq(AiWorkbenchSkillFile::getSkillId, skill.getId())
                    .orderByAsc(AiWorkbenchSkillFile::getFilePath))
            .stream()
            .map(file -> WorkbenchSkillDetailView.FileView.builder()
                .id(file.getId())
                .path(file.getFilePath())
                .content(detailContent(file))
                .build())
            .toList();
    }

    /**
     * 外部技能详情只返回 SKILL.md 和目录摘要，避免把上万文件全部塞进接口响应。
     */
    private List<WorkbenchSkillDetailView.FileView> externalDetailFiles(AiWorkbenchSkill skill) {
        Path dir = externalSkillPath(skill);
        if (dir == null) {
            return List.of();
        }
        List<WorkbenchSkillDetailView.FileView> files = new ArrayList<>();
        Path skillMd = dir.resolve("SKILL.md");
        try {
            if (Files.isRegularFile(skillMd) && Files.size(skillMd) <= MAX_CONTENT_CHARS) {
                files.add(WorkbenchSkillDetailView.FileView.builder()
                    .path("/SKILL.md")
                    .content(Files.readString(skillMd, StandardCharsets.UTF_8))
                    .build());
            }
        } catch (IOException e) {
            log.warn("读取外部技能 SKILL.md 失败: {}", skillMd, e);
        }

        StringBuilder summary = new StringBuilder();
        summary.append("外部技能目录：").append(dir).append('\n');
        summary.append("技能文件不写入数据库，由系统目录统一维护。\n");
        try (Stream<Path> stream = Files.list(dir)) {
            List<String> names = stream
                .map(path -> path.getFileName().toString())
                .sorted()
                .limit(50)
                .toList();
            summary.append("顶层条目：\n");
            for (String name : names) {
                summary.append("- ").append(name).append('\n');
            }
        } catch (IOException e) {
            summary.append("读取目录失败：").append(e.getMessage()).append('\n');
        }
        files.add(WorkbenchSkillDetailView.FileView.builder()
            .path("/__external__.md")
            .content(summary.toString())
            .build());
        return files;
    }

    /**
     * 导入 zip 技能包。默认创建/更新本人私有技能；仅超级管理员可指定 scope=PUBLIC 免审公开。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long importSkill(String userKey, MultipartFile file) {
        return importSkill(userKey, file, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long importSkill(String userKey, MultipartFile file, String scope) {
        requireImportAllowed(userKey);
        boolean publishPublic = "PUBLIC".equalsIgnoreCase(scope);
        if (publishPublic && !isSuperAdmin(userKey)) {
            throw new ServiceException("仅超级管理员可以指定 scope=PUBLIC");
        }
        if (file == null || file.isEmpty()) {
            throw new ServiceException("技能包不能为空");
        }
        if (file.getSize() > MAX_ZIP_BYTES) {
            throw new ServiceException("技能包不能超过 5MB");
        }
        Map<String, SkillPackageEntry> entries = readZipEntries(file);
        String skillMdKey = entries.keySet().stream()
            .filter(path -> "SKILL.md".equalsIgnoreCase(fileNameOf(path)))
            .findFirst()
            .orElseThrow(() -> new ServiceException("技能包必须包含 SKILL.md"));
        long skillMdCount = entries.keySet().stream()
            .filter(path -> "SKILL.md".equalsIgnoreCase(fileNameOf(path)))
            .count();
        if (skillMdCount != 1) {
            throw new ServiceException("技能包只能包含一个 SKILL.md");
        }
        String skillMarkdown = entries.get(skillMdKey).content();
        String fallbackName = fileNameOf(skillMdKey).equalsIgnoreCase(skillMdKey)
            ? "" : parentNameOf(skillMdKey);
        SkillMeta meta = parseMeta(fallbackName, skillMarkdown);
        String skillName = meta.name() == null ? "" : meta.name().trim().toLowerCase(Locale.ROOT);
        if (!NAME_PATTERN.matcher(skillName).matches()) {
            throw new ServiceException("技能名不合规：须匹配 ^[a-z0-9][a-z0-9-]{0,63}$");
        }
        String description = meta.description();
        if (description == null || description.isBlank() || description.length() > MAX_DESCRIPTION_CHARS) {
            throw new ServiceException("SKILL.md 的 description 须非空且不超过 1024 字符");
        }
        List<String> requiresMcp = parseRequiresMcp(skillMarkdown);

        synchronized (lockFor(userKey)) {
            AiWorkbenchSkill existing = findOwnPrivateByName(userKey, skillName);
            if (existing == null) {
                existing = findPublicByName(skillName);
            }
        if (existing != null && "BUILTIN".equals(existing.getSource())) {
            throw new ServiceException("内置技能不允许覆盖：" + skillName);
        }
        if (existing != null && "EXTERNAL".equals(existing.getSource())) {
            throw new ServiceException("外部技能不允许覆盖：" + skillName);
        }
        if (existing != null && VISIBILITY_PUBLIC.equals(existing.getVisibility())
            && !userKey.equals(existing.getOwnerUserKey())) {
            throw new ServiceException("公开技能属于其他用户，不能覆盖：" + skillName);
        }
        if (existing != null && PUBLISH_PENDING.equals(existing.getPublishStatus())) {
            throw new ServiceException("技能正在审核中，不能修改：" + skillName);
        }
        if (!publishPublic) {
            if (existing != null && VISIBILITY_PUBLIC.equals(existing.getVisibility())) {
                throw new ServiceException("公开技能不能直接覆盖，请先下架：" + skillName);
            }
            if (existing == null && existsPublicName(skillName)) {
                throw new ServiceException("与公开技能同名，请换一个技能名：" + skillName);
            }
            if (existing == null) {
                checkPrivateCount(userKey);
            }
        }

        AiWorkbenchSkill skill = existing;
        Date now = new Date();
        if (skill == null) {
            skill = new AiWorkbenchSkill();
            skill.setName(skillName);
            skill.setSource("IMPORTED");
            skill.setVisibility(publishPublic ? VISIBILITY_PUBLIC : VISIBILITY_PRIVATE);
            skill.setOwnerUserKey(userKey);
            skill.setPublishStatus(publishPublic ? PUBLISH_APPROVED : PUBLISH_NONE);
            skill.setVersion("0.1.0");
            skill.setStatus("active");
            skill.setDelFlag("0");
            skill.setCreateBy(userKey);
            skill.setCreateTime(now);
            if (publishPublic) {
                skill.setPublishedAt(now);
                skill.setPublishedBy(userKey);
            }
            skill.setDisplayName(skillName);
            skill.setDescription(description);
            skill.setProducesFiles(meta.producesFiles() ? 1 : 0);
            skill.setRequiresMcp(requiresMcp.isEmpty() ? null : String.join(",", requiresMcp));
            skillMapper.insert(skill);
        } else {
            skill.setSource("IMPORTED");
            skill.setDisplayName(skillName);
            skill.setDescription(description);
            skill.setProducesFiles(meta.producesFiles() ? 1 : 0);
            skill.setRequiresMcp(requiresMcp.isEmpty() ? null : String.join(",", requiresMcp));
            skill.setStatus("active");
            if (publishPublic) {
                skill.setVisibility(VISIBILITY_PUBLIC);
                skill.setOwnerUserKey(userKey);
                skill.setPublishStatus(PUBLISH_APPROVED);
                skill.setPublishedAt(now);
                skill.setPublishedBy(userKey);
            } else {
                skill.setVisibility(VISIBILITY_PRIVATE);
                skill.setPublishStatus(PUBLISH_NONE);
            }
            skill.setUpdateBy(userKey);
            skill.setUpdateTime(now);
            skillMapper.updateById(skill);
            fileMapper.delete(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
                .eq(AiWorkbenchSkillFile::getSkillId, skill.getId()));
        }

        String prefix = skillMdKey.length() > "SKILL.md".length()
            ? skillMdKey.substring(0, skillMdKey.length() - "SKILL.md".length())
            : "";
        for (Map.Entry<String, SkillPackageEntry> entry : entries.entrySet()) {
            String relative = entry.getKey();
            if (!prefix.isEmpty()) {
                if (!relative.startsWith(prefix)) {
                    throw new ServiceException("SKILL.md 必须位于技能包根目录：" + relative);
                }
                relative = relative.substring(prefix.length());
            }
            if (relative.isBlank()) {
                continue;
            }
            SkillPackageEntry value = entry.getValue();
            insertFile(skill.getId(), "/" + relative, value.content(), value.data());
        }

        if (!publishPublic) {
            checkPrivateStorage(userKey);
        }

        AiWorkbenchSkillInstance adminInstance = ensureInstance(userKey, skill);
        materialize(userKey, adminInstance, skill);
        for (AiWorkbenchSkillInstance instance : instanceMapper.selectList(
                new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
                    .eq(AiWorkbenchSkillInstance::getSkillId, skill.getId()))) {
            materialize(instance.getUserKey(), instance, skill);
        }
        log.info("导入工作台技能 user={} name={} files={}", userKey, skillName, entries.size());
        return skill.getId();
        }
    }

    /**
     * 卸载技能。仅超级管理员可用，内置技能不可卸载。
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteSkill(String userKey, Long skillId) {
        requireSuperAdmin(userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill == null) {
            throw new ServiceException("技能不存在");
        }
        if ("BUILTIN".equals(skill.getSource())) {
            throw new ServiceException("内置技能不允许卸载");
        }
        if ("EXTERNAL".equals(skill.getSource())) {
            throw new ServiceException("外部技能由系统目录管理，不能在页面卸载；请从外部技能目录移除");
        }
        if (VISIBILITY_PUBLIC.equals(skill.getVisibility()) && "active".equals(skill.getStatus())) {
            throw new ServiceException("公开技能必须先下架再卸载");
        }
        instanceMapper.hardDeleteBySkillId(skillId);
        fileMapper.delete(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
            .eq(AiWorkbenchSkillFile::getSkillId, skillId));
        skillMapper.hardDeleteById(skillId);
        // 清理同命名空间的历史软删除记录，避免唯一键在反复导入/卸载时冲突
        skillMapper.purgeDeletedByScopeName(skill.getScopeKey() == null ? "" : skill.getScopeKey(), skill.getName());
        log.info("卸载工作台技能 user={} skillId={} name={}", userKey, skillId, skill.getName());
    }

    /**
     * 删除本人私有技能（含磁盘物化目录）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteOwnSkill(String userKey, Long instanceId) {
        AiWorkbenchSkillInstance instance = requireOwnedInstance(instanceId, userKey);
        AiWorkbenchSkill skill = skillMapper.selectById(instance.getSkillId());
        if (skill == null
            || !VISIBILITY_PRIVATE.equals(skill.getVisibility())
            || !userKey.equals(skill.getOwnerUserKey())) {
            throw new ServiceException("技能不存在");
        }
        if (PUBLISH_PENDING.equals(skill.getPublishStatus())) {
            throw new ServiceException("技能正在审核中，不能删除");
        }
        Path dir = paths.skillDir(userKey, instance.getId());
        instanceMapper.hardDeleteBySkillId(skill.getId());
        fileMapper.delete(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
            .eq(AiWorkbenchSkillFile::getSkillId, skill.getId()));
        skillMapper.hardDeleteById(skill.getId());
        try {
            if (Files.exists(dir)) {
                deleteRecursively(dir);
            }
        } catch (IOException e) {
            log.warn("清理私有技能目录失败 user={} skillId={} dir={}", userKey, skill.getId(), dir, e);
        }
        skillMapper.purgeDeletedByScopeName(skill.getScopeKey() == null ? "" : skill.getScopeKey(), skill.getName());
        log.info("删除私有技能 user={} skillId={} name={}", userKey, skill.getId(), skill.getName());
    }

    public void requireSuperAdmin(String userKey) {
        if (!isSuperAdmin(userKey)) {
            throw new ServiceException("仅超级管理员可管理技能");
        }
    }

    private WorkbenchAdminSkillView toAdminView(AiWorkbenchSkill skill, int instanceCount) {
        return WorkbenchAdminSkillView.builder()
            .id(skill.getId())
            .name(skill.getName())
            .displayName(skill.getDisplayName())
            .description(skill.getDescription())
            .source(skill.getSource())
            .visibility(skill.getVisibility())
            .ownerUserKey(skill.getOwnerUserKey())
            .publishStatus(skill.getPublishStatus())
            .publishedAt(skill.getPublishedAt())
            .publishedBy(skill.getPublishedBy())
            .externalPath(skill.getExternalPath())
            .version(skill.getVersion())
            .requiresMcp(skill.getRequiresMcp())
            .producesFiles(skill.getProducesFiles() != null && skill.getProducesFiles() == 1)
            .status(skill.getStatus())
            .instanceCount(instanceCount)
            .updateTime(skill.getUpdateTime() != null ? skill.getUpdateTime() : skill.getCreateTime())
            .build();
    }

    private AiWorkbenchSkillInstance ensureInstance(String userKey, AiWorkbenchSkill skill) {
        synchronized (lockFor(userKey)) {
            AiWorkbenchSkillInstance instance = instanceMapper.selectOne(
                new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
                    .eq(AiWorkbenchSkillInstance::getUserKey, userKey)
                    .eq(AiWorkbenchSkillInstance::getSkillId, skill.getId())
                    .last("LIMIT 1"));
            if (instance == null) {
                instance = new AiWorkbenchSkillInstance();
                instance.setUserKey(userKey);
                instance.setSkillId(skill.getId());
                boolean nameConflict = VISIBILITY_PRIVATE.equals(skill.getVisibility())
                    && existsPublicName(skill.getName());
                instance.setEnabled(!nameConflict && !"EXTERNAL".equals(skill.getSource())
                    && countEnabled(userKey) < maxEnabledSkills() ? 1 : 0);
                instance.setStatus("active");
                instance.setDelFlag("0");
                Date now = new Date();
                instance.setCreateTime(now);
                instance.setUpdateTime(now);
                instanceMapper.insert(instance);
                instance.setWorkspacePath(paths.relativeToProfile(paths.skillDir(userKey, instance.getId())));
                instanceMapper.updateById(instance);
            }
            return instance;
        }
    }

    private Map<String, SkillPackageEntry> readZipEntries(MultipartFile file) {
        Map<String, SkillPackageEntry> entries = new LinkedHashMap<>();
        long totalBytes = 0;
        int count = 0;
        try (InputStream in = file.getInputStream(); ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String path = entry.getName().replace('\\', '/');
                if (path.startsWith("/") || hasParentSegment(path)) {
                    throw new ServiceException("技能包包含非法路径：" + path);
                }
                if (path.startsWith("__MACOSX/") || hasHiddenSegment(path)) {
                    continue;
                }
                if (++count > MAX_ZIP_ENTRIES) {
                    throw new ServiceException("技能包文件数量超过 100 个上限");
                }
                String ext = extOf(path);
                if (IMPORT_BINARY_EXTS.contains(ext)) {
                    byte[] bytes = readLimited(zip, MAX_BINARY_FILE_BYTES, "docx 文件不能超过 5MB");
                    totalBytes += bytes.length;
                    if (totalBytes > MAX_ZIP_UNCOMPRESSED_BYTES) {
                        throw new ServiceException("技能包解压后不能超过 5MB");
                    }
                    entries.put(path, new SkillPackageEntry(null, bytes));
                    continue;
                }
                if (!IMPORT_TEXT_EXTS.contains(ext)) {
                    throw new ServiceException("技能包只允许文本文件或 docx，非法文件：" + path);
                }
                byte[] bytes = readLimited(zip, MAX_FILE_BYTES, "单个文本文件不能超过 1MB");
                totalBytes += bytes.length;
                if (totalBytes > MAX_ZIP_UNCOMPRESSED_BYTES) {
                    throw new ServiceException("技能包解压后不能超过 5MB");
                }
                String content = new String(bytes, StandardCharsets.UTF_8);
                if (content.indexOf('\0') >= 0) {
                    throw new ServiceException("技能包包含二进制文件：" + path);
                }
                entries.put(path, new SkillPackageEntry(content, null));
            }
        } catch (IOException e) {
            throw new ServiceException("读取技能包失败：" + e.getMessage());
        }
        if (entries.isEmpty()) {
            throw new ServiceException("技能包为空");
        }
        return entries;
    }

    private static byte[] readLimited(InputStream in, long limit, String errorMessage) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw new ServiceException(errorMessage);
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static boolean hasParentSegment(String path) {
        for (String segment : path.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasHiddenSegment(String path) {
        for (String segment : path.split("/")) {
            if (segment.startsWith(".") && !segment.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static String fileNameOf(String path) {
        int idx = path.lastIndexOf('/');
        return idx >= 0 ? path.substring(idx + 1) : path;
    }

    private static String parentNameOf(String path) {
        int end = path.lastIndexOf('/');
        if (end <= 0) {
            return "";
        }
        int start = path.lastIndexOf('/', end - 1);
        return path.substring(start + 1, end);
    }

    private static String extOf(String path) {
        String name = fileNameOf(path).toLowerCase(Locale.ROOT);
        int idx = name.lastIndexOf('.');
        return idx >= 0 ? name.substring(idx + 1) : "";
    }

    private static String detailContent(AiWorkbenchSkillFile file) {
        if (file.getFileData() == null) {
            return file.getFileContent();
        }
        return "（二进制文件，已保存，约 " + file.getFileData().length + " 字节）";
    }

    /**
     * 保存 skill-crafter 生成的技能。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long saveGeneratedSkill(String userKey, Path sessionDir, String name, String description,
            String content, List<String> files, List<String> requiresMcp) {
        requireGenerateAllowed(userKey);
        String skillName = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (!NAME_PATTERN.matcher(skillName).matches()) {
            throw new ServiceException("技能名不合规：须匹配 ^[a-z0-9][a-z0-9-]{0,63}$");
        }
        String desc = description == null ? "" : description.trim();
        if (desc.isEmpty() || desc.length() > MAX_DESCRIPTION_CHARS) {
            throw new ServiceException("description 须非空且不超过 1024 字符");
        }
        String body = content == null ? "" : content.trim();
        if (body.isEmpty() || body.length() > MAX_CONTENT_CHARS) {
            throw new ServiceException("SKILL.md 正文须非空且不超过 128KB");
        }

        AiWorkbenchSkill existing = findOwnPrivateByName(userKey, skillName);
        if (existing == null && existsPublicName(skillName)) {
            throw new ServiceException("与公开技能同名，请换一个技能名：" + skillName);
        }
        if (existing != null && !"GENERATED".equals(existing.getSource())) {
            throw new ServiceException("与已有技能同名：" + skillName + "，请换一个技能名");
        }
        if (existing != null && PUBLISH_PENDING.equals(existing.getPublishStatus())) {
            throw new ServiceException("技能正在审核中，不能修改：" + skillName);
        }
        if (existing == null) {
            checkPrivateCount(userKey);
        }

        AiWorkbenchSkill skill = existing;
        if (skill == null) {
            skill = new AiWorkbenchSkill();
            skill.setName(skillName);
            skill.setSource("GENERATED");
            skill.setVisibility(VISIBILITY_PRIVATE);
            skill.setOwnerUserKey(userKey);
            skill.setPublishStatus(PUBLISH_NONE);
            skill.setVersion("0.1.0");
            skill.setStatus("active");
            skill.setDelFlag("0");
            skill.setProducesFiles(1);
            skill.setCreateBy(userKey);
            skill.setCreateTime(new Date());
            skill.setDisplayName(skillName);
            skill.setDescription(desc);
            skill.setRequiresMcp(requiresMcp == null ? null : String.join(",", requiresMcp));
            skillMapper.insert(skill);
        } else {
            skill.setDisplayName(skillName);
            skill.setDescription(desc);
            skill.setRequiresMcp(requiresMcp == null ? null : String.join(",", requiresMcp));
            skill.setVisibility(VISIBILITY_PRIVATE);
            skill.setPublishStatus(PUBLISH_NONE);
            skill.setUpdateBy(userKey);
            skill.setUpdateTime(new Date());
            skillMapper.updateById(skill);
        }

        fileMapper.delete(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
            .eq(AiWorkbenchSkillFile::getSkillId, skill.getId()));
        insertFile(skill.getId(), "/SKILL.md", buildFrontmatter(skillName, desc, requiresMcp) + body + "\n", null);

        List<String> fileList = files == null ? List.of() : files;
        if (fileList.size() > MAX_FILES) {
            throw new ServiceException("配套文件数量超过 20 个上限");
        }
        for (String rel : fileList) {
            if (rel == null || rel.isBlank()) {
                continue;
            }
            String normalized = rel.replace('\\', '/');
            if (normalized.startsWith("uploads/") || normalized.equals("uploads")) {
                throw new ServiceException("配套文件不能来自 uploads/ 目录：" + rel);
            }
            Path source = sessionDir.resolve(normalized).normalize();
            if (!source.startsWith(sessionDir)) {
                throw new ServiceException("配套文件路径越出会话目录：" + rel);
            }
            if (!Files.isRegularFile(source)) {
                throw new ServiceException("配套文件不存在：" + rel);
            }
            try {
                String fileName = source.getFileName().toString();
                if (IMPORT_BINARY_EXTS.contains(extOf(fileName))) {
                    throw new ServiceException("生成技能暂不支持二进制文件，请使用 zip 技能包上传：" + rel);
                }
                if (Files.size(source) > MAX_FILE_BYTES) {
                    throw new ServiceException("配套文件超过 1MB 上限：" + rel);
                }
                insertFile(skill.getId(), "/scripts/" + fileName, Files.readString(source, StandardCharsets.UTF_8), null);
            } catch (IOException e) {
                throw new ServiceException("读取配套文件失败：" + rel + "，" + e.getMessage());
            }
        }

        checkPrivateStorage(userKey);
        AiWorkbenchSkillInstance instance = ensureInstance(userKey, skill);
        materialize(userKey, instance, skill);
        return instance.getId();
    }

    /**
     * 重新物化指定技能的所有实例（重命名/内容更新后调用）。
     */
    public void refreshMaterialized(Long skillId) {
        AiWorkbenchSkill skill = skillMapper.selectById(skillId);
        if (skill == null) {
            return;
        }
        for (AiWorkbenchSkillInstance instance : instanceMapper.selectList(
                new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
                    .eq(AiWorkbenchSkillInstance::getSkillId, skillId))) {
            materialize(instance.getUserKey(), instance, skill);
        }
    }

    private AiWorkbenchSkillInstance requireOwnedInstance(Long instanceId, String userKey) {
        AiWorkbenchSkillInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null || !userKey.equals(instance.getUserKey())) {
            throw new ServiceException("技能实例不存在");
        }
        return instance;
    }

    private void materialize(String userKey, AiWorkbenchSkillInstance instance, AiWorkbenchSkill skill) {
        if ("EXTERNAL".equals(skill.getSource())) {
            materializeExternal(userKey, instance, skill);
            return;
        }
        try {
            Path root = paths.ensureSkillDir(userKey, instance.getId());
            List<AiWorkbenchSkillFile> files = fileMapper.selectList(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
                .eq(AiWorkbenchSkillFile::getSkillId, skill.getId()));
            for (AiWorkbenchSkillFile file : files) {
                String rel = file.getFilePath() == null ? "" : file.getFilePath().replace('\\', '/');
                while (rel.startsWith("/")) {
                    rel = rel.substring(1);
                }
                if (rel.isEmpty() || rel.contains("..")) {
                    continue;
                }
                Path target = root.resolve(rel).normalize();
                if (!target.startsWith(root)) {
                    continue;
                }
                Files.createDirectories(target.getParent());
                if (file.getFileData() != null) {
                    Files.write(target, file.getFileData());
                } else {
                    Files.writeString(target, file.getFileContent() == null ? "" : file.getFileContent(),
                        StandardCharsets.UTF_8);
                }
            }
        } catch (IOException e) {
            log.warn("物化工作台技能失败 user={} instance={} skill={}", userKey, instance.getId(), skill.getName(), e);
        }
    }

    /**
     * 外部技能物化：用户技能目录软链接到系统共享目录，避免每个用户复制完整技能包。
     * Windows 无软链接权限时回退为目录复制。
     */
    private void materializeExternal(String userKey, AiWorkbenchSkillInstance instance, AiWorkbenchSkill skill) {
        Path source = externalSkillPath(skill);
        if (source == null) {
            return;
        }
        Path target = paths.skillDir(userKey, instance.getId());
        try {
            Files.createDirectories(target.getParent());
            if (Files.isSymbolicLink(target)) {
                Path current = Files.readSymbolicLink(target).toAbsolutePath().normalize();
                if (current.equals(source)) {
                    return;
                }
                Files.deleteIfExists(target);
            } else if (Files.exists(target)) {
                deleteRecursively(target);
            }
            try {
                Files.createSymbolicLink(target, source);
            } catch (IOException | UnsupportedOperationException e) {
                log.warn("创建外部技能软链接失败，回退复制: user={} skill={} target={}",
                    userKey, skill.getName(), target, e);
                copyDirectory(source, target);
            }
        } catch (IOException e) {
            log.warn("物化外部技能失败 user={} instance={} skill={}", userKey, instance.getId(), skill.getName(), e);
        }
    }

    private Path externalSkillPath(AiWorkbenchSkill skill) {
        String value = skill.getExternalPath();
        if (value == null || value.isBlank()) {
            log.warn("外部技能缺少目录配置: {}", skill.getName());
            return null;
        }
        String rootValue = properties.getExternalSkillsDir();
        if (rootValue == null || rootValue.isBlank()) {
            log.warn("外部技能根目录未配置，跳过: {}", skill.getName());
            return null;
        }
        Path root = Path.of(rootValue).toAbsolutePath().normalize();
        Path dir = Path.of(value).toAbsolutePath().normalize();
        if (!dir.startsWith(root)) {
            log.warn("外部技能目录越出根目录，拒绝使用: skill={} dir={} root={}",
                skill.getName(), dir, root);
            return null;
        }
        try {
            Path realRoot = root.toRealPath();
            Path realDir = dir.toRealPath();
            if (!realDir.startsWith(realRoot)) {
                log.warn("外部技能目录通过软链接越出根目录，拒绝使用: skill={} dir={} root={}",
                    skill.getName(), realDir, realRoot);
                return null;
            }
            dir = realDir;
        } catch (IOException e) {
            log.warn("外部技能目录无法解析: skill={} dir={}", skill.getName(), dir, e);
            return null;
        }
        if (!Files.isDirectory(dir) || !Files.isRegularFile(dir.resolve("SKILL.md"))) {
            log.warn("外部技能目录无效或缺少 SKILL.md: {}", dir);
            return null;
        }
        return dir;
    }

    private static void deleteRecursively(Path target) throws IOException {
        try (Stream<Path> stream = Files.walk(target)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void copyDirectory(Path source, Path target) throws IOException {
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path path : stream.toList()) {
                Path dest = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(dest);
                } else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(path, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private void insertFile(Long skillId, String path, String content, byte[] data) {
        AiWorkbenchSkillFile file = new AiWorkbenchSkillFile();
        file.setSkillId(skillId);
        file.setFilePath(path);
        file.setFileContent(content);
        file.setFileData(data);
        fileMapper.insert(file);
    }

    private static List<String> parseRequiresMcp(String markdown) {
        List<String> result = new ArrayList<>();
        Matcher matcher = REQUIRES_MCP_PATTERN.matcher(markdown == null ? "" : markdown);
        if (!matcher.find()) {
            return result;
        }
        for (String item : matcher.group(1).split(",")) {
            String value = item.trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }

    private static String buildFrontmatter(String name, String description, List<String> requiresMcp) {        StringBuilder sb = new StringBuilder("---\n");
        sb.append("name: ").append(name).append('\n');
        sb.append("description: ").append(description.replace('\n', ' ')).append('\n');
        if (requiresMcp != null && !requiresMcp.isEmpty()) {
            sb.append("requires-mcp: [").append(String.join(", ", requiresMcp)).append("]\n");
        }
        sb.append("---\n\n");
        return sb.toString();
    }

    /**
     * 解析 SKILL.md frontmatter（仅用于内置同步）。
     */
    public static SkillMeta parseMeta(String fallbackName, String markdown) {
        String name = fallbackName;
        Matcher nm = NAME_FRONTMATTER_PATTERN.matcher(markdown);
        if (nm.find() && !nm.group(1).isBlank()) {
            name = nm.group(1).trim();
        }
        String description = "";
        Matcher dm = DESCRIPTION_PATTERN.matcher(markdown);
        if (dm.find()) {
            description = dm.group(1).trim();
        }
        boolean producesFiles = false;
        Matcher pm = PRODUCES_FILES_PATTERN.matcher(markdown);
        if (pm.find()) {
            producesFiles = Boolean.parseBoolean(pm.group(1).toLowerCase(Locale.ROOT));
        }
        return new SkillMeta(name, description, producesFiles);
    }

    public record SkillMeta(String name, String description, boolean producesFiles) {
    }

    private record SkillPackageEntry(String content, byte[] data) {
    }

    private record ExternalFile(String path, byte[] bytes, boolean binary) {
    }

    private record ResolvedSkill(AiWorkbenchSkill skill, AiWorkbenchSkillInstance instance) {
    }

    public record EnabledSkill(Long instanceId, Long skillId, String name, String displayName,
            String description, boolean producesFiles, Path dir) {
    }
}
