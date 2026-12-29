package com.wanji.know.agent.workbench;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.constant.HttpStatus;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.constant.GeneralAgentConstants;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.dto.general.GeneralChatPrincipal;
import com.wanji.know.dto.general.KnowledgeAccessContext;
import com.wanji.know.dto.workbench.GeneralWorkContext;
import com.wanji.know.dto.workbench.WorkbenchChatRequest;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.mapper.AiChatAttachmentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.service.support.AccessibleKnowledgeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * GENERAL 工作模式写库前预校验。
 *
 * <p>所有失败均在创建 SseEmitter、写用户消息和运行记录之前返回真实 HTTP 状态。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GeneralWorkPrecheck {

    private final IGeneralAgentConfigService generalAgentConfigService;

    private final AiChatSessionMapper aiChatSessionMapper;

    private final AiChatAttachmentMapper aiChatAttachmentMapper;

    private final WorkbenchPaths paths;

    private final AccessibleKnowledgeResolver accessibleKnowledgeResolver;

    private final WorkbenchSkillService skillService;

    private final WorkbenchArtifactService artifactService;

    private final WorkbenchProperties properties;

    private final ChatModelCapabilityResolver capabilityResolver;

    private final HttpClient healthClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build();

    private volatile long healthCheckedAt;
    private volatile boolean healthOk;

    public GeneralWorkContext precheck(WorkbenchChatRequest req, GeneralChatPrincipal principal) {
        if (principal == null) {
            throw new GeneralAgentException("请先登录", HttpStatus.UNAUTHORIZED);
        }
        if (req == null || req.getSessionId() == null) {
            throw new GeneralAgentException("sessionId 不能为空", HttpStatus.BAD_REQUEST);
        }
        if (StrUtil.isBlank(req.getMessage())) {
            throw new GeneralAgentException("message 不能为空", HttpStatus.BAD_REQUEST);
        }
        if (!properties.isEnabled()) {
            throw new GeneralAgentException("工作台未启用", HttpStatus.FORBIDDEN);
        }
        AiAgent agent = generalAgentConfigService.getGeneralAgent();
        if (StrUtil.isNotBlank(req.getUniqueKey())
                && !GeneralAgentConstants.GENERAL_UNIQUE_KEY.equals(req.getUniqueKey().trim())) {
            throw new GeneralAgentException("会话不属于该智能体", HttpStatus.FORBIDDEN);
        }
        if (!generalAgentConfigService.isWorkModeEnabled()) {
            throw new GeneralAgentException("通用智能体工作模式未开放", HttpStatus.FORBIDDEN);
        }

        AiChatSession session = aiChatSessionMapper.selectById(req.getSessionId());
        if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }
        if (!ChatSource.WORKBENCH.getCode().equals(session.getSource())
                || !Objects.equals(agent.getId(), session.getAgentId())
                || !Objects.equals(principal.getUsername(), session.getUserKey())) {
            throw new GeneralAgentException("会话不存在或无权访问", HttpStatus.FORBIDDEN);
        }

        AiGeneralAgentConfig config = generalAgentConfigService.getConfig();
        String toolPolicy = config.getWorkModeToolPolicy();
        if ("DISABLED".equalsIgnoreCase(toolPolicy)) {
            throw new GeneralAgentException("工作模式工具未开放", HttpStatus.FORBIDDEN);
        }
        // Q-17 A：工作模式始终要求远程执行器；配置 0 也不得降级本地
        if (!properties.isRemoteExecutorConfigured() || !remoteExecutorHealthy()) {
            throw new GeneralAgentException("工作模式执行环境不可用", HttpStatus.SERVICE_UNAVAILABLE);
        }

        // 知识库：开关关闭不校验；开启时 null=全部、[]=不使用；空集合自动关闭并继续（Q-03 A）
        boolean kbOn = !Boolean.FALSE.equals(req.getEnableKnowledge());
        if (!kbOn) {
            req.setEnableKnowledge(false);
            req.setSelectedKnowledgeIds(List.of());
        } else {
            List<Long> selected = accessibleKnowledgeResolver.validateAndNormalize(
                    principal.getUserId(), req.getSelectedKnowledgeIds(), KnowledgeAccessContext.disabled());
            if (selected == null || selected.isEmpty()) {
                req.setEnableKnowledge(false);
                req.setSelectedKnowledgeIds(List.of());
            } else {
                req.setEnableKnowledge(true);
                req.setSelectedKnowledgeIds(selected);
            }
        }

        // 联网：管理员关闭时服务端钳制，不能依赖前端隐藏
        if (!Boolean.TRUE.equals(config.getWebSearchEnabled())) {
            req.setEnableWebSearch(false);
        }

        // 附件：必须属于当前会话且由本人上传；工作区在写用户消息前准备
        List<AiChatAttachment> attachments = validateAttachments(
                session.getId(), req.getAttachmentIds(), principal.getUsername());
        try {
            paths.ensureSessionDirs(principal.getUsername(), session.getId());
        } catch (Exception e) {
            throw new GeneralAgentException("准备工作区失败：" + e.getMessage(), HttpStatus.ERROR);
        }

        // 技能：用户自行启用实例；首期无 MCP，过滤 requiresMcp 非空与 skill-crafter
        List<WorkbenchSkillService.EnabledSkill> skills =
                skillService.resolveGeneralWorkSkills(principal.getUsername(), req.getSkillIds());

        // 配额：GENERAL 使用独立配额；30 天内产物不得被自动清理
        String quotaError = artifactService.checkGeneralQuota(principal.getUsername(), session.getId(),
                config.getWorkModeMaxSessionDiskBytes(), config.getWorkModeMaxUserDiskBytes());
        if (StrUtil.isNotBlank(quotaError)) {
            throw new GeneralAgentException(quotaError, HttpStatus.FORBIDDEN);
        }

        // 模型：GENERAL 读取会话快照并统一回退平台默认模型；实际 ID 固化到上下文
        ChatModelCapability capability;
        try {
            capability = capabilityResolver.resolveForSession(session.getId(), null);
        } catch (Exception e) {
            throw new GeneralAgentException("对话模型不可用：" + e.getMessage(),
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        validateImageReadiness(attachments, capability);

        return new GeneralWorkContext(principal, session, agent,
                req.getSelectedKnowledgeIds(), Boolean.TRUE.equals(req.getEnableKnowledge()),
                Boolean.TRUE.equals(req.getEnableWebSearch()), skills, capability.modelId());
    }

    private List<AiChatAttachment> validateAttachments(Long sessionId, List<Long> attachmentIds, String userKey) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = attachmentIds.stream().filter(id -> id != null && id > 0).distinct().toList();
        if (ids.size() != attachmentIds.size()) {
            throw new GeneralAgentException("附件参数不合法", HttpStatus.BAD_REQUEST);
        }
        List<AiChatAttachment> attachments = aiChatAttachmentMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AiChatAttachment>()
                        .eq(AiChatAttachment::getSessionId, sessionId)
                        .in(AiChatAttachment::getId, ids));
        if (attachments.size() != ids.size()) {
            throw new GeneralAgentException("附件不存在或不属于当前会话", HttpStatus.FORBIDDEN);
        }
        for (AiChatAttachment attachment : attachments) {
            if (!userKey.equals(attachment.getCreateBy())) {
                throw new GeneralAgentException("附件不存在或无权访问", HttpStatus.FORBIDDEN);
            }
        }
        return attachments;
    }

    /**
     * 非多模态工作模式：图片必须已经 OCR 成功并有正文，否则在 SSE 创建前返回真实错误。
     */
    private static void validateImageReadiness(List<AiChatAttachment> attachments,
            ChatModelCapability capability) {
        if (capability.multimodal() || attachments == null || attachments.isEmpty()) {
            return;
        }
        for (AiChatAttachment attachment : attachments) {
            if (!DocumentType.isImageType(attachment.getFileType())) {
                continue;
            }
            boolean ready = "success".equals(attachment.getParseStatus())
                    && StrUtil.isNotBlank(attachment.getContentText());
            if (ready) {
                continue;
            }
            if ("skipped".equals(attachment.getParseStatus())) {
                throw new GeneralAgentException(
                        "当前模型未开启多模态，图片尚未进行文字识别。请重新上传图片，或切换支持多模态的模型后重试",
                        HttpStatus.BAD_REQUEST);
            }
            if (!capability.image2TextEnabled()) {
                throw new GeneralAgentException(
                        "未启用 OCR（Image2Text）模型，无法识别图片。请在模型管理中启用 Image2Text 模型，"
                                + "或为当前对话模型开启多模态后重试",
                        HttpStatus.SERVICE_UNAVAILABLE);
            }
            if ("pending".equals(attachment.getParseStatus())
                    || "processing".equals(attachment.getParseStatus())) {
                throw new GeneralAgentException("图片正在识别，请稍后重试", HttpStatus.BAD_REQUEST);
            }
            throw new GeneralAgentException("图片识别失败，请重新上传图片，或切换支持多模态的模型后重试",
                    HttpStatus.BAD_REQUEST);
        }
    }

    /** 执行器健康探测：优先 /health，404/405 时退化为 TCP 可达；缓存 20 秒。 */
    private boolean remoteExecutorHealthy() {
        long now = System.currentTimeMillis();
        if (now - healthCheckedAt < 20_000L) {
            return healthOk;
        }
        healthCheckedAt = now;
        String url = properties.getExecutorUrl();
        try {
            URI base = URI.create(url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
            URI health = URI.create(base + "/health");
            HttpRequest.Builder builder = HttpRequest.newBuilder(health)
                    .timeout(Duration.ofSeconds(2)).GET();
            if (properties.getExecutorToken() != null && !properties.getExecutorToken().isBlank()) {
                builder.header("Authorization", "Bearer " + properties.getExecutorToken());
            }
            HttpResponse<Void> response = healthClient.send(builder.build(),
                    HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                healthOk = true;
                return true;
            }
            if (response.statusCode() == 404 || response.statusCode() == 405) {
                healthOk = tcpReachable(base);
                return healthOk;
            }
            healthOk = false;
            return false;
        } catch (Exception e) {
            healthOk = tcpReachable(baseOrNull(url));
            return healthOk;
        }
    }

    private boolean tcpReachable(URI uri) {
        if (uri == null || uri.getHost() == null) {
            return false;
        }
        int port = uri.getPort() > 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
        try (Socket socket = new Socket()) {
            socket.connect(new java.net.InetSocketAddress(uri.getHost(), port), 2000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static URI baseOrNull(String url) {
        try {
            return URI.create(url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
        } catch (Exception e) {
            return null;
        }
    }
}
