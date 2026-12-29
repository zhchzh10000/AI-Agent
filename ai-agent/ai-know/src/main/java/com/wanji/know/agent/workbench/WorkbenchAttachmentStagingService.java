package com.wanji.know.agent.workbench;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.image.ChatImageTurnPreparer;
import com.wanji.know.chat.image.PreparedTurn;
import com.wanji.know.chat.image.ProfileFileResolver;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.service.IAiChatAttachmentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作台附件写库前准备：校验、分流、复制到会话 uploads，并构造当前轮图片 Media。
 *
 * <p>本阶段只读校验和文件准备，不绑定附件；用户消息写入与附件认领由
 * {@link WorkbenchSessionService#appendUserMessageAndClaim} 在同一短事务内完成。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchAttachmentStagingService {

    private final IAiChatAttachmentService attachmentService;

    private final ProfileFileResolver profileFileResolver;

    private final ChatImageTurnPreparer chatImageTurnPreparer;

    public PreparedStage prepare(Path sessionDir, AiChatSession session, List<Long> attachmentIds,
            ChatModelCapability capability) {
        PreparedTurn turn = chatImageTurnPreparer.prepareNew(session, attachmentIds, capability);
        if (turn.originalAttachmentIds().isEmpty()) {
            return new PreparedStage(turn, Map.of(), List.of());
        }
        List<AiChatAttachment> rows = attachmentService.getAttachmentsByIds(turn.originalAttachmentIds());
        if (rows.size() != turn.originalAttachmentIds().size()) {
            throw new ServiceException("附件不存在、已绑定或无权访问");
        }
        Map<Long, AiChatAttachment> byId = new LinkedHashMap<>();
        for (AiChatAttachment row : rows) {
            byId.put(row.getId(), row);
        }
        Path uploads = sessionDir.resolve("uploads").toAbsolutePath().normalize();
        Map<Long, Path> pathsById = new LinkedHashMap<>();
        List<Path> stagedFiles = new ArrayList<>();
        try {
            Files.createDirectories(uploads);
            for (Long attachmentId : turn.originalAttachmentIds()) {
                AiChatAttachment attachment = byId.get(attachmentId);
                if (attachment == null) {
                    throw new ServiceException("工作台附件不可用，attachmentId=" + attachmentId);
                }
                Path source = resolveSource(attachment);
                Path target = copyUnique(source, uploads, attachment);
                pathsById.put(attachmentId, target);
                stagedFiles.add(target);
            }
            return new PreparedStage(turn, pathsById, stagedFiles);
        } catch (ServiceException e) {
            cleanup(stagedFiles);
            throw e;
        } catch (Exception e) {
            log.warn("工作台附件准备失败 sessionId={}", session.getId(), e);
            cleanup(stagedFiles);
            throw new ServiceException("准备工作台附件失败");
        }
    }

    /**
     * 提交失败时清理本次准备阶段新建的副本；只删除本阶段创建的文件。
     */
    public void cleanup(List<Path> stagedFiles) {
        if (stagedFiles == null || stagedFiles.isEmpty()) {
            return;
        }
        for (Path path : stagedFiles) {
            try {
                Files.deleteIfExists(path);
            } catch (Exception e) {
                log.warn("清理工作台暂存文件失败: {}", path, e);
            }
        }
    }

    private Path resolveSource(AiChatAttachment attachment) {
        try {
            return profileFileResolver.resolve(attachment.getFilePath());
        } catch (ServiceException e) {
            throw new ServiceException("工作台附件不可用，attachmentId=" + attachment.getId());
        }
    }

    private static Path copyUnique(Path source, Path uploads, AiChatAttachment attachment) throws IOException {
        String safeName = safeFileName(attachment);
        for (int index = 1; index <= 1000; index++) {
            String suffix = index == 1 ? "" : "_" + index;
            String candidateName = attachment.getId() + suffix + "_" + safeName;
            Path target = uploads.resolve(candidateName).normalize();
            if (!target.startsWith(uploads)) {
                throw new ServiceException("工作台附件目标路径越界");
            }
            try {
                return Files.copy(source, target);
            } catch (FileAlreadyExistsException ignored) {
                // 同名文件保留，顺序尝试下一个唯一名称。
            }
        }
        throw new ServiceException("工作台附件同名文件过多，attachmentId=" + attachment.getId());
    }

    private static String safeFileName(AiChatAttachment attachment) {
        String name = attachment.getFileName() == null ? "" : attachment.getFileName().trim();
        name = name.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]", "_").trim();
        if (name.isBlank() || ".".equals(name) || "..".equals(name)) {
            name = "attachment";
        }
        if (name.length() > 120) {
            name = name.substring(name.length() - 120);
        }
        return name;
    }

    public record PreparedStage(PreparedTurn turn, Map<Long, Path> pathsById, List<Path> stagedFiles) {
    }
}
