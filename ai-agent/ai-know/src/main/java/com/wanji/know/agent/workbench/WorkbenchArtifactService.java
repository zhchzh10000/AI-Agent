package com.wanji.know.agent.workbench;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiAgentArtifact;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.workbench.WorkbenchArtifactView;
import com.wanji.know.mapper.AiAgentArtifactMapper;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作台产物扫描、索引与下载路径解析。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchArtifactService {

    private static final Set<String> EXCLUDED_DIRS = Set.of(
        "uploads", "__pycache__", ".git", "tmp", ".cache", "node_modules", "node-compile-cache", "npm-cache");

    private static final Set<String> EXCLUDED_NAMES = Set.of("data.json", "layout_report.json", "qa.json");

    private static final Set<String> EXCLUDED_EXTS = Set.of(
        "py", "sh", "bat", "cmd", "log", "tmp", "pyc",
        "js", "xml", "html", "htm", "css",
        // 技能中间数据、调试输出不作为可下载产物展示
        "json", "txt");

    private static final Set<String> DOCUMENT_EXTS = Set.of("pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx");

    private static final Set<String> IMAGE_EXTS = Set.of("png", "jpg", "jpeg", "gif", "bmp", "webp", "svg");

    private final AiAgentArtifactMapper artifactMapper;

    private final AiChatSessionMapper sessionMapper;

    private final AiAgentMapper agentMapper;

    private final WorkbenchSessionService sessionService;

    private final WorkbenchPaths paths;

    private final WorkbenchProperties properties;

    public Map<String, Long> snapshot(Path sessionDir) {
        Map<String, Long> result = new HashMap<>();
        if (!Files.isDirectory(sessionDir)) {
            return result;
        }
        try (var walk = Files.walk(sessionDir)) {
            walk.filter(Files::isRegularFile).forEach(file -> {
                try {
                    result.put(relative(sessionDir, file), Files.getLastModifiedTime(file).toMillis());
                } catch (IOException ignored) {
                    // 忽略单个文件读取失败
                }
            });
        } catch (IOException e) {
            log.warn("扫描工作区快照失败: {}", sessionDir, e);
        }
        return result;
    }

    public boolean hasNewArtifacts(Path sessionDir, Map<String, Long> before) {
        if (!Files.isDirectory(sessionDir)) {
            return false;
        }
        try (var walk = Files.walk(sessionDir)) {
            return walk.filter(Files::isRegularFile)
                .filter(file -> !isExcluded(sessionDir, file))
                .anyMatch(file -> {
                    String rel = relative(sessionDir, file);
                    Long previous = before.get(rel);
                    try {
                        return previous == null
                            || previous.longValue() != Files.getLastModifiedTime(file).toMillis();
                    } catch (IOException e) {
                        return true;
                    }
                });
        } catch (IOException e) {
            log.warn("检查工作区新产物失败: {}", sessionDir, e);
            return false;
        }
    }

    public List<WorkbenchArtifactView> scan(String runKey, Long sessionId, Long messageId, String userKey,
            Map<String, Long> before) {        Path sessionDir = paths.sessionDir(userKey, sessionId);
        if (!Files.isDirectory(sessionDir)) {
            return List.of();
        }
        List<Path> candidates = new ArrayList<>();
        try (var walk = Files.walk(sessionDir)) {
            walk.filter(Files::isRegularFile)
                .filter(file -> !isExcluded(sessionDir, file))
                .forEach(candidates::add);
        } catch (IOException e) {
            log.warn("扫描工作区产物失败: {}", sessionDir, e);
            return List.of();
        }
        candidates.sort(Comparator.comparing(path -> relative(sessionDir, path)));

        List<WorkbenchArtifactView> views = new ArrayList<>();
        long totalBytes = 0;
        for (Path file : candidates) {
            if (views.size() >= properties.getMaxArtifactFiles()) {
                log.info("产物数量达到上限 {}，停止扫描", properties.getMaxArtifactFiles());
                break;
            }
            String rel = relative(sessionDir, file);
            long mtime;
            long size;
            try {
                mtime = Files.getLastModifiedTime(file).toMillis();
                size = Files.size(file);
            } catch (IOException e) {
                continue;
            }
            Long previous = before.get(rel);
            if (previous != null && previous == mtime) {
                continue;
            }
            if (totalBytes + size > properties.getMaxArtifactBytes()) {
                log.info("产物总大小达到上限 {}，停止扫描", properties.getMaxArtifactBytes());
                break;
            }
            totalBytes += size;

            AiAgentArtifact artifact = new AiAgentArtifact();
            artifact.setRunKey(runKey);
            artifact.setSessionId(sessionId);
            artifact.setMessageId(messageId);
            artifact.setName(file.getFileName().toString());
            artifact.setRelPath(rel);
            artifact.setMime(mimeOf(file));
            artifact.setSize(size);
            artifact.setAction(previous == null ? "created" : "overwritten");
            artifact.setCreateTime(new Date());
            artifactMapper.insert(artifact);
            views.add(toView(artifact));
        }
        boolean hasDocument = views.stream().anyMatch(view -> isDocumentArtifact(view.getName()));
        if (hasDocument) {
            views.removeIf(view -> isImageArtifact(view.getName()));
        }
        return views;
    }

    public List<WorkbenchArtifactView> list(Long sessionId, String userKey) {
        AiChatSession session = sessionService.requireOwned(sessionId, userKey);
        Path sessionDir = paths.sessionDir(session.getUserKey(), sessionId);
        List<AiAgentArtifact> rows = artifactMapper.selectList(new LambdaQueryWrapper<AiAgentArtifact>()
            .eq(AiAgentArtifact::getSessionId, sessionId)
            .orderByDesc(AiAgentArtifact::getCreateTime));
        List<WorkbenchArtifactView> out = new ArrayList<>();
        Set<String> documentRuns = new HashSet<>();
        for (AiAgentArtifact row : rows) {
            if (row.getRunKey() != null && isDocumentArtifact(row.getName())) {
                documentRuns.add(row.getRunKey());
            }
        }
        for (AiAgentArtifact row : rows) {
            Path file = sessionDir.resolve(row.getRelPath()).normalize();
            if (!file.startsWith(sessionDir) || isExcluded(sessionDir, file)) {
                continue;
            }
            // 同一轮已有 PDF/Office 成品时，图表等图片作为内嵌资源，不再单独展示
            if (row.getRunKey() != null && documentRuns.contains(row.getRunKey())
                && isImageArtifact(row.getName())) {
                continue;
            }
            out.add(toView(row));
        }
        return out;
    }

    public Path resolvePath(Long artifactId, String userKey) {
        AiAgentArtifact artifact = artifactMapper.selectById(artifactId);
        if (artifact == null) {
            throw new ServiceException("产物不存在");
        }
        AiChatSession session = sessionService.requireOwned(artifact.getSessionId(), userKey);
        Path sessionDir = paths.sessionDir(session.getUserKey(), artifact.getSessionId());
        Path file = sessionDir.resolve(artifact.getRelPath()).normalize();
        if (!file.startsWith(sessionDir) || isExcluded(sessionDir, file) || !Files.isRegularFile(file)) {
            throw new ServiceException("产物文件不存在");
        }
        return file;
    }

    public AiAgentArtifact get(Long artifactId, String userKey) {
        AiAgentArtifact artifact = artifactMapper.selectById(artifactId);
        if (artifact == null) {
            throw new ServiceException("产物不存在");
        }
        sessionService.requireOwned(artifact.getSessionId(), userKey);
        return artifact;
    }

    /**
     * 运行前检查磁盘配额。超限时先按最旧产物自动清理，仍不足则返回中文提示。
     */
    public String checkQuota(String userKey, Long sessionId) {
        if (userKey == null || sessionId == null) {
            return null;
        }
        long sessionLimit = properties.getMaxSessionDiskBytes();
        long userLimit = properties.getMaxUserDiskBytes();
        long sessionBytes = directorySize(paths.sessionDir(userKey, sessionId));
        if (sessionLimit > 0 && sessionBytes > sessionLimit) {
            sessionBytes = trimSession(userKey, sessionId, sessionBytes, sessionLimit * 9 / 10);
            if (sessionBytes > sessionLimit) {
                return "当前会话工作区占用 " + humanSize(sessionBytes) + "，超过上限 " + humanSize(sessionLimit)
                    + "。请新建会话后继续。";
            }
        }
        if (userLimit > 0) {
            long userBytes = directorySize(paths.userRoot(userKey));
            if (userBytes > userLimit) {
                userBytes = trimUserArtifacts(userKey, userBytes, userLimit * 9 / 10);
                if (userBytes > userLimit) {
                    return "当前账号工作区占用 " + humanSize(userBytes) + "，超过上限 " + humanSize(userLimit)
                        + "。请清理历史会话产物后重试。";
                }
            }
        }
        return null;
    }

    /**
     * GENERAL 工作模式配额：使用独立配额，只允许清理超过 30 天的产物；
     * 30 天内产物不得被自动删除，仍超限则返回错误。
     */
    public String checkGeneralQuota(String userKey, Long sessionId, Long sessionLimit, Long userLimit) {
        if (userKey == null || sessionId == null) {
            return null;
        }
        long sLimit = sessionLimit == null ? properties.getMaxSessionDiskBytes() : sessionLimit;
        long uLimit = userLimit == null ? properties.getMaxUserDiskBytes() : userLimit;
        long sessionBytes = directorySize(paths.sessionDir(userKey, sessionId));
        if (sLimit > 0 && sessionBytes > sLimit) {
            sessionBytes = trimGeneralSession(userKey, sessionId, sessionBytes, sLimit * 9 / 10);
            if (sessionBytes > sLimit) {
                return "当前会话工作区占用 " + humanSize(sessionBytes) + "，超过工作模式上限 "
                        + humanSize(sLimit) + "；30 天内审计产物不可自动清理，请新建会话或联系管理员。";
            }
        }
        if (uLimit > 0) {
            long userBytes = generalUserBytes(userKey);
            if (userBytes > uLimit) {
                userBytes = trimGeneralUser(userKey, userBytes, uLimit * 9 / 10);
                if (userBytes > uLimit) {
                    return "当前账号工作区占用 " + humanSize(userBytes) + "，超过工作模式上限 "
                            + humanSize(uLimit) + "；30 天内审计产物不可自动清理，请清理历史会话后重试。";
                }
            }
        }
        return null;
    }

    private long generalUserBytes(String userKey) {
        List<AiChatSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
            .eq(AiChatSession::getUserKey, userKey)
            .eq(AiChatSession::getSource, WorkbenchSessionService.SOURCE)
            .and(w -> w.isNull(AiChatSession::getDeleted).or().eq(AiChatSession::getDeleted, 0L)));
        long total = 0;
        for (AiChatSession session : sessions) {
            AiAgent agent = session.getAgentId() == null ? null : agentMapper.selectById(session.getAgentId());
            if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
                total += directorySize(paths.sessionDir(userKey, session.getId()));
            }
        }
        return total;
    }

    private long trimGeneralSession(String userKey, Long sessionId, long currentBytes, long targetBytes) {
        Date cutoff = new Date(System.currentTimeMillis() - 30L * 86_400_000L);
        int removed = 0;
        while (currentBytes > targetBytes) {
            List<AiAgentArtifact> rows = artifactMapper.selectList(new LambdaQueryWrapper<AiAgentArtifact>()
                .eq(AiAgentArtifact::getSessionId, sessionId)
                .lt(AiAgentArtifact::getCreateTime, cutoff)
                .orderByAsc(AiAgentArtifact::getCreateTime)
                .last("LIMIT 200"));
            if (rows.isEmpty()) {
                break;
            }
            boolean progress = false;
            for (AiAgentArtifact row : rows) {
                if (currentBytes <= targetBytes) {
                    break;
                }
                long size = removeArtifact(row, userKey);
                if (size >= 0) {
                    currentBytes -= size;
                    removed++;
                    progress = true;
                }
            }
            if (!progress) {
                break;
            }
        }
        if (removed > 0) {
            log.info("GENERAL 会话超配额，清理 {} 个超过30天的旧产物 sessionId={}", removed, sessionId);
        }
        return currentBytes;
    }

    private long trimGeneralUser(String userKey, long currentBytes, long targetBytes) {
        Date cutoff = new Date(System.currentTimeMillis() - 30L * 86_400_000L);
        List<AiChatSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
            .eq(AiChatSession::getUserKey, userKey)
            .eq(AiChatSession::getSource, WorkbenchSessionService.SOURCE)
            .and(w -> w.isNull(AiChatSession::getDeleted).or().eq(AiChatSession::getDeleted, 0L)));
        if (sessions.isEmpty()) {
            return currentBytes;
        }
        List<Long> sessionIds = new ArrayList<>();
        for (AiChatSession session : sessions) {
            AiAgent agent = session.getAgentId() == null ? null : agentMapper.selectById(session.getAgentId());
            if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
                sessionIds.add(session.getId());
            }
        }
        if (sessionIds.isEmpty()) {
            return currentBytes;
        }
        int removed = 0;
        while (currentBytes > targetBytes) {
            List<AiAgentArtifact> rows = artifactMapper.selectList(new LambdaQueryWrapper<AiAgentArtifact>()
                .in(AiAgentArtifact::getSessionId, sessionIds)
                .lt(AiAgentArtifact::getCreateTime, cutoff)
                .orderByAsc(AiAgentArtifact::getCreateTime)
                .last("LIMIT 200"));
            if (rows.isEmpty()) {
                break;
            }
            boolean progress = false;
            for (AiAgentArtifact row : rows) {
                if (currentBytes <= targetBytes) {
                    break;
                }
                long size = removeArtifact(row, userKey);
                if (size >= 0) {
                    currentBytes -= size;
                    removed++;
                    progress = true;
                }
            }
            if (!progress) {
                break;
            }
        }
        if (removed > 0) {
            log.info("GENERAL 用户超配额，清理 {} 个超过30天的旧产物 user={}", removed, userKey);
        }
        return currentBytes;
    }

    /**
     * 删除超过保留期的产物索引与磁盘文件。
     */
    public int cleanupExpiredArtifacts(int days) {
        if (days <= 0) {
            return 0;
        }
        Date cutoff = new Date(System.currentTimeMillis() - days * 86_400_000L);
        int total = 0;
        while (true) {
            List<AiAgentArtifact> rows = artifactMapper.selectList(new LambdaQueryWrapper<AiAgentArtifact>()
                .lt(AiAgentArtifact::getCreateTime, cutoff)
                .orderByAsc(AiAgentArtifact::getCreateTime)
                .last("LIMIT 500"));
            if (rows.isEmpty()) {
                break;
            }
            boolean progress = false;
            for (AiAgentArtifact row : rows) {
                AiChatSession session = sessionMapper.selectById(row.getSessionId());
                if (session == null) {
                    artifactMapper.deleteById(row.getId());
                    total++;
                    progress = true;
                    continue;
                }
                AiAgent agent = session.getAgentId() == null ? null : agentMapper.selectById(session.getAgentId());
                if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
                    // GENERAL 工作模式由独立 30 天清理任务处理
                    continue;
                }
                if (removeArtifact(row, session.getUserKey()) >= 0) {
                    total++;
                    progress = true;
                }
            }
            if (!progress) {
                break;
            }
        }
        if (total > 0) {
            log.info("工作台产物清理完成：删除 {} 个文件，保留期 {} 天", total, days);
        }
        return total;
    }

    private long trimSession(String userKey, Long sessionId, long currentBytes, long targetBytes) {
        List<AiAgentArtifact> rows = artifactMapper.selectList(new LambdaQueryWrapper<AiAgentArtifact>()
            .eq(AiAgentArtifact::getSessionId, sessionId)
            .orderByAsc(AiAgentArtifact::getCreateTime));
        int removed = 0;
        for (AiAgentArtifact row : rows) {
            if (currentBytes <= targetBytes) {
                break;
            }
            long size = removeArtifact(row, userKey);
            if (size >= 0) {
                currentBytes -= size;
                removed++;
            }
        }
        if (removed > 0) {
            log.info("会话 {} 产物超配额，自动清理 {} 个旧产物", sessionId, removed);
        }
        return directorySize(paths.sessionDir(userKey, sessionId));
    }

    private long trimUserArtifacts(String userKey, long currentBytes, long targetBytes) {
        List<AiChatSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
            .eq(AiChatSession::getUserKey, userKey));
        if (sessions.isEmpty()) {
            return directorySize(paths.userRoot(userKey));
        }
        List<Long> sessionIds = new ArrayList<>();
        for (AiChatSession session : sessions) {
            sessionIds.add(session.getId());
        }
        int removed = 0;
        while (currentBytes > targetBytes) {
            List<AiAgentArtifact> rows = artifactMapper.selectList(new LambdaQueryWrapper<AiAgentArtifact>()
                .in(AiAgentArtifact::getSessionId, sessionIds)
                .orderByAsc(AiAgentArtifact::getCreateTime)
                .last("LIMIT 500"));
            if (rows.isEmpty()) {
                break;
            }
            boolean progress = false;
            for (AiAgentArtifact row : rows) {
                if (currentBytes <= targetBytes) {
                    break;
                }
                long size = removeArtifact(row, userKey);
                if (size >= 0) {
                    currentBytes -= size;
                    removed++;
                    progress = true;
                }
            }
            if (!progress) {
                break;
            }
        }
        if (removed > 0) {
            log.info("用户 {} 工作区超配额，自动清理 {} 个旧产物", userKey, removed);
        }
        return directorySize(paths.userRoot(userKey));
    }

    private long removeArtifact(AiAgentArtifact artifact, String userKey) {
        if (artifact.getRelPath() == null) {
            artifactMapper.deleteById(artifact.getId());
            return 0;
        }
        Path sessionDir = paths.sessionDir(userKey, artifact.getSessionId());
        Path file = sessionDir.resolve(artifact.getRelPath()).normalize();
        long size = 0;
        try {
            if (file.startsWith(sessionDir) && Files.isRegularFile(file)) {
                size = Files.size(file);
                Files.delete(file);
            }
        } catch (IOException e) {
            log.warn("删除产物文件失败 artifactId={} file={}: {}", artifact.getId(), file, e.getMessage());
            return -1;
        }
        artifactMapper.deleteById(artifact.getId());
        return size;
    }

    private static long directorySize(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        long[] total = {0};
        try (var walk = Files.walk(dir)) {
            walk.filter(Files::isRegularFile).forEach(file -> {
                try {
                    total[0] += Files.size(file);
                } catch (IOException ignored) {
                    // 忽略单个文件大小读取失败
                }
            });
        } catch (IOException e) {
            log.warn("统计工作区大小失败: {}", dir, e);
        }
        return total[0];
    }

    private static String humanSize(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) {
            return String.format(java.util.Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024 * 1024));
        }
        if (bytes >= 1024L * 1024) {
            return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
        }
        if (bytes >= 1024L) {
            return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return bytes + " B";
    }

    private WorkbenchArtifactView toView(AiAgentArtifact artifact) {
        return WorkbenchArtifactView.builder()
            .id(artifact.getId())
            .messageId(artifact.getMessageId())
            .name(artifact.getName())
            .accessUrl("/know/agent/workbench/artifacts/" + artifact.getId())
            .type(artifact.getMime() != null && artifact.getMime().startsWith("image/") ? "image" : "file")
            .size(artifact.getSize())
            .action(artifact.getAction())
            .createTime(artifact.getCreateTime())
            .build();
    }

    private static boolean isDocumentArtifact(String fileName) {
        return DOCUMENT_EXTS.contains(extOf(fileName));
    }

    private static boolean isImageArtifact(String fileName) {
        return IMAGE_EXTS.contains(extOf(fileName));
    }

    private static String extOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 ? fileName.substring(dot + 1).toLowerCase() : "";
    }

    private static boolean isExcluded(Path root, Path file) {
        Path relative = root.relativize(file);
        for (Path segment : relative) {
            String name = segment.toString();
            if (EXCLUDED_DIRS.contains(name) || name.startsWith(".") || name.startsWith("%")
                || name.startsWith("pdf-qa") || name.startsWith("ms-playwright")) {
                return true;
            }
        }
        String fileName = file.getFileName().toString();
        String lowerName = fileName.toLowerCase();
        if (EXCLUDED_NAMES.contains(fileName) || fileName.startsWith(".") || fileName.startsWith("tmp_")) {
            return true;
        }
        // 技能生成的中间数据/QA 文件不作为产物
        if (lowerName.startsWith("data") && lowerName.endsWith(".json")) {
            return true;
        }
        if (lowerName.endsWith("_data.json") || lowerName.contains("_qa_")
            || lowerName.endsWith("_qa.txt") || lowerName.contains("_img_check")
            || lowerName.contains("_dump")) {
            return true;
        }
        int dot = fileName.lastIndexOf('.');
        if (dot > 0 && EXCLUDED_EXTS.contains(fileName.substring(dot + 1).toLowerCase())) {
            return true;
        }
        return false;
    }

    private static String relative(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private static String mimeOf(Path file) {
        try {
            String mime = Files.probeContentType(file);
            if (mime != null) {
                return mime;
            }
        } catch (IOException ignored) {
            // fallback
        }
        String name = file.getFileName().toString().toLowerCase();
        if (name.endsWith(".xlsx")) {
            return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        if (name.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        if (name.endsWith(".pptx")) {
            return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        }
        if (name.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (name.endsWith(".png")) {
            return "image/png";
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        return "application/octet-stream";
    }
}
