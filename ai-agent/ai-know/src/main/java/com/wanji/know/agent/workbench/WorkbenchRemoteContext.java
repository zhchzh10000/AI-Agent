package com.wanji.know.agent.workbench;

import org.springaicommunity.agent.common.workspace.Workspace;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 一次工作台运行对应的远程沙箱上下文。
 *
 * <p>远程路径约定：</p>
 * <pre>
 * /data/ws/{sandboxId}       本轮会话工作区
 * /data/skills/{skillName}   本轮启用的技能
 * </pre>
 */
final class WorkbenchRemoteContext {

    private static final String SKILLS_PREFIX = "data/skills";

    private final WorkbenchProperties properties;

    private final Path sessionDir;

    private final String sandboxId;

    private final String workspacePrefix;

    private final List<WorkbenchRemoteTar.SkillMount> skillMounts;

    private final boolean includeHostProxy;

    private WorkbenchRemoteContext(WorkbenchProperties properties, Path sessionDir, String sandboxId,
            String workspacePrefix, List<WorkbenchRemoteTar.SkillMount> skillMounts, boolean includeHostProxy) {
        this.properties = properties;
        this.sessionDir = sessionDir.toAbsolutePath().normalize();
        this.sandboxId = sandboxId;
        this.workspacePrefix = workspacePrefix;
        this.skillMounts = List.copyOf(skillMounts);
        this.includeHostProxy = includeHostProxy;
    }

    static WorkbenchRemoteContext create(WorkbenchProperties properties, String userKey, Path sessionDir,
            List<WorkbenchSkillService.EnabledSkill> skills) {
        return create(properties, userKey, sessionDir, skills, true);
    }

    static WorkbenchRemoteContext create(WorkbenchProperties properties, String userKey, Path sessionDir,
            List<WorkbenchSkillService.EnabledSkill> skills, boolean includeHostProxy) {
        String sessionKey = sessionDir.getFileName() == null ? sessionDir.toString() : sessionDir.getFileName().toString();
        String sandboxId = sha256(userKey + ":" + sessionKey).substring(0, 40);
        String prefix = trimSlashes(properties.getExecutorWorkdirPrefix()) + "/" + sandboxId;
        if (!WorkbenchRemoteTar.isSafeRelativePath(prefix)) {
            throw new IllegalArgumentException("非法的工作台远程工作区前缀: " + prefix);
        }
        List<WorkbenchRemoteTar.SkillMount> mounts = new ArrayList<>();
        if (properties.isExecutorSyncSkills() && skills != null) {
            for (WorkbenchSkillService.EnabledSkill skill : skills) {
                if (skill.dir() == null || skill.name() == null || skill.name().isBlank()) {
                    continue;
                }
                String remotePrefix = SKILLS_PREFIX + "/" + skill.name();
                mounts.add(new WorkbenchRemoteTar.SkillMount(skill.name(), skill.dir(), remotePrefix));
            }
        }
        return new WorkbenchRemoteContext(properties, sessionDir, sandboxId, prefix, mounts, includeHostProxy);
    }

    String sandboxId() {
        return this.sandboxId;
    }

    String workspacePrefix() {
        return this.workspacePrefix;
    }

    String workspaceAbsolutePath() {
        return "/" + this.workspacePrefix;
    }

    List<WorkbenchRemoteTar.SkillMount> skillMounts() {
        return this.skillMounts;
    }

    /** 本轮是否启用了需要同步到沙箱的技能。 */
    boolean hasSkills() {
        return !this.skillMounts.isEmpty();
    }

    byte[] pack() throws java.io.IOException {
        return pack(true);
    }

    /**
     * 上传给执行器的 tar 以 {@code /data} 为根，避免 Docker archive API 写入只读根文件系统。
     * 例如沙箱内实际路径 {@code /data/ws/{id}}，tar 条目为 {@code ws/{id}/...}。
     */
    byte[] pack(boolean includeSkills) throws java.io.IOException {
        List<WorkbenchRemoteTar.SkillMount> uploadMounts = new ArrayList<>();
        if (includeSkills) {
            for (WorkbenchRemoteTar.SkillMount mount : this.skillMounts) {
                uploadMounts.add(new WorkbenchRemoteTar.SkillMount(mount.name(), mount.dir(),
                    stripDataPrefix(mount.remotePrefix())));
            }
        }
        return WorkbenchRemoteTar.pack(this.sessionDir, stripDataPrefix(this.workspacePrefix),
            uploadMounts, this.properties.getExecutorMaxTarBytes());
    }

    private static String stripDataPrefix(String value) {
        return value != null && value.startsWith("data/") ? value.substring("data/".length()) : value;
    }

    void unpack(byte[] tarBytes) throws java.io.IOException {
        WorkbenchRemoteTar.unpack(tarBytes, this.sessionDir, this.workspacePrefix,
            this.properties.getExecutorMaxTarBytes());
    }

    /**
     * 把宿主机技能路径映射成沙箱内路径，供 SkillsTool 展示给模型。
     */
    Workspace workspace() {
        return new Workspace() {
            @Override
            public Path root() {
                return sessionDir;
            }

            @Override
            public String display(String hostPath) {
                if (hostPath == null || hostPath.isBlank()) {
                    return hostPath;
                }
                Path path;
                try {
                    path = Path.of(hostPath).toAbsolutePath().normalize();
                } catch (Exception e) {
                    return hostPath;
                }
                if (path.startsWith(sessionDir)) {
                    return "/" + workspacePrefix + suffix(sessionDir.relativize(path));
                }
                for (WorkbenchRemoteTar.SkillMount mount : skillMounts) {
                    Path skillDir = mount.dir().toAbsolutePath().normalize();
                    if (path.startsWith(skillDir)) {
                        return "/" + mount.remotePrefix() + suffix(skillDir.relativize(path));
                    }
                }
                return hostPath;
            }
        };
    }

    /** 远程执行只透传与运行环境有关的变量，不带宿主机目录和凭据。 */
    Map<String, String> remoteEnv() {
        return remoteEnv(this.includeHostProxy);
    }

    static Map<String, String> remoteEnv(boolean includeHostProxy) {
        Map<String, String> env = new HashMap<>();
        copyIfPresent(env, "PATH");
        copyIfPresent(env, "LANG");
        copyIfPresent(env, "LC_ALL");
        copyIfPresent(env, "LC_CTYPE");
        copyIfPresent(env, "PYTHONIOENCODING");
        copyIfPresent(env, "PYTHONDONTWRITEBYTECODE");
        copyIfPresent(env, "SSL_CERT_FILE");
        copyIfPresent(env, "SSL_CERT_DIR");
        if (includeHostProxy) {
            copyIfPresent(env, "HTTP_PROXY");
            copyIfPresent(env, "HTTPS_PROXY");
            copyIfPresent(env, "NO_PROXY");
            copyIfPresent(env, "http_proxy");
            copyIfPresent(env, "https_proxy");
            copyIfPresent(env, "no_proxy");
        }
        return env;
    }

    private static String suffix(Path relative) {
        String value = relative.toString().replace('\\', '/');
        return value.isEmpty() ? "" : "/" + value;
    }

    private static String trimSlashes(String value) {
        String result = value == null ? "" : value.replace('\\', '/');
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("无法计算远程沙箱 ID", e);
        }
    }

    private static void copyIfPresent(Map<String, String> env, String key) {
        String value = System.getenv(key);
        if (value != null && !value.isBlank()) {
            env.put(key, value);
        }
    }
}
