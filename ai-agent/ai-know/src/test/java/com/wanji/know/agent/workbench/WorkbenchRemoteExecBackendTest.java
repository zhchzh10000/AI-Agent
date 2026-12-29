package com.wanji.know.agent.workbench;

import com.sun.net.httpserver.HttpServer;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springaicommunity.agent.common.exec.ExecResult;
import org.springaicommunity.agent.common.exec.ExecSpec;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkbenchRemoteExecBackendTest {

    @TempDir
    Path tempDir;

    @Test
    void usesLocalExecutorWhenRemoteUrlIsBlank() {
        WorkbenchProperties properties = new WorkbenchProperties();
        assertFalse(properties.isRemoteExecutorConfigured());

        properties.setExecutorUrl("http://agent-office-executor:8090");
        assertTrue(properties.isRemoteExecutorConfigured());
    }

    @Test
    void packsWorkspaceAndSkillsAndMapsRemotePaths() throws Exception {
        Path sessionDir = tempDir.resolve("session");
        Files.createDirectories(sessionDir);
        Files.writeString(sessionDir.resolve("work.txt"), "workspace");

        Path skillDir = tempDir.resolve("skills/docx");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("run.py"), "print('ok')");

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setExecutorUrl("http://127.0.0.1:1");
        properties.setExecutorToken("token");
        WorkbenchRemoteContext context = WorkbenchRemoteContext.create(properties, "admin", sessionDir,
            List.of(new WorkbenchSkillService.EnabledSkill(1L, 2L, "docx", "docx", "Word",
                true, skillDir)));

        byte[] tar = context.pack();
        assertTrue(tar.length > 0);
        Set<String> uploadEntries = new HashSet<>();
        try (TarArchiveInputStream in = new TarArchiveInputStream(new ByteArrayInputStream(tar))) {
            TarArchiveEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                uploadEntries.add(entry.getName().replace('\\', '/'));
            }
        }
        assertTrue(uploadEntries.stream().anyMatch(name -> name.endsWith("/work.txt")),
            "上传 tar 应包含会话工作区文件");
        assertTrue(uploadEntries.stream().anyMatch(name -> name.endsWith("/run.py")),
            "上传 tar 应包含技能目录文件");

        byte[] returnedTar = WorkbenchRemoteTar.pack(sessionDir, context.workspacePrefix(), List.of(),
            properties.getExecutorMaxTarBytes());
        Path target = tempDir.resolve("returned");
        WorkbenchRemoteTar.unpack(returnedTar, target, context.workspacePrefix(), 10 * 1024 * 1024);
        assertEquals("workspace", Files.readString(target.resolve("work.txt")));

        String workspacePath = context.workspace().display(sessionDir.resolve("work.txt").toString());
        String skillPath = context.workspace().display(skillDir.resolve("run.py").toString());
        assertTrue(workspacePath.startsWith("/" + context.workspacePrefix() + "/"));
        assertEquals("/data/skills/docx/run.py", skillPath);
    }

    @Test
    void usesRemoteExecutorWhenConfigured() throws Exception {
        Path sessionDir = tempDir.resolve("session-remote");
        Files.createDirectories(sessionDir);
        Files.writeString(sessionDir.resolve("before.txt"), "before");

        Path returnedSource = tempDir.resolve("returned-source");
        Files.createDirectories(returnedSource);
        Files.writeString(returnedSource.resolve("after.txt"), "after");

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setExecutorToken("test-token");
        WorkbenchRemoteContext context = WorkbenchRemoteContext.create(properties, "admin", sessionDir, List.of());
        byte[] returnedTar = WorkbenchRemoteTar.pack(returnedSource, context.workspacePrefix(), List.of(),
            10 * 1024 * 1024);

        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/executions", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.getRequestBody().readAllBytes();
            byte[] body = multipart(
                "{\"status\":\"COMPLETED\",\"exitCode\":0,\"stdout\":\"ok\",\"stderr\":\"\"}",
                returnedTar);
            exchange.getResponseHeaders().add("Content-Type", "multipart/form-data; boundary=test-boundary");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            properties.setExecutorUrl("http://127.0.0.1:" + server.getAddress().getPort());
            WorkbenchRemoteExecBackend backend = new WorkbenchRemoteExecBackend(properties, context);

            ExecResult result = backend.run(ExecSpec.of("echo ok"));

            assertEquals(ExecResult.Status.COMPLETED, result.status());
            assertEquals(0, result.exitCode());
            assertEquals("ok", result.stdout());
            assertEquals("Bearer test-token", authorization.get());
            assertEquals("after", Files.readString(sessionDir.resolve("after.txt")));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void retriesWithSkillsWhenSandboxWasRecreated() throws Exception {
        Path sessionDir = tempDir.resolve("session-recreate");
        Files.createDirectories(sessionDir);
        Path skillDir = tempDir.resolve("skills/docx-recreate");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("run.py"), "print('ok')");

        Path returnedSource = tempDir.resolve("returned-recreate");
        Files.createDirectories(returnedSource);

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.setExecutorToken("test-token");
        WorkbenchRemoteContext context = WorkbenchRemoteContext.create(properties, "admin", sessionDir,
            List.of(new WorkbenchSkillService.EnabledSkill(1L, 2L, "docx", "docx", "Word",
                true, skillDir)));
        byte[] returnedTar = WorkbenchRemoteTar.pack(returnedSource, context.workspacePrefix(), List.of(),
            10 * 1024 * 1024);

        java.util.concurrent.atomic.AtomicInteger requests = new java.util.concurrent.atomic.AtomicInteger();
        java.util.List<String> bodies = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/executions", exchange -> {
            int n = requests.incrementAndGet();
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String result = n == 2
                ? "{\"status\":\"LAUNCH_FAILED\",\"exitCode\":-1,\"stdout\":\"\",\"stderr\":\"SANDBOX_RECREATED\"}"
                : "{\"status\":\"COMPLETED\",\"exitCode\":0,\"stdout\":\"ok\",\"stderr\":\"\"}";
            byte[] body = multipart(result, returnedTar);
            exchange.getResponseHeaders().add("Content-Type", "multipart/form-data; boundary=test-boundary");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            properties.setExecutorUrl("http://127.0.0.1:" + server.getAddress().getPort());
            WorkbenchRemoteExecBackend backend = new WorkbenchRemoteExecBackend(properties, context);
            assertEquals(ExecResult.Status.COMPLETED, backend.run(ExecSpec.of("echo one")).status());
            // 第二次请求模拟沙箱重建；后端应带技能重试一次
            assertEquals(ExecResult.Status.COMPLETED, backend.run(ExecSpec.of("echo two")).status());

            assertEquals(3, requests.get());
            assertFalse(bodies.get(1).contains("\"includeSkills\":true"));
            assertTrue(bodies.get(2).contains("\"includeSkills\":true"));
        } finally {
            server.stop(0);
        }
    }

    private static byte[] multipart(String resultJson, byte[] workspaceTar) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--test-boundary\r\nContent-Disposition: form-data; name=\"result\"\r\n"
            + "Content-Type: application/json\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(resultJson.getBytes(StandardCharsets.UTF_8));
        out.write(("\r\n--test-boundary\r\nContent-Disposition: form-data; name=\"workspace\"; "
            + "filename=\"workspace.tar\"\r\nContent-Type: application/x-tar\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8));
        out.write(workspaceTar);
        out.write("\r\n--test-boundary--\r\n".getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }
}
