package com.wanji.know.agent.workbench;

import com.wanji.know.domain.AiMcpServer;
import com.wanji.know.mapper.AiMcpServerMapper;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.mcp.SyncMcpToolCallback;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 工作台 MCP 连接管理：每个服务一个全局共享客户端，懒连接、失败冷却、运行期失效。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WorkbenchMcpConnectionManager {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(8);

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);

    private static final Duration RECONNECT_COOLDOWN = Duration.ofSeconds(30);

    private final AiMcpServerMapper serverMapper;

    private final McpCredentialCipher credentialCipher;

    private final Map<Long, State> states = new ConcurrentHashMap<>();

    private final AtomicLong generations = new AtomicLong();

    public enum Status {
        IDLE, CONNECTED, ERROR
    }

    public record ToolEntry(String originalName, String description, String prefixedName, ToolCallback callback) {
    }

    public record ServerStatus(Status status, String lastError, Instant lastErrorAt, List<ToolEntry> tools) {
    }

    private static final class State {
        volatile Status status = Status.IDLE;
        volatile McpSyncClient client;
        volatile List<ToolEntry> tools = List.of();
        volatile String lastError;
        volatile Instant lastErrorAt;
        volatile long generation;
    }

    public ServerStatus statusOf(Long serverId) {
        State state = states.get(serverId);
        if (state == null) {
            return null;
        }
        return new ServerStatus(state.status, state.lastError, state.lastErrorAt, state.tools);
    }

    public boolean ensureConnected(AiMcpServer server) {
        State state = states.computeIfAbsent(server.getId(), id -> new State());
        if (state.status == Status.CONNECTED) {
            return true;
        }
        if (state.status == Status.ERROR && state.lastErrorAt != null
            && Instant.now().isBefore(state.lastErrorAt.plus(RECONNECT_COOLDOWN))) {
            return false;
        }
        synchronized (state) {
            if (state.status == Status.CONNECTED) {
                return true;
            }
            return connect(server, state);
        }
    }

    public boolean refresh(Long serverId) {
        AiMcpServer server = serverMapper.selectById(serverId);
        if (server == null) {
            invalidate(serverId);
            return false;
        }
        invalidate(serverId);
        return ensureConnected(server);
    }

    public ServerStatus test(AiMcpServer server) {
        State state = new State();
        connect(server, state);
        ServerStatus status = new ServerStatus(state.status, state.lastError, state.lastErrorAt, state.tools);
        closeQuietly(server.getId(), state);
        return status;
    }

    public void invalidate(Long serverId) {
        State state = states.remove(serverId);
        if (state != null) {
            synchronized (state) {
                closeQuietly(serverId, state);
            }
        }
    }

    public void markError(Long serverId, Exception ex) {
        State state = states.get(serverId);
        if (state == null) {
            return;
        }
        synchronized (state) {
            state.status = Status.ERROR;
            state.lastError = sanitize(ex, null);
            state.lastErrorAt = Instant.now();
            state.tools = List.of();
            closeQuietly(serverId, state);
        }
        log.warn("MCP 服务标记 ERROR: id={}, 原因={}", serverId, state.lastError);
    }

    private boolean connect(AiMcpServer server, State state) {
        long generation = generations.incrementAndGet();
        McpSyncClient client = null;
        try {
            McpClientTransport transport = buildTransport(server);
            client = McpClient.sync(transport)
                .requestTimeout(REQUEST_TIMEOUT)
                .build();
            client.initialize();
            List<McpSchema.Tool> remoteTools = client.listTools().tools();
            List<ToolEntry> tools = buildToolEntries(server, client, remoteTools);
            state.client = client;
            state.tools = tools;
            state.status = Status.CONNECTED;
            state.lastError = null;
            state.lastErrorAt = null;
            state.generation = generation;
            log.info("MCP 服务连接成功: id={}, name={}, tools={}", server.getId(), server.getName(), tools.size());
            return true;
        } catch (Exception ex) {
            close(client);
            state.status = Status.ERROR;
            state.lastError = sanitize(ex, server);
            state.lastErrorAt = Instant.now();
            state.tools = List.of();
            log.warn("MCP 服务连接失败: id={}, name={}, 原因={}", server.getId(), server.getName(), state.lastError);
            return false;
        }
    }

    private McpClientTransport buildTransport(AiMcpServer server) {
        String transport = server.getTransport() == null ? "streamable-http" : server.getTransport();
        if ("sse".equalsIgnoreCase(transport)) {
            URI uri = URI.create(server.getUrl());
            String origin = uri.getScheme() + "://" + uri.getAuthority();
            String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/sse" : uri.getRawPath();
            return HttpClientSseClientTransport.builder(origin)
                .sseEndpoint(path)
                .connectTimeout(CONNECT_TIMEOUT)
                .customizeRequest(builder -> applyAuthHeader(server, builder))
                .build();
        }
        return HttpClientStreamableHttpTransport.builder(server.getUrl())
            .connectTimeout(CONNECT_TIMEOUT)
            .customizeRequest(builder -> applyAuthHeader(server, builder))
            .build();
    }

    private void applyAuthHeader(AiMcpServer server, java.net.http.HttpRequest.Builder builder) {
        String name = server.getAuthHeaderName();
        String value = credentialCipher.decrypt(server.getAuthHeaderValue());
        if (name != null && !name.isBlank() && value != null && !value.isBlank()) {
            builder.header(name.trim(), value.trim());
        }
    }

    private List<ToolEntry> buildToolEntries(AiMcpServer server, McpSyncClient client, List<McpSchema.Tool> tools) {
        Set<String> include = splitTools(server.getToolsInclude());
        List<ToolEntry> entries = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (McpSchema.Tool tool : tools) {
            if (!include.isEmpty() && !include.contains(tool.name())) {
                continue;
            }
            String prefixed = prefixedName(server.getName(), tool.name());
            if (!seen.add(prefixed)) {
                log.warn("MCP 工具加前缀后重名，跳过: server={}, tool={}", server.getName(), tool.name());
                continue;
            }
            ToolCallback callback = SyncMcpToolCallback.builder()
                .mcpClient(client)
                .tool(tool)
                .prefixedToolName(prefixed)
                .build();
            entries.add(new ToolEntry(tool.name(), tool.description(), prefixed, callback));
        }
        return entries;
    }

    private static Set<String> splitTools(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        Set<String> result = new java.util.HashSet<>();
        for (String item : raw.split(",")) {
            if (!item.isBlank()) {
                result.add(item.trim());
            }
        }
        return result;
    }

    public static String prefixedName(String serverName, String toolName) {
        String safeServer = serverName == null ? "server" : serverName.replaceAll("[^a-zA-Z0-9_-]", "_");
        String safeTool = toolName == null ? "tool" : toolName.replaceAll("[^a-zA-Z0-9_-]", "_");
        String prefixed = "mcp_" + safeServer + "_" + safeTool;
        return prefixed.length() > 64 ? prefixed.substring(0, 64) : prefixed;
    }

    private static void closeQuietly(Long serverId, State state) {
        McpSyncClient client = state.client;
        state.client = null;
        state.status = Status.IDLE;
        state.tools = List.of();
        close(client);
    }

    private static void close(McpSyncClient client) {
        if (client != null) {
            try {
                client.closeGracefully();
            } catch (Exception ignored) {
                // 关闭失败忽略
            }
        }
    }

    private static String sanitize(Exception ex, AiMcpServer server) {
        String message = ex.getClass().getSimpleName() + ": " + (ex.getMessage() == null ? "" : ex.getMessage());
        if (server != null && server.getUrl() != null) {
            message = message.replace(server.getUrl(), "***");
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}
