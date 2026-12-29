package com.wanji.know.agent.workbench;

import com.wanji.common.config.WanjiConfig;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 工作台目录约定。
 *
 * <pre>
 * {profile}/workbench-workspace/users/{user}/
 *   sessions/{sessionId}/uploads
 *   sessions/{sessionId}/outputs
 *   skills/{instanceId}
 * </pre>
 */
@Component
public class WorkbenchPaths {

    public Path userRoot(String userKey) {
        return Path.of(WanjiConfig.getProfile(), "workbench-workspace", "users", safe(userKey))
            .toAbsolutePath()
            .normalize();
    }

    public Path sessionDir(String userKey, Long sessionId) {
        return userRoot(userKey).resolve("sessions").resolve(String.valueOf(sessionId)).normalize();
    }

    public Path skillDir(String userKey, Long instanceId) {
        return userRoot(userKey).resolve("skills").resolve(String.valueOf(instanceId)).normalize();
    }

    public Path ensureSessionDirs(String userKey, Long sessionId) throws IOException {
        Path dir = sessionDir(userKey, sessionId);
        Files.createDirectories(dir.resolve("uploads"));
        Files.createDirectories(dir.resolve("outputs"));
        return dir;
    }

    public Path ensureSkillDir(String userKey, Long instanceId) throws IOException {
        Path dir = skillDir(userKey, instanceId);
        Files.createDirectories(dir);
        return dir;
    }

    public String relativeToProfile(Path path) {
        Path profile = Path.of(WanjiConfig.getProfile()).toAbsolutePath().normalize();
        return profile.relativize(path.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    private static String safe(String userKey) {
        String value = userKey == null ? "default" : userKey.trim();
        if (value.isEmpty()) {
            value = "default";
        }
        return value.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
