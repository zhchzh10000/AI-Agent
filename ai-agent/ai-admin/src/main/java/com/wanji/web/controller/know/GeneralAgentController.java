package com.wanji.web.controller.know;

import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.WorkbenchAuditQueryService;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiGeneralAgentConfig;
import com.wanji.know.dto.request.GeneralAgentConfigRequest;
import com.wanji.know.dto.workbench.WorkbenchRunAuditQuery;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IGeneralAgentConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用智能体管理端配置接口（仅平台管理后台使用，不属于三方开放接口）。
 */
@Tag(name = "通用智能体配置")
@RestController
@RequestMapping("/know/general")
@RequiredArgsConstructor
public class GeneralAgentController extends BaseController {

    private final IGeneralAgentConfigService generalAgentConfigService;

    private final AiChatSessionMapper aiChatSessionMapper;

    private final IAiChatService aiChatService;

    private final WorkbenchAuditQueryService workbenchAuditQueryService;

    @Operation(summary = "查询通用智能体配置")
    @GetMapping("/config")
    public ResponseEntity<?> getConfig() {
        if (!hasPermi("know:general:config")) {
            return forbidden();
        }
        AiAgent agent = generalAgentConfigService.getGeneralAgent();
        AiGeneralAgentConfig config = generalAgentConfigService.getConfig();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", agent.getId());
        data.put("uniqueKey", agent.getUniqueKey());
        data.put("name", agent.getName());
        data.put("description", agent.getDescription());
        data.put("status", agent.getStatus());
        data.put("agentType", agent.getAgentType());
        data.put("scopeMode", agent.getScopeMode());
        data.put("enabled", config.getEnabled());
        data.put("defaultModelId", config.getDefaultModelId());
        data.put("systemPrompt", config.getSystemPrompt());
        data.put("webSearchEnabled", config.getWebSearchEnabled());
        data.put("webSearchDefault", config.getWebSearchDefault());
        data.put("includeShared", config.getIncludeShared());
        data.put("maxKbIds", config.getMaxKbIds());
        data.put("workModeEnabled", Boolean.TRUE.equals(config.getWorkModeEnabled()));
        data.put("scheduleEnabled", Boolean.TRUE.equals(config.getScheduleEnabled()));
        data.put("workModeToolPolicy", config.getWorkModeToolPolicy());
        data.put("workModeRequireRemoteExecutor", config.getWorkModeRequireRemoteExecutor());
        data.put("workModeMaxConcurrentRuns", config.getWorkModeMaxConcurrentRuns());
        data.put("workModeGlobalMaxConcurrentRuns", config.getWorkModeGlobalMaxConcurrentRuns());
        data.put("workModeMaxSessionDiskBytes", config.getWorkModeMaxSessionDiskBytes());
        data.put("workModeMaxUserDiskBytes", config.getWorkModeMaxUserDiskBytes());
        data.put("accessibleKbHardLimit", generalAgentConfigService.getAccessibleKbHardLimit());
        return ResponseEntity.ok(success(data));
    }

    @Operation(summary = "更新通用智能体配置")
    @PutMapping("/config")
    public ResponseEntity<?> updateConfig(@Valid @RequestBody GeneralAgentConfigRequest request) {
        if (!hasPermi("know:general:config")) {
            return forbidden();
        }
        generalAgentConfigService.updateConfig(request);
        return ResponseEntity.ok(success());
    }

    @Operation(summary = "通用智能体审计会话分页")
    @GetMapping("/audit/sessions")
    public ResponseEntity<?> auditSessions(
            @RequestParam(required = false) String userKey,
            @RequestParam(required = false) String requestSource,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") Date beginTime,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") Date endTime) {
        if (!hasPermi("know:general:audit")) {
            return forbidden();
        }
        AiAgent agent = generalAgentConfigService.getGeneralAgent();
        startPage();
        List<AiChatSession> list = aiChatSessionMapper.selectGeneralAuditSessions(
                agent.getId(), userKey, requestSource, beginTime, endTime);
        return ResponseEntity.ok(getDataTable(list));
    }

    @Operation(summary = "通用智能体审计消息详情")
    @GetMapping("/audit/messages/{sessionId}")
    public ResponseEntity<?> auditMessages(@PathVariable Long sessionId) {
        if (!hasPermi("know:general:audit")) {
            return forbidden();
        }
        AiAgent agent = generalAgentConfigService.getGeneralAgent();
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null || !agent.getId().equals(session.getAgentId())) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(AjaxResult.error(404, "会话不存在或不属于通用智能体"));
        }
        return ResponseEntity.ok(success(aiChatService.getMessages(sessionId)));
    }

    @Operation(summary = "通用智能体工作模式审计详情")
    @GetMapping("/audit/workbench/{sessionId}")
    public ResponseEntity<?> auditWorkbench(@PathVariable Long sessionId) {
        if (!hasPermi("know:general:audit")) {
            return forbidden();
        }
        AiAgent agent = generalAgentConfigService.getGeneralAgent();
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null || !agent.getId().equals(session.getAgentId())
                || !ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(AjaxResult.error(404, "工作会话不存在或不属于通用智能体"));
        }
        WorkbenchRunAuditQuery query = new WorkbenchRunAuditQuery();
        query.setSessionId(sessionId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("session", session);
        data.put("messages", aiChatService.getMessages(sessionId));
        data.put("runs", workbenchAuditQueryService.list(query));
        data.put("artifacts", workbenchAuditQueryService.artifacts(sessionId));
        return ResponseEntity.ok(success(data));
    }

    /** 权限判断失败关闭，避免 @PreAuthorize 统一返回 HTTP 200 */
    private boolean hasPermi(String permi) {
        try {
            return SecurityUtils.getLoginUser() != null && SecurityUtils.hasPermi(permi);
        } catch (Exception e) {
            return false;
        }
    }

    private ResponseEntity<AjaxResult> forbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(AjaxResult.error(403, "没有权限，请联系管理员授权"));
    }
}
