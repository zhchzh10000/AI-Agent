package com.wanji.know.agent.workbench;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiMcpServer;
import com.wanji.know.domain.AiMcpUserPreference;
import com.wanji.know.dto.workbench.McpServerAdminView;
import com.wanji.know.dto.workbench.McpServerUpsertRequest;
import com.wanji.know.dto.workbench.McpServerUserView;
import com.wanji.know.dto.workbench.McpToolView;
import com.wanji.know.mapper.AiMcpServerMapper;
import com.wanji.know.mapper.AiMcpUserPreferenceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 工作台 MCP 服务管理与工具装配。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchMcpService {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z0-9-]{1,32}$");

    private final AiMcpServerMapper serverMapper;

    private final AiMcpUserPreferenceMapper preferenceMapper;

    private final WorkbenchMcpConnectionManager connectionManager;

    private final WorkbenchAdminGuard adminGuard;

    private final WorkbenchProperties properties;

    private final McpCredentialCipher credentialCipher;

    public record Assembly(List<ToolCallback> callbacks, List<String> serverNames,
            Map<String, String> toolDisplayNames) {
    }

    // ---------- admin ----------

    public List<McpServerAdminView> adminList(String userKey) {
        requireAdmin(userKey);
        List<AiMcpServer> servers = serverMapper.selectList(new LambdaQueryWrapper<AiMcpServer>()
            .orderByAsc(AiMcpServer::getId));
        List<McpServerAdminView> out = new ArrayList<>();
        for (AiMcpServer server : servers) {
            out.add(toAdminView(server, userKey));
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(String userKey, McpServerUpsertRequest request) {
        requireAdmin(userKey);
        AiMcpServer server = new AiMcpServer();
        apply(server, request, true);
        ensureNameUnique(server.getName(), null);
        Date now = new Date();
        server.setDelFlag("0");
        server.setCreateBy(userKey);
        server.setCreateTime(now);
        server.setUpdateTime(now);
        serverMapper.insert(server);
        return server.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(String userKey, Long id, McpServerUpsertRequest request) {
        requireAdmin(userKey);
        AiMcpServer server = requireServer(id);
        apply(server, request, false);
        ensureNameUnique(server.getName(), id);
        server.setUpdateBy(userKey);
        server.setUpdateTime(new Date());
        serverMapper.updateById(server);
        connectionManager.invalidate(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(String userKey, Long id) {
        requireAdmin(userKey);
        requireServer(id);
        serverMapper.deleteById(id);
        preferenceMapper.delete(new LambdaQueryWrapper<AiMcpUserPreference>()
            .eq(AiMcpUserPreference::getServerId, id));
        connectionManager.invalidate(id);
    }

    public McpServerAdminView test(String userKey, Long id) {
        requireAdmin(userKey);
        AiMcpServer server = requireServer(id);
        WorkbenchMcpConnectionManager.ServerStatus status = connectionManager.test(server);
        return toAdminView(server, userKey, status);
    }

    // ---------- user ----------

    public List<McpServerUserView> userList(String userKey) {
        List<AiMcpServer> servers = activeServers();
        List<McpServerUserView> out = new ArrayList<>();
        for (AiMcpServer server : servers) {
            out.add(toUserView(userKey, server));
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public McpServerUserView setUserEnabled(String userKey, Long serverId, boolean enabled) {
        AiMcpServer server = requireServer(serverId);
        AiMcpUserPreference preference = preference(userKey, serverId);
        if (preference == null) {
            preference = new AiMcpUserPreference();
            preference.setUserKey(userKey);
            preference.setServerId(serverId);
            preference.setEnabled(enabled ? 1 : 0);
            preference.setCreateTime(new Date());
            preference.setUpdateTime(new Date());
            preferenceMapper.insert(preference);
        } else {
            preference.setEnabled(enabled ? 1 : 0);
            preference.setUpdateTime(new Date());
            preferenceMapper.updateById(preference);
        }
        if (enabled) {
            connectionManager.ensureConnected(server);
        }
        return toUserView(userKey, server);
    }

    public McpServerUserView refresh(String userKey, Long serverId) {
        AiMcpServer server = requireServer(serverId);
        connectionManager.refresh(serverId);
        return toUserView(userKey, server);
    }

    @Transactional(rollbackFor = Exception.class)
    public McpServerUserView setUserToolEnabled(String userKey, Long serverId, String tool, boolean enabled) {
        AiMcpServer server = requireServer(serverId);
        Set<String> disabled = new HashSet<>(disabledTools(userKey, serverId));
        if (enabled) {
            disabled.removeIf(existing -> existing.equalsIgnoreCase(tool));
        } else if (disabled.stream().noneMatch(existing -> existing.equalsIgnoreCase(tool))) {
            disabled.add(tool);
        }
        AiMcpUserPreference preference = preference(userKey, serverId);
        if (preference == null) {
            preference = new AiMcpUserPreference();
            preference.setUserKey(userKey);
            preference.setServerId(serverId);
            preference.setEnabled(1);
            preference.setCreateTime(new Date());
        }
        preference.setDisabledTools(disabled.isEmpty() ? "" : String.join(",", disabled));
        preference.setUpdateTime(new Date());
        if (preference.getId() == null) {
            preferenceMapper.insert(preference);
        } else {
            preferenceMapper.updateById(preference);
        }
        connectionManager.ensureConnected(server);
        return toUserView(userKey, server);
    }

    // ---------- tools ----------

    public boolean isServerUsable(String userKey, String serverName) {
        if (serverName == null || serverName.isBlank()) {
            return false;
        }
        AiMcpServer server = serverMapper.selectOne(new LambdaQueryWrapper<AiMcpServer>()
            .eq(AiMcpServer::getName, serverName.trim())
            .eq(AiMcpServer::getEnabled, 1)
            .last("LIMIT 1"));
        if (server == null || !isUserEnabled(userKey, server)) {
            return false;
        }
        return connectionManager.ensureConnected(server);
    }

    public Assembly assemble(String userKey) {
        List<ToolCallback> callbacks = new ArrayList<>();
        List<String> serverNames = new ArrayList<>();
        Map<String, String> displayNames = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (AiMcpServer server : activeServers()) {
            if (!isUserEnabled(userKey, server)) {
                continue;
            }
            if (!connectionManager.ensureConnected(server)) {
                continue;
            }
            WorkbenchMcpConnectionManager.ServerStatus status = connectionManager.statusOf(server.getId());
            if (status == null) {
                continue;
            }
            Set<String> disabled = disabledTools(userKey, server.getId());
            boolean added = false;
            for (WorkbenchMcpConnectionManager.ToolEntry entry : status.tools()) {
                if (isToolDisabled(disabled, entry.originalName()) || !seen.add(entry.prefixedName())) {
                    continue;
                }
                callbacks.add(new GuardedToolCallback(server, entry, connectionManager));
                displayNames.put(entry.prefixedName(), server.getDisplayName() + " / " + entry.originalName());
                added = true;
            }
            if (added) {
                serverNames.add(server.getDisplayName());
            }
        }
        if (callbacks.size() > properties.getMaxMcpToolsPerRequest()) {
            log.warn("MCP 工具数超过上限（{}>{}），按服务顺序截断", callbacks.size(),
                properties.getMaxMcpToolsPerRequest());
            callbacks = new ArrayList<>(callbacks.subList(0, properties.getMaxMcpToolsPerRequest()));
        }
        return new Assembly(callbacks, serverNames, displayNames);
    }

    // ---------- helpers ----------

    private List<AiMcpServer> activeServers() {
        return serverMapper.selectList(new LambdaQueryWrapper<AiMcpServer>()
            .eq(AiMcpServer::getEnabled, 1)
            .orderByAsc(AiMcpServer::getId));
    }

    private void apply(AiMcpServer server, McpServerUpsertRequest request, boolean creating) {
        if (request == null) {
            throw new ServiceException("请求不能为空");
        }
        String name = request.getName() == null ? "" : request.getName().trim().toLowerCase(Locale.ROOT);
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new ServiceException("服务名须匹配 ^[a-z0-9-]{1,32}$");
        }
        String displayName = request.getDisplayName() == null ? "" : request.getDisplayName().trim();
        if (displayName.isEmpty()) {
            throw new ServiceException("展示名不能为空");
        }
        String transport = request.getTransport() == null ? "streamable-http" : request.getTransport().trim();
        if (!"streamable-http".equals(transport) && !"sse".equals(transport)) {
            throw new ServiceException("transport 仅支持 streamable-http 或 sse");
        }
        String url = request.getUrl() == null ? "" : request.getUrl().trim();
        try {
            URI uri = URI.create(url);
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
                throw new ServiceException("MCP 地址仅支持 http/https");
            }
        } catch (IllegalArgumentException e) {
            throw new ServiceException("MCP 地址不合法");
        }
        server.setName(name);
        server.setDisplayName(displayName);
        server.setDescription(request.getDescription());
        server.setTransport(transport);
        server.setUrl(url);
        server.setAuthHeaderName(request.getAuthHeaderName() == null || request.getAuthHeaderName().isBlank()
            ? "Authorization" : request.getAuthHeaderName().trim());
        if (request.getAuthHeaderValue() != null && !request.getAuthHeaderValue().isBlank()) {
            server.setAuthHeaderValue(credentialCipher.encrypt(request.getAuthHeaderValue().trim()));
        } else if (creating) {
            server.setAuthHeaderValue(null);
        }
        server.setToolsInclude(request.getToolsInclude() == null ? null
            : String.join(",", request.getToolsInclude()));
        server.setEnabled(request.getEnabled() == null || request.getEnabled() ? 1 : 0);
    }

    private void ensureNameUnique(String name, Long excludeId) {
        AiMcpServer existing = serverMapper.selectOne(new LambdaQueryWrapper<AiMcpServer>()
            .eq(AiMcpServer::getName, name)
            .last("LIMIT 1"));
        if (existing != null && (excludeId == null || !excludeId.equals(existing.getId()))) {
            throw new ServiceException("MCP 服务名已存在：" + name);
        }
    }

    private AiMcpServer requireServer(Long id) {
        AiMcpServer server = id == null ? null : serverMapper.selectById(id);
        if (server == null) {
            throw new ServiceException("MCP 服务不存在");
        }
        return server;
    }

    private void requireAdmin(String userKey) {
        if (!adminGuard.isSuperAdmin(userKey)) {
            throw new ServiceException("仅超级管理员可管理 MCP 服务");
        }
    }

    private AiMcpUserPreference preference(String userKey, Long serverId) {
        return preferenceMapper.selectOne(new LambdaQueryWrapper<AiMcpUserPreference>()
            .eq(AiMcpUserPreference::getUserKey, userKey)
            .eq(AiMcpUserPreference::getServerId, serverId)
            .last("LIMIT 1"));
    }

    private boolean isUserEnabled(String userKey, AiMcpServer server) {
        AiMcpUserPreference preference = preference(userKey, server.getId());
        if (preference == null || preference.getEnabled() == null) {
            return server.getEnabled() != null && server.getEnabled() == 1;
        }
        return preference.getEnabled() == 1;
    }

    private Set<String> disabledTools(String userKey, Long serverId) {
        AiMcpUserPreference preference = preference(userKey, serverId);
        if (preference == null || preference.getDisabledTools() == null || preference.getDisabledTools().isBlank()) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        for (String item : preference.getDisabledTools().split(",")) {
            if (!item.isBlank()) {
                result.add(item.trim());
            }
        }
        return result;
    }

    private static boolean isToolDisabled(Set<String> disabled, String toolName) {
        return disabled.stream().anyMatch(item -> item.equalsIgnoreCase(toolName));
    }

    private McpServerAdminView toAdminView(AiMcpServer server, String userKey) {
        return toAdminView(server, userKey, connectionManager.statusOf(server.getId()));
    }

    private McpServerAdminView toAdminView(AiMcpServer server, String userKey,
            WorkbenchMcpConnectionManager.ServerStatus status) {
        Set<String> disabled = disabledTools(userKey, server.getId());
        List<McpToolView> tools = new ArrayList<>();
        if (status != null && status.tools() != null) {
            for (WorkbenchMcpConnectionManager.ToolEntry entry : status.tools()) {
                tools.add(McpToolView.builder()
                    .name(entry.originalName())
                    .prefixedName(entry.prefixedName())
                    .description(entry.description())
                    .enabled(!isToolDisabled(disabled, entry.originalName()))
                    .build());
            }
        }
        return McpServerAdminView.builder()
            .id(server.getId())
            .name(server.getName())
            .displayName(server.getDisplayName())
            .description(server.getDescription())
            .transport(server.getTransport())
            .url(server.getUrl())
            .authHeaderName(server.getAuthHeaderName())
            .authHeaderMasked(mask(safeDecrypt(server.getAuthHeaderValue())))
            .toolsInclude(parseList(server.getToolsInclude()))
            .enabled(server.getEnabled() != null && server.getEnabled() == 1)
            .userEnabled(isUserEnabled(userKey, server))
            .status(status == null ? "IDLE" : status.status().name())
            .lastError(status == null ? null : status.lastError())
            .tools(tools)
            .updateTime(server.getUpdateTime() != null ? server.getUpdateTime() : server.getCreateTime())
            .build();
    }

    private McpServerUserView toUserView(String userKey, AiMcpServer server) {
        WorkbenchMcpConnectionManager.ServerStatus status = connectionManager.statusOf(server.getId());
        Set<String> disabled = disabledTools(userKey, server.getId());
        List<McpToolView> tools = new ArrayList<>();
        if (status != null && status.tools() != null) {
            for (WorkbenchMcpConnectionManager.ToolEntry entry : status.tools()) {
                tools.add(McpToolView.builder()
                    .name(entry.originalName())
                    .prefixedName(entry.prefixedName())
                    .description(entry.description())
                    .enabled(!isToolDisabled(disabled, entry.originalName()))
                    .build());
            }
        }
        return McpServerUserView.builder()
            .id(server.getId())
            .name(server.getName())
            .displayName(server.getDisplayName())
            .description(server.getDescription())
            .status(status == null ? "IDLE" : status.status().name())
            .lastError(status == null ? null : status.lastError())
            .enabled(isUserEnabled(userKey, server))
            .tools(tools)
            .build();
    }

    private static String mask(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.length() <= 4 ? "****" : "****" + value.substring(value.length() - 4);
    }

    private String safeDecrypt(String value) {
        try {
            return credentialCipher.decrypt(value);
        } catch (Exception e) {
            return "";
        }
    }

    private static List<String> parseList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String item : raw.split(",")) {
            if (!item.isBlank()) {
                result.add(item.trim());
            }
        }
        return result;
    }

    private static class GuardedToolCallback implements ToolCallback {

        private final AiMcpServer server;

        private final WorkbenchMcpConnectionManager.ToolEntry entry;

        private final WorkbenchMcpConnectionManager connectionManager;

        private GuardedToolCallback(AiMcpServer server, WorkbenchMcpConnectionManager.ToolEntry entry,
                WorkbenchMcpConnectionManager connectionManager) {
            this.server = server;
            this.entry = entry;
            this.connectionManager = connectionManager;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return entry.callback().getToolDefinition();
        }

        @Override
        public String call(String toolInput) {
            try {
                return entry.callback().call(toolInput);
            } catch (Exception ex) {
                connectionManager.markError(server.getId(), ex);
                return "MCP 服务「" + server.getDisplayName() + "」调用失败（"
                    + ex.getClass().getSimpleName() + "）。该服务暂时不可用，请如实告知用户，不要编造结果。";
            }
        }
    }
}
