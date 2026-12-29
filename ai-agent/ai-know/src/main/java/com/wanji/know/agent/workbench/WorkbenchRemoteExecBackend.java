package com.wanji.know.agent.workbench;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springaicommunity.agent.common.exec.ExecBackend;
import org.springaicommunity.agent.common.exec.ExecHandle;
import org.springaicommunity.agent.common.exec.ExecResult;
import org.springaicommunity.agent.common.exec.ExecSpec;
import org.springaicommunity.agent.common.workspace.Workspace;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工作台远程沙箱执行后端：把命令交给 agent-office-executor，工作区和技能通过 tar 往返。
 *
 * <p>未配置 {@code wanji.agent.workbench.executor-url} 时不会创建本实例，继续使用
 * {@link CancellableLocalExecBackend}。</p>
 */
final class WorkbenchRemoteExecBackend implements ExecBackend {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Logger log = LoggerFactory.getLogger(WorkbenchRemoteExecBackend.class);

    private static final Set<String> ENV_WHITELIST = Set.of(
        "LANG", "LC_ALL", "LC_CTYPE", "PYTHONIOENCODING", "PYTHONDONTWRITEBYTECODE",
        "SSL_CERT_FILE", "SSL_CERT_DIR",
        "HTTP_PROXY", "HTTPS_PROXY", "NO_PROXY",
        "http_proxy", "https_proxy", "no_proxy");

    private final WorkbenchProperties properties;

    private final WorkbenchRemoteContext context;

    private final HttpClient http;

    private final Map<String, String> baseEnv;

    private final long runDeadlineAt;

    private final Set<String> activeExecutions = ConcurrentHashMap.newKeySet();

    /** 同一轮运行第一次执行时上传技能；后续命令复用沙箱卷，避免每步重复传 57MB 技能包。 */
    private volatile boolean skillsSynced = false;

    WorkbenchRemoteExecBackend(WorkbenchProperties properties, WorkbenchRemoteContext context) {
        this(properties, context, Long.MAX_VALUE);
    }

    WorkbenchRemoteExecBackend(WorkbenchProperties properties, WorkbenchRemoteContext context,
            long runDeadlineAt) {
        this.properties = properties;
        this.context = context;
        this.baseEnv = context.remoteEnv();
        this.runDeadlineAt = runDeadlineAt;
        this.http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    }

    Workspace workspace() {
        return this.context.workspace();
    }

    @Override
    public ExecResult run(ExecSpec spec) {
        boolean includeSkills = !this.skillsSynced;
        RemoteResult result = executeOnce(spec, includeSkills);
        // 执行器重建了沙箱（emptyDir/卷为空），而本次 tar 没带技能：
        // 执行器不会执行命令，先带技能重试一次，避免模型在缺技能的环境里跑。
        if ((result.sandboxRecreated() || isSandboxRecreated(result.result()))
            && !includeSkills && this.context.hasSkills()) {
            log.info("远程沙箱已重建，重新上传技能后重试: sandboxId={}", this.context.sandboxId());
            this.skillsSynced = false;
            result = executeOnce(spec, true);
        }
        if (result.result().status() == ExecResult.Status.COMPLETED) {
            this.skillsSynced = true;
        }
        return result.result();
    }

    private RemoteResult executeOnce(ExecSpec spec, boolean includeSkills) {
        long timeoutMillis = spec.timeoutMillis();
        if (runDeadlineAt > 0 && runDeadlineAt != Long.MAX_VALUE) {
            long remaining = runDeadlineAt - System.currentTimeMillis();
            if (remaining <= 0) {
                return new RemoteResult(ExecResult.timedOut("", "运行已接近最大时长"), false);
            }
            timeoutMillis = Math.min(timeoutMillis, remaining);
        }
        ExecSpec effectiveSpec = new ExecSpec(spec.command(), timeoutMillis, spec.env());
        String executionId = UUID.randomUUID().toString();
        this.activeExecutions.add(executionId);
        try {
            byte[] workspaceTar = this.context.pack(includeSkills);
            log.info("远程执行上传: executionId={}, 大小={}B, 包含技能={}", executionId,
                workspaceTar.length, includeSkills);
            String boundary = "ai-" + UUID.randomUUID();
            byte[] body = multipartBody(boundary, specJson(executionId, effectiveSpec, includeSkills), workspaceTar);
            HttpRequest request = HttpRequest.newBuilder(endpoint())
                .timeout(Duration.ofMillis(effectiveSpec.timeoutMillis() + Math.max(0,
                    this.properties.getExecutorHttpTimeoutPaddingMillis())))
                .header("Authorization", "Bearer " + this.properties.getExecutorToken())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

            HttpResponse<byte[]> response = this.http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                return new RemoteResult(ExecResult.launchFailed("远程执行器返回 HTTP " + response.statusCode()
                    + ": " + abbreviate(response.body())), false);
            }
            Map<String, byte[]> parts = parseMultipart(
                response.headers().firstValue("Content-Type").orElse(""), response.body());
            byte[] resultJson = parts.get("result");
            if (resultJson == null) {
                return new RemoteResult(ExecResult.launchFailed("远程执行器响应缺少 result"), false);
            }
            byte[] returnedWorkspace = parts.get("workspace");
            if (returnedWorkspace != null && returnedWorkspace.length > 0) {
                this.context.unpack(returnedWorkspace);
            }
            return toExecResult(resultJson);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cancelRemote(executionId);
            return new RemoteResult(ExecResult.interrupted("", "执行被中断"), false);
        } catch (HttpTimeoutException e) {
            cancelRemote(executionId);
            return new RemoteResult(ExecResult.timedOut("", "远程执行超时"), false);
        } catch (IOException e) {
            return new RemoteResult(ExecResult.launchFailed("远程执行器不可用: " + e.getMessage()), false);
        } finally {
            this.activeExecutions.remove(executionId);
        }
    }

    private static boolean isSandboxRecreated(ExecResult result) {
        return result.status() == ExecResult.Status.LAUNCH_FAILED
            && result.stderr() != null && result.stderr().contains("SANDBOX_RECREATED");
    }

    @Override
    public ExecHandle start(ExecSpec spec) {
        throw new UnsupportedOperationException("远程执行后端暂不支持后台 shell");
    }

    void cancelAll() {
        for (String executionId : List.copyOf(this.activeExecutions)) {
            cancelRemote(executionId);
        }
    }

    private String specJson(String executionId, ExecSpec spec, boolean includeSkills) throws IOException {
        Map<String, Object> env = new LinkedHashMap<>(this.baseEnv);
        spec.env().forEach((key, value) -> {
            if (ENV_WHITELIST.contains(key)) {
                env.put(key, value);
            }
        });
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("executionId", executionId);
        payload.put("sandboxId", this.context.sandboxId());
        payload.put("command", spec.command());
        payload.put("timeoutMillis", spec.timeoutMillis());
        payload.put("workdir", this.context.workspacePrefix());
        payload.put("workspaceRoot", this.context.workspacePrefix());
        payload.put("env", env);
        payload.put("syncSkills", List.of());
        payload.put("includeSkills", includeSkills);
        payload.put("skillsRequired", this.context.hasSkills());
        return JSON.writeValueAsString(payload);
    }

    private URI endpoint() {
        String base = this.properties.getExecutorUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return URI.create(base + "/v1/executions");
    }

    private void cancelRemote(String executionId) {
        try {
            String base = endpoint().toString();
            HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/" + executionId))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + this.properties.getExecutorToken())
                .DELETE()
                .build();
            this.http.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
            // 取消是尽力而为，不能影响主流程收尾
        }
    }

    private static RemoteResult toExecResult(byte[] resultJson) throws IOException {
        JsonNode node = JSON.readTree(resultJson);
        String status = node.path("status").asText("");
        int exitCode = node.path("exitCode").asInt(-1);
        String stdout = node.path("stdout").asText("");
        String stderr = node.path("stderr").asText("");
        boolean sandboxRecreated = node.path("sandboxRecreated").asBoolean(false);
        ExecResult result = switch (status) {
            case "COMPLETED" -> ExecResult.completed(exitCode, stdout, stderr);
            case "TIMED_OUT" -> ExecResult.timedOut(stdout, stderr);
            case "INTERRUPTED" -> ExecResult.interrupted(stdout, stderr);
            default -> ExecResult.launchFailed(stderr.isBlank() ? "远程执行器状态: " + status : stderr);
        };
        return new RemoteResult(result, sandboxRecreated);
    }

    private static byte[] multipartBody(String boundary, String specJson, byte[] workspaceTar) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(workspaceTar.length + 4096);
        writeText(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"spec\"\r\n"
            + "Content-Type: application/json\r\n\r\n");
        writeText(out, specJson);
        writeText(out, "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"workspace\"; "
            + "filename=\"workspace.tar\"\r\nContent-Type: application/x-tar\r\n\r\n");
        out.write(workspaceTar);
        writeText(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void writeText(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, byte[]> parseMultipart(String contentType, byte[] body) throws IOException {
        int index = contentType.indexOf("boundary=");
        if (index < 0) {
            throw new IOException("响应不是 multipart: " + contentType);
        }
        String boundary = contentType.substring(index + "boundary=".length()).trim();
        if (boundary.startsWith("\"") && boundary.endsWith("\"")) {
            boundary = boundary.substring(1, boundary.length() - 1);
        }
        byte[] delimiter = ("--" + boundary).getBytes(StandardCharsets.UTF_8);
        Map<String, byte[]> parts = new LinkedHashMap<>();
        int position = indexOf(body, delimiter, 0);
        while (position >= 0) {
            int headerStart = position + delimiter.length;
            int next = indexOf(body, delimiter, headerStart);
            if (next < 0) {
                break;
            }
            int partStart = headerStart;
            if (partStart + 2 <= body.length && body[partStart] == '-' && body[partStart + 1] == '-') {
                break;
            }
            if (partStart + 2 <= body.length && body[partStart] == '\r' && body[partStart + 1] == '\n') {
                partStart += 2;
            }
            int headerEnd = indexOf(body, "\r\n\r\n".getBytes(StandardCharsets.UTF_8), partStart);
            if (headerEnd < 0 || headerEnd > next) {
                break;
            }
            String headers = new String(body, partStart, headerEnd - partStart, StandardCharsets.UTF_8);
            String name = extractName(headers);
            int dataStart = headerEnd + 4;
            int dataEnd = next;
            if (dataEnd - 2 >= dataStart && body[dataEnd - 2] == '\r' && body[dataEnd - 1] == '\n') {
                dataEnd -= 2;
            }
            byte[] data = new byte[dataEnd - dataStart];
            System.arraycopy(body, dataStart, data, 0, data.length);
            if (name != null) {
                parts.put(name, data);
            }
            position = next;
        }
        return parts;
    }

    private static String extractName(String headers) {
        for (String line : headers.split("\r\n")) {
            if (line.toLowerCase().startsWith("content-disposition:")) {
                int nameIndex = line.indexOf("name=\"");
                if (nameIndex >= 0) {
                    int end = line.indexOf('"', nameIndex + 6);
                    if (end > nameIndex) {
                        return line.substring(nameIndex + 6, end);
                    }
                }
            }
        }
        return null;
    }

    private static int indexOf(byte[] data, byte[] pattern, int from) {
        for (int i = Math.max(0, from); i <= data.length - pattern.length; i++) {
            boolean match = true;
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return i;
            }
        }
        return -1;
    }

    private static String abbreviate(byte[] body) {
        if (body == null) {
            return "";
        }
        String text = new String(body, StandardCharsets.UTF_8);
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    private record RemoteResult(ExecResult result, boolean sandboxRecreated) {
    }
}
