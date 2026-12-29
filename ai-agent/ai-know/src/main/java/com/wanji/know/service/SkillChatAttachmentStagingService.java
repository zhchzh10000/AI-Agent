package com.wanji.know.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.file.FileUploadUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * 技能/智能伙伴对话附件：从 {@code profile/upload} 拷贝到用户工作区
 * {@code users/{user}/.sessions/{sessionId}/attachments/}，产出写入 {@code users/{user}/outputs/}（与 {@code .sessions} 同级，不按 session 分目录）。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SkillChatAttachmentStagingService {

    private static final String SESSIONS_DIR = ".sessions";
    private static final String ATTACHMENTS_SUBDIR = "attachments";
    private static final String OUTPUTS_SUBDIR = "outputs";
    private static final String ADHOC_SESSION = "_adhoc";

    private final ISkillWorkspaceService skillWorkspaceService;

    /**
     * 将前端 attachmentUrls 落盘到 sandbox，返回 sandbox 内绝对路径列表。
     *
     * @param instanceId 保留参数（日志用）；路径解析不依赖技能实例
     */
    public List<String> stageAttachmentUrls(String username, Long instanceId, Long sessionId,
            List<String> rawUrls) {
        if (CollUtil.isEmpty(rawUrls)) {
            return List.of();
        }
        if (StrUtil.isBlank(username)) {
            throw new ServiceException("用户无效，无法落盘附件");
        }
        Path attachmentsDir = resolveSessionAttachmentsDir(username, instanceId, sessionId);
        Path outputsDir = resolveUserOutputsDir(username);
        try {
            Files.createDirectories(attachmentsDir);
            Files.createDirectories(outputsDir);
        } catch (IOException e) {
            throw new ServiceException("创建会话附件目录失败：" + e.getMessage());
        }

        Path sandboxRoot = resolveUserSandboxRoot(username).normalize();
        List<String> staged = new ArrayList<>();
        for (String raw : rawUrls) {
            if (StrUtil.isBlank(raw)) {
                continue;
            }
            Path source = resolveUploadUrlToProfileAbsolutePath(raw.trim());
            Path normSource = source.toAbsolutePath().normalize();
            if (!Files.isRegularFile(normSource)) {
                throw new ServiceException("附件不存在或不是文件：" + raw);
            }
            ensureUnderProfile(normSource);
            if (normSource.startsWith(attachmentsDir.normalize())) {
                staged.add(normSource.toString());
                log.info("技能会话附件已在 sandbox 内 user={} instanceId={} sessionId={} path={}",
                        username, instanceId, sessionId, normSource);
                continue;
            }
            if (normSource.startsWith(sandboxRoot)) {
                Path rel = sandboxRoot.relativize(normSource);
                String relPosix = rel.toString().replace('\\', '/');
                if ((relPosix.startsWith(SESSIONS_DIR + "/") || relPosix.startsWith(OUTPUTS_SUBDIR + "/"))
                        && !relPosix.contains("..")) {
                    staged.add(normSource.toString());
                    log.info("技能会话附件已在 sandbox 其他位置 user={} path={}", username, normSource);
                    continue;
                }
            }
            Path target = copyIntoAttachmentsDir(normSource, attachmentsDir);
            staged.add(target.toString());
            log.info("技能会话附件已落盘 user={} instanceId={} sessionId={} source={} target={}",
                    username, instanceId, sessionId, normSource, target);
        }
        return staged;
    }

    public String resolveSessionAttachmentsDirAbs(String username, Long instanceId, Long sessionId) {
        return resolveSessionAttachmentsDir(username, instanceId, sessionId).toString();
    }

    /** 用户级产出目录（不按 sessionId 分目录）；{@code instanceId}/{@code sessionId} 参数保留兼容，不参与路径解析。 */
    public String resolveSessionOutputsDirAbs(String username, Long instanceId, Long sessionId) {
        return resolveUserOutputsDir(username).toString();
    }

    /** 确保用户级 {@code outputs/} 存在。 */
    public void ensureSessionOutputsDir(String username, Long instanceId, Long sessionId) {
        if (StrUtil.isBlank(username)) {
            return;
        }
        Path outputsDir = resolveUserOutputsDir(username);
        try {
            Files.createDirectories(outputsDir);
        } catch (IOException e) {
            throw new ServiceException("创建会话产出目录失败：" + e.getMessage());
        }
    }

    /**
     * 将上传资源的 Web/API 片段路径转为 {@link WanjiConfig#getProfile()} 下绝对磁盘路径。
     */
    public Path resolveUploadUrlToProfileAbsolutePath(String raw) {
        if (StrUtil.isBlank(raw)) {
            throw new ServiceException("附件路径为空");
        }
        String input = raw.trim();
        Path profileBase = Paths.get(WanjiConfig.getProfile()).toAbsolutePath().normalize();
        Path cand = Paths.get(input);
        if (cand.isAbsolute() && cand.normalize().startsWith(profileBase)) {
            return cand.normalize();
        }
        String virtualPath = input;
        if (virtualPath.startsWith("http://") || virtualPath.startsWith("https://")) {
            virtualPath = URI.create(virtualPath).getRawPath();
            if (StrUtil.isBlank(virtualPath)) {
                throw new ServiceException("附件 URL 无效：" + raw);
            }
        }
        virtualPath = virtualPath.trim().replace('\\', '/');
        virtualPath = stripFrontendGatewayPathPrefix(virtualPath);
        if (!virtualPath.startsWith("/")) {
            virtualPath = "/" + virtualPath;
        }
        Path abs = FileUploadUtils.getRealPath(virtualPath);
        Path norm = abs.toAbsolutePath().normalize();
        if (!norm.startsWith(profileBase)) {
            throw new ServiceException("附件不在用户存储目录内，拒绝落盘：" + raw);
        }
        return norm;
    }

    /** 会话附件/产出始终落在用户工作区根下，不按 {@code skills/{instanceId}/} 分子目录。 */
    private Path resolveUserSandboxRoot(String username) {
        return Paths.get(skillWorkspaceService.resolveUserWorkspaceRootAbsolutePath(username));
    }

    /** 会话附件按 sessionId 分目录；不按技能实例分目录。 */
    private Path resolveSessionAttachmentsDir(String username, Long instanceId, Long sessionId) {
        return resolveSessionSubDir(username, instanceId, sessionId, ATTACHMENTS_SUBDIR);
    }

    /** 用户级产出：{@code users/{user}/outputs/}，与 {@code .sessions} 同级，所有会话共用。 */
    private Path resolveUserOutputsDir(String username) {
        return resolveUserSandboxRoot(username)
                .resolve(OUTPUTS_SUBDIR)
                .normalize();
    }

    private Path resolveSessionSubDir(String username, Long instanceId, Long sessionId, String subDir) {
        String sessionKey = sessionId != null ? String.valueOf(sessionId) : ADHOC_SESSION;
        return resolveUserSandboxRoot(username)
                .resolve(SESSIONS_DIR)
                .resolve(sessionKey)
                .resolve(subDir)
                .normalize();
    }

    private void ensureUnderProfile(Path file) {
        Path profileBase = Paths.get(WanjiConfig.getProfile()).toAbsolutePath().normalize();
        if (!file.normalize().startsWith(profileBase)) {
            throw new ServiceException("附件路径非法");
        }
    }

    private Path copyIntoAttachmentsDir(Path source, Path attachmentsDir) throws ServiceException {
        String originalName = source.getFileName().toString();
        String safeName = sanitizeFileName(originalName);
        Path target = attachmentsDir.resolve(safeName).normalize();
        ensureUnderSessionAttachmentsDir(attachmentsDir, target);
        if (Files.exists(target)) {
            int dot = safeName.lastIndexOf('.');
            String stem = dot > 0 ? safeName.substring(0, dot) : safeName;
            String ext = dot > 0 ? safeName.substring(dot) : "";
            safeName = stem + "_" + System.currentTimeMillis() + ext;
            target = attachmentsDir.resolve(safeName).normalize();
            ensureUnderSessionAttachmentsDir(attachmentsDir, target);
        }
        try {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ServiceException("拷贝附件到工作区失败：" + e.getMessage());
        }
        return target.toAbsolutePath().normalize();
    }

    private static void ensureUnderSessionAttachmentsDir(Path attachmentsDir, Path target) {
        if (!target.normalize().startsWith(attachmentsDir.normalize())) {
            throw new ServiceException("附件目标路径非法");
        }
    }

    private static String sanitizeFileName(String name) {
        if (StrUtil.isBlank(name)) {
            return "attachment_" + System.currentTimeMillis();
        }
        String cleaned = name.replace('\\', '/');
        int slash = cleaned.lastIndexOf('/');
        if (slash >= 0) {
            cleaned = cleaned.substring(slash + 1);
        }
        cleaned = cleaned.replaceAll("[\\x00-\\x1f\\x7f]", "").trim();
        if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
            return "attachment_" + System.currentTimeMillis();
        }
        if (cleaned.length() > 200) {
            int dot = cleaned.lastIndexOf('.');
            if (dot > 0 && dot > cleaned.length() - 20) {
                String ext = cleaned.substring(dot);
                cleaned = cleaned.substring(0, 200 - ext.length()) + ext;
            } else {
                cleaned = cleaned.substring(0, 200);
            }
        }
        return cleaned;
    }

    private static String stripFrontendGatewayPathPrefix(String pathWithSlash) {
        String p = pathWithSlash;
        final String[] prefixes = new String[] { "/prod-api", "/stage-api", "/dev-api" };
        for (String g : prefixes) {
            if (p.startsWith(g + "/")) {
                return p.substring(g.length());
            }
            if (p.equals(g)) {
                return "";
            }
        }
        return p;
    }
}
