package com.wanji.know.agent.workbench;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.common.config.WanjiConfig;
import com.wanji.know.domain.AiAgentArtifact;
import com.wanji.know.domain.AiAgentRun;
import com.wanji.know.domain.AiAgentRunStep;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatFeedback;
import com.wanji.know.domain.AiChatKbSupplement;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatMessageVersion;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.mapper.AiAgentArtifactMapper;
import com.wanji.know.mapper.AiAgentRunMapper;
import com.wanji.know.mapper.AiAgentRunStepMapper;
import com.wanji.know.mapper.AiChatAttachmentMapper;
import com.wanji.know.mapper.AiChatFeedbackMapper;
import com.wanji.know.mapper.AiChatKbSupplementMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatMessageVersionMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 工作台运行数据保留期清理。
 * <p>步骤明细按 {@code run-step-retention-days} 清理，清理前把对应消息标记为“明细已归档”；
 * 运行主记录按 {@code run-retention-days} 清理。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchDataRetentionService {

    private static final int BATCH_SIZE = 5000;

    private final AiAgentRunStepMapper stepMapper;

    private final AiAgentRunMapper runMapper;

    private final AiChatMessageMapper messageMapper;

    private final WorkbenchProperties properties;

    private final WorkbenchArtifactService artifactService;

    private final AiChatSessionMapper sessionMapper;

    private final AiChatAttachmentMapper attachmentMapper;

    private final AiAgentArtifactMapper artifactMapper;

    private final AiChatFeedbackMapper feedbackMapper;

    private final AiChatMessageVersionMapper messageVersionMapper;

    private final AiChatKbSupplementMapper kbSupplementMapper;

    private final AiWorkbenchSkillInstanceMapper skillInstanceMapper;

    private final WorkbenchPaths paths;

    @Value("${ai.chat.general.work-audit-retention-days:30}")
    private int generalWorkAuditRetentionDays;

    @Scheduled(cron = "${wanji.agent.workbench.retention-cron:0 20 3 * * ?}")
    public void cleanup() {
        cleanupSteps();
        cleanupRuns();
        cleanupArtifacts();
        purgeDeletedSessions();
        cleanupRemovedSkillInstances();
        cleanupToolCaches();
        cleanupGeneralWorkData();
    }

    /**
     * 清理工作区 .tool_cache 中超过保留期的工具完整输出。
     */
    private void cleanupToolCaches() {
        int days = properties.getToolOutput().getRetentionDays();
        String profile = WanjiConfig.getProfile();
        if (days <= 0 || profile == null || profile.isBlank()) {
            return;
        }
        Path usersRoot = Path.of(profile, "workbench-workspace", "users")
            .toAbsolutePath().normalize();
        if (!Files.isDirectory(usersRoot)) {
            return;
        }
        long cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L;
        try (var users = Files.list(usersRoot)) {
            users.filter(Files::isDirectory).forEach(user -> {
                Path sessions = user.resolve("sessions");
                if (!Files.isDirectory(sessions)) {
                    return;
                }
                try (var sessionDirs = Files.list(sessions)) {
                    sessionDirs.filter(Files::isDirectory).forEach(session -> {
                        Path cache = session.resolve(".tool_cache");
                        if (!Files.isDirectory(cache)) {
                            return;
                        }
                        try (var cacheFiles = Files.walk(cache)) {
                            cacheFiles.filter(Files::isRegularFile)
                                .filter(file -> {
                                    try {
                                        return Files.getLastModifiedTime(file).toMillis() < cutoff;
                                    } catch (IOException e) {
                                        return false;
                                    }
                                })
                                .forEach(file -> {
                                    try {
                                        Files.deleteIfExists(file);
                                    } catch (IOException ignored) {
                                        // 下轮再清理
                                    }
                                });
                        } catch (IOException ignored) {
                            // 下轮再清理
                        }
                    });
                } catch (IOException ignored) {
                    // 下轮再清理
                }
            });
        } catch (IOException ignored) {
            // 下轮再清理
        }
    }

    /**
     * GENERAL 工作模式独立保留：会话及其消息、运行、步骤、产物满 30 天后物理删除。
     */
    private void cleanupGeneralWorkData() {
        int days = Math.max(30, generalWorkAuditRetentionDays);
        Date cutoff = cutoff(days);
        int purged = 0;
        try {
            while (true) {
                List<AiChatSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
                    .eq(AiChatSession::getSource, WorkbenchSessionService.SOURCE)
                    .inSql(AiChatSession::getAgentId,
                        "SELECT id FROM ai_agent WHERE agent_type = 'GENERAL'")
                    .lt(AiChatSession::getCreateTime, cutoff)
                    .last("LIMIT 20"));
                if (sessions.isEmpty()) {
                    break;
                }
                boolean progress = false;
                for (AiChatSession session : sessions) {
                    try {
                        purgeSession(session);
                        purged++;
                        progress = true;
                    } catch (Exception e) {
                        log.warn("清理 GENERAL 工作会话失败 sessionId={}: {}", session.getId(), e.getMessage());
                    }
                }
                if (!progress) {
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("GENERAL 工作数据清理失败: {}", e.getMessage());
        }
        if (purged > 0) {
            log.info("GENERAL 工作数据清理完成：{} 个会话，保留期 {} 天", purged, days);
        }
    }

    /**
     * 清理超过保留期的 removed 技能实例及其磁盘物化目录。
     */
    private void cleanupRemovedSkillInstances() {
        int days = properties.getRemovedSkillInstanceRetentionDays();
        if (days <= 0) {
            return;
        }
        Date cutoff = cutoff(days);
        int total = 0;
        try {
            while (true) {
                List<AiWorkbenchSkillInstance> batch = skillInstanceMapper.selectList(
                    new LambdaQueryWrapper<AiWorkbenchSkillInstance>()
                        .eq(AiWorkbenchSkillInstance::getStatus, "removed")
                        .lt(AiWorkbenchSkillInstance::getUpdateTime, cutoff)
                        .last("LIMIT " + BATCH_SIZE));
                if (batch.isEmpty()) {
                    break;
                }
                for (AiWorkbenchSkillInstance instance : batch) {
                    deleteWorkspaceDir(paths.skillDir(instance.getUserKey(), instance.getId()));
                    skillInstanceMapper.hardDeleteById(instance.getId());
                    total++;
                }
            }
            if (total > 0) {
                log.info("removed 技能实例清理完成：{} 个，保留期 {} 天", total, days);
            }
        } catch (Exception e) {
            log.warn("removed 技能实例清理失败（已清理 {} 个）: {}", total, e.getMessage());
        }
    }

    private void cleanupArtifacts() {
        try {
            artifactService.cleanupExpiredArtifacts(properties.getArtifactRetentionDays());
        } catch (Exception e) {
            log.warn("工作台产物清理失败: {}", e.getMessage());
        }
    }

    private void cleanupSteps() {
        int days = properties.getRunStepRetentionDays();
        if (days <= 0) {
            return;
        }
        Date cutoff = cutoff(days);
        int totalDeleted = 0;
        try {
            while (true) {
                List<AiAgentRunStep> batch = stepMapper.selectList(new LambdaQueryWrapper<AiAgentRunStep>()
                    .select(AiAgentRunStep::getId, AiAgentRunStep::getMessageId)
                    .lt(AiAgentRunStep::getCreateTime, cutoff)
                    .notInSql(AiAgentRunStep::getSessionId,
                        "SELECT s.id FROM ai_chat_session s JOIN ai_agent a ON a.id = s.agent_id WHERE a.agent_type = 'GENERAL'")
                    .last("LIMIT " + BATCH_SIZE));
                if (batch.isEmpty()) {
                    break;
                }
                Set<Long> messageIds = new LinkedHashSet<>();
                List<Long> stepIds = new ArrayList<>(batch.size());
                for (AiAgentRunStep step : batch) {
                    stepIds.add(step.getId());
                    if (step.getMessageId() != null) {
                        messageIds.add(step.getMessageId());
                    }
                }
                markMessagesArchived(messageIds);
                totalDeleted += stepMapper.deleteBatchIds(stepIds);
            }
            if (totalDeleted > 0) {
                log.info("工作台步骤明细清理完成：删除 {} 条，保留期 {} 天", totalDeleted, days);
            }
        } catch (Exception e) {
            log.warn("工作台步骤明细清理失败（已清理 {} 条）: {}", totalDeleted, e.getMessage());
        }
    }

    private void markMessagesArchived(Set<Long> messageIds) {
        if (messageIds.isEmpty()) {
            return;
        }
        List<Long> ids = new ArrayList<>(messageIds);
        for (int from = 0; from < ids.size(); from += 500) {
            List<Long> chunk = ids.subList(from, Math.min(ids.size(), from + 500));
            messageMapper.update(null, new LambdaUpdateWrapper<AiChatMessage>()
                .in(AiChatMessage::getId, chunk)
                .set(AiChatMessage::getWorkStepsCleaned, 1));
        }
    }

    private void cleanupRuns() {
        int days = properties.getRunRetentionDays();
        if (days <= 0) {
            return;
        }
        Date cutoff = cutoff(days);
        try {
            int deleted = runMapper.delete(new LambdaQueryWrapper<AiAgentRun>()
                .lt(AiAgentRun::getCreateTime, cutoff)
                .in(AiAgentRun::getStatus, List.of("DONE", "CANCELLED", "FAILED"))
                .notInSql(AiAgentRun::getAgentId,
                    "SELECT id FROM ai_agent WHERE agent_type = 'GENERAL'"));
            if (deleted > 0) {
                log.info("工作台运行记录清理完成：删除 {} 条，保留期 {} 天", deleted, days);
            }
        } catch (Exception e) {
            log.warn("工作台运行记录清理失败: {}", e.getMessage());
        }
    }

    private static Date cutoff(int days) {
        return new Date(System.currentTimeMillis() - Math.max(1, days) * 86_400_000L);
    }

    /**
     * 彻底清理超过保留期的软删除工作台会话：消息、附件、运行、产物与工作区文件。
     */
    private void purgeDeletedSessions() {
        int days = properties.getDeletedSessionRetentionDays();
        if (days <= 0) {
            return;
        }
        long cutoffMillis = System.currentTimeMillis() - Math.max(1, days) * 86_400_000L;
        int purged = 0;
        try {
            while (true) {
                List<AiChatSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
                    .eq(AiChatSession::getSource, WorkbenchSessionService.SOURCE)
                    .gt(AiChatSession::getDeleted, 0L)
                    .lt(AiChatSession::getDeleted, cutoffMillis)
                    .notInSql(AiChatSession::getAgentId,
                        "SELECT id FROM ai_agent WHERE agent_type = 'GENERAL'")
                    .last("LIMIT 20"));
                if (sessions.isEmpty()) {
                    break;
                }
                boolean progress = false;
                for (AiChatSession session : sessions) {
                    try {
                        purgeSession(session);
                        purged++;
                        progress = true;
                    } catch (Exception e) {
                        log.warn("清理软删除会话失败 sessionId={}: {}", session.getId(), e.getMessage());
                    }
                }
                if (!progress) {
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("软删除会话清理失败: {}", e.getMessage());
        }
        if (purged > 0) {
            log.info("软删除工作台会话清理完成：{} 个，保留期 {} 天", purged, days);
        }
    }

    private void purgeSession(AiChatSession session) {
        Long sessionId = session.getId();
        List<Long> messageIds = messageMapper.selectList(new LambdaQueryWrapper<AiChatMessage>()
                .select(AiChatMessage::getId)
                .eq(AiChatMessage::getSessionId, sessionId))
            .stream()
            .map(AiChatMessage::getId)
            .toList();

        List<AiChatAttachment> attachments = attachmentMapper.selectList(
            new LambdaQueryWrapper<AiChatAttachment>().eq(AiChatAttachment::getSessionId, sessionId));
        Set<String> attachmentPaths = new LinkedHashSet<>();
        for (AiChatAttachment attachment : attachments) {
            if (attachment.getFilePath() != null && !attachment.getFilePath().isBlank()) {
                attachmentPaths.add(attachment.getFilePath());
            }
        }

        deleteByMessageIds(messageIds, chunk -> feedbackMapper.delete(new LambdaQueryWrapper<AiChatFeedback>()
            .in(AiChatFeedback::getMessageId, chunk)));
        deleteByMessageIds(messageIds, chunk -> messageVersionMapper.delete(
            new LambdaQueryWrapper<AiChatMessageVersion>().in(AiChatMessageVersion::getMessageId, chunk)));
        kbSupplementMapper.delete(new LambdaQueryWrapper<AiChatKbSupplement>()
            .eq(AiChatKbSupplement::getSessionId, sessionId));
        attachmentMapper.delete(new LambdaQueryWrapper<AiChatAttachment>()
            .eq(AiChatAttachment::getSessionId, sessionId));
        artifactMapper.delete(new LambdaQueryWrapper<AiAgentArtifact>()
            .eq(AiAgentArtifact::getSessionId, sessionId));
        stepMapper.delete(new LambdaQueryWrapper<AiAgentRunStep>()
            .eq(AiAgentRunStep::getSessionId, sessionId));
        runMapper.delete(new LambdaQueryWrapper<AiAgentRun>()
            .eq(AiAgentRun::getSessionId, sessionId));
        messageMapper.delete(new LambdaQueryWrapper<AiChatMessage>()
            .eq(AiChatMessage::getSessionId, sessionId));

        deleteWorkspaceDir(paths.sessionDir(session.getUserKey(), sessionId));
        for (String attachmentPath : attachmentPaths) {
            deleteAttachmentFileIfUnreferenced(attachmentPath);
        }
        sessionMapper.deleteById(sessionId);
    }

    private static void deleteByMessageIds(List<Long> messageIds, Consumer<List<Long>> deleter) {
        for (int from = 0; from < messageIds.size(); from += 500) {
            deleter.accept(messageIds.subList(from, Math.min(messageIds.size(), from + 500)));
        }
    }

    private void deleteWorkspaceDir(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.warn("删除工作区文件失败 {}: {}", path, e.getMessage());
                }
            });
        } catch (IOException e) {
            log.warn("删除工作区目录失败 {}: {}", dir, e.getMessage());
        }
    }

    private void deleteAttachmentFileIfUnreferenced(String rawPath) {
        try {
            Long refs = attachmentMapper.selectCount(new LambdaQueryWrapper<AiChatAttachment>()
                .eq(AiChatAttachment::getFilePath, rawPath));
            if (refs != null && refs > 0) {
                return;
            }
            Path file = resolveAttachmentPath(rawPath);
            if (file == null) {
                return;
            }
            Path profile = Path.of(WanjiConfig.getProfile()).toAbsolutePath().normalize();
            if (!file.startsWith(profile)) {
                return;
            }
            Files.deleteIfExists(file);
        } catch (Exception e) {
            log.warn("删除附件文件失败 {}: {}", rawPath, e.getMessage());
        }
    }

    private static Path resolveAttachmentPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()
            || rawPath.startsWith("http://") || rawPath.startsWith("https://")) {
            return null;
        }
        String path = rawPath.replace('\\', '/');
        boolean profileRelative = false;
        if (path.startsWith("/profile/")) {
            path = path.substring("/profile".length());
            profileRelative = true;
        } else if (path.startsWith("profile/")) {
            path = path.substring("profile".length());
            profileRelative = true;
        }
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (!profileRelative && Path.of(path).isAbsolute()) {
            return Path.of(path).toAbsolutePath().normalize();
        }
        return Path.of(WanjiConfig.getProfile(), path).toAbsolutePath().normalize();
    }
}
