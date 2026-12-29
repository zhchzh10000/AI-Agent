package com.wanji.know.agent.workbench;

import org.springaicommunity.agent.common.exec.ExecBackend;
import org.springaicommunity.agent.common.exec.ExecHandle;
import org.springaicommunity.agent.common.exec.ExecResult;
import org.springaicommunity.agent.common.exec.ExecSpec;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

/**
 * 可取消的本地执行后端：在原 LocalExecBackend 行为基础上记录所有子进程，
 * 取消运行时强杀进程树，避免模型/工具调用继续占用资源。
 */
public final class CancellableLocalExecBackend implements ExecBackend {

    private static final AtomicLong HANDLE_SEQUENCE = new AtomicLong(System.currentTimeMillis());

    private final Path workingDirectory;

    private final boolean cleanEnvironment;

    private final Map<String, String> environment;

    private final List<String> shellCommand;

    private final long maxTimeoutMillis;

    private final Set<Process> processes = ConcurrentHashMap.newKeySet();

    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    public CancellableLocalExecBackend(Path workingDirectory, boolean cleanEnvironment,
            Map<String, String> environment, List<String> shellCommand, long maxTimeoutMillis) {
        this.workingDirectory = workingDirectory;
        this.cleanEnvironment = cleanEnvironment;
        this.environment = environment == null ? Map.of() : Map.copyOf(environment);
        this.shellCommand = shellCommand;
        this.maxTimeoutMillis = maxTimeoutMillis <= 0 ? 120000L : maxTimeoutMillis;
    }

    public static CancellableLocalExecBackend create(Path workingDirectory, Map<String, String> environment) {
        String os = System.getProperty("os.name", "").toLowerCase();
        List<String> shell = os.contains("win")
                ? List.of("cmd.exe", "/c")
                : List.of("/bin/bash", "-c");
        return create(workingDirectory, environment, 120);
    }

    public static CancellableLocalExecBackend create(Path workingDirectory, Map<String, String> environment,
            long maxTimeoutSeconds) {
        String os = System.getProperty("os.name", "").toLowerCase();
        List<String> shell = os.contains("win")
                ? List.of("cmd.exe", "/c")
                : List.of("/bin/bash", "-c");
        return new CancellableLocalExecBackend(workingDirectory, true, environment, shell,
                Math.max(1, maxTimeoutSeconds) * 1000L);
    }

    /** 强杀当前后端启动的全部进程树。 */
    public void killAll() {
        cancelled.set(true);
        for (Process process : processes) {
            killTree(process);
        }
        processes.clear();
    }

    @Override
    public ExecResult run(ExecSpec spec) {
        Process process;
        try {
            process = launch(spec);
        } catch (IOException e) {
            return ExecResult.launchFailed(e.getMessage());
        }
        processes.add(process);
        StringBuilder stdout = new StringBuilder();
        StringBuilder stderr = new StringBuilder();
        Thread stdoutReader = drain(process.getInputStream(), stdout);
        Thread stderrReader = drain(process.getErrorStream(), stderr);
        try {
            long effectiveTimeout = Math.max(1, Math.min(spec.timeoutMillis(), maxTimeoutMillis));
            boolean completed = process.waitFor(effectiveTimeout, TimeUnit.MILLISECONDS);
            if (cancelled.get()) {
                killTree(process);
                return ExecResult.interrupted(snapshot(stdout), "任务已取消");
            }
            if (!completed) {
                killTree(process);
                return ExecResult.timedOut(snapshot(stdout), snapshot(stderr));
            }
            stdoutReader.join(1000);
            stderrReader.join(1000);
            return ExecResult.completed(process.exitValue(), snapshot(stdout), snapshot(stderr));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            killTree(process);
            return ExecResult.interrupted(snapshot(stdout), e.getMessage());
        } finally {
            processes.remove(process);
        }
    }

    @Override
    public ExecHandle start(ExecSpec spec) {
        String id = "shell_" + HANDLE_SEQUENCE.incrementAndGet();
        try {
            Process process = launch(spec);
            if (cancelled.get()) {
                killTree(process);
            }
            processes.add(process);
            return new TrackingExecHandle(id, process);
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    private Process launch(ExecSpec spec) throws IOException {
        List<String> command = new ArrayList<>(shellCommand);
        command.add(spec.command());
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(false);
        if (workingDirectory != null) {
            processBuilder.directory(workingDirectory.toFile());
        }
        if (cleanEnvironment) {
            processBuilder.environment().clear();
        }
        processBuilder.environment().putAll(environment);
        processBuilder.environment().putAll(spec.env());
        return processBuilder.start();
    }

    private static String snapshot(StringBuilder buffer) {
        synchronized (buffer) {
            return buffer.toString();
        }
    }

    private static Thread drain(InputStream stream, StringBuilder target) {
        Thread reader = new Thread(() -> {
            try (BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(stream))) {
                String line;
                while ((line = bufferedReader.readLine()) != null) {
                    synchronized (target) {
                        target.append(line).append('\n');
                    }
                }
            } catch (IOException ignored) {
                // 进程结束或流关闭
            }
        });
        reader.setDaemon(true);
        reader.start();
        return reader;
    }

    private static void killTree(Process process) {
        if (process == null || !process.isAlive()) {
            return;
        }
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (Exception ignored) {
            // 个别平台不支持 descendants 时退化为杀主进程
        }
        process.destroy();
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private final class TrackingExecHandle implements ExecHandle {

        private final String id;

        private final Process process;

        private final StringBuilder stdout = new StringBuilder();

        private final StringBuilder stderr = new StringBuilder();

        private int lastStdoutPosition = 0;

        private int lastStderrPosition = 0;

        private TrackingExecHandle(String id, Process process) {
            this.id = id;
            this.process = process;
            drain(process.getInputStream(), this.stdout);
            drain(process.getErrorStream(), this.stderr);
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean isAlive() {
            boolean alive = process.isAlive();
            if (!alive) {
                processes.remove(process);
            }
            return alive;
        }

        @Override
        public String newOutput(String filterRegex) {
            StringBuilder result = new StringBuilder();
            synchronized (this.stdout) {
                String newStdout = filter(this.stdout.substring(this.lastStdoutPosition), filterRegex);
                if (!newStdout.isEmpty()) {
                    result.append("STDOUT:\n").append(newStdout);
                }
                this.lastStdoutPosition = this.stdout.length();
            }
            synchronized (this.stderr) {
                String newStderr = filter(this.stderr.substring(this.lastStderrPosition), filterRegex);
                if (!newStderr.isEmpty()) {
                    if (result.length() > 0) {
                        result.append('\n');
                    }
                    result.append("STDERR:\n").append(newStderr);
                }
                this.lastStderrPosition = this.stderr.length();
            }
            return result.toString();
        }

        @Override
        public int exitCode() {
            return process.exitValue();
        }

        @Override
        public void kill() {
            killTree(process);
            processes.remove(process);
        }

        private String filter(String output, String filterRegex) {
            if (filterRegex == null || filterRegex.isEmpty() || output.isEmpty()) {
                return output;
            }
            Pattern pattern = Pattern.compile(filterRegex);
            StringBuilder filtered = new StringBuilder();
            for (String line : output.split("\n")) {
                if (pattern.matcher(line).find()) {
                    filtered.append(line).append('\n');
                }
            }
            return filtered.toString();
        }
    }
}
