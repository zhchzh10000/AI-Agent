package com.wanji.know.agent.workbench;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 工作台远程执行的工作区 tar 工具。
 *
 * <p>tar 条目只允许是相对路径，并严格限制条目数、总大小、符号链接和路径穿越。</p>
 */
final class WorkbenchRemoteTar {

    private static final int MAX_ENTRIES = 20_000;

    /** 工作模式工具完整输出的宿主缓存目录，不参与远程工作区 tar 往返。 */
    private static final String TOOL_CACHE_DIR = ".tool_cache";

    private WorkbenchRemoteTar() {
    }

    static byte[] pack(Path workspaceDir, String workspacePrefix, List<SkillMount> skillMounts,
            long maxBytes) throws IOException {
        List<PackedFile> files = new ArrayList<>();
        collect(workspaceDir, workspacePrefix, files);
        if (skillMounts != null) {
            for (SkillMount mount : skillMounts) {
                collect(mount.dir(), mount.remotePrefix(), files);
            }
        }
        files.sort(Comparator.comparing(PackedFile::entryName));

        long totalBytes = 0;
        for (PackedFile file : files) {
            if (Files.isDirectory(file.source())) {
                continue;
            }
            totalBytes += Files.size(file.source());
            if (totalBytes > maxBytes) {
                throw new IOException("工作区和技能总大小超过上限 " + maxBytes + " 字节");
            }
        }

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(buffer)) {
            // 不要用 TarArchiveEntry(File, ...)：它会读取 creationTime/ctime 并写成
            // LIBARCHIVE.* PAX 扩展头。Docker daemon 解包这类条目时会告警甚至中断连接。
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_GNU);
            for (PackedFile file : files) {
                boolean directory = Files.isDirectory(file.source());
                String name = directory && !file.entryName().endsWith("/")
                    ? file.entryName() + "/" : file.entryName();
                TarArchiveEntry entry = new TarArchiveEntry(name);
                entry.setLastModifiedTime(Files.getLastModifiedTime(file.source()));
                // 目录要显式写入，否则 Docker 解包时父目录会由 daemon 以 root:root 创建，
                // 沙箱用户 10001 无法在 /data/ws/{id} 下写文件。
                entry.setMode(directory ? 0755 : unixMode(file.source()));
                // 沙箱固定以 10001:10001 运行；tar 内直接写目标属主，
                // 避免依赖 Docker archive API 的 copyUIDGID 参数。
                entry.setUserId(10001);
                entry.setGroupId(10001);
                if (!directory) {
                    entry.setSize(Files.size(file.source()));
                }
                tar.putArchiveEntry(entry);
                if (!directory) {
                    Files.copy(file.source(), tar);
                }
                tar.closeArchiveEntry();
            }
        }
        return buffer.toByteArray();
    }

    /** 保留可执行位；非 POSIX 文件系统回退为 0644。 */
    private static int unixMode(Path file) {
        try {
            Object value = Files.getAttribute(file, "unix:mode");
            if (value instanceof Integer mode) {
                return mode & 0777;
            }
        } catch (Exception ignored) {
            // Windows 或非 POSIX 文件系统
        }
        return 0644;
    }

    static void unpack(byte[] tarBytes, Path workspaceDir, String workspacePrefix, long maxBytes)
            throws IOException {
        if (!isSafeRelativePath(workspacePrefix)) {
            throw new IOException("非法的工作区前缀: " + workspacePrefix);
        }
        Path root = workspaceDir.toAbsolutePath().normalize();
        Path staging = Files.createTempDirectory("ai-ws-return-");
        try {
            extract(tarBytes, staging, workspacePrefix, maxBytes);
            Path staged = staging.resolve(workspacePrefix).normalize();
            if (Files.isDirectory(staged)) {
                Files.createDirectories(root);
                copyTree(staged, root);
                deleteMissing(staged, root);
            }
        } finally {
            deleteRecursively(staging);
        }
    }

    private static void collect(Path root, String remotePrefix, List<PackedFile> files) throws IOException {
        if (!Files.isDirectory(root)) {
            return;
        }
        Path realRoot = root.toRealPath();
        try (Stream<Path> walk = Files.walk(realRoot)) {
            for (Path file : walk.filter(path -> Files.isRegularFile(path) || Files.isDirectory(path))
                .toList()) {
                Path relativePath = realRoot.relativize(file.toAbsolutePath().normalize());
                if (isToolCache(relativePath)) {
                    continue;
                }
                String relative = relativePath.toString().replace('\\', '/');
                String entryName = trimSlashes(remotePrefix);
                if (!relative.isEmpty()) {
                    entryName = entryName + "/" + relative;
                }
                if (isSafeRelativePath(entryName)) {
                    files.add(new PackedFile(entryName, file));
                }
            }
        }
    }

    private static boolean isToolCache(Path relativePath) {
        return relativePath.getNameCount() > 0
                && TOOL_CACHE_DIR.equals(relativePath.getName(0).toString());
    }

    private static void extract(byte[] tarBytes, Path staging, String workspacePrefix, long maxBytes)
            throws IOException {
        String prefix = trimSlashes(workspacePrefix) + "/";
        int entries = 0;
        long totalBytes = 0;
        try (TarArchiveInputStream tar = new TarArchiveInputStream(new ByteArrayInputStream(tarBytes))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                entries++;
                if (entries > MAX_ENTRIES) {
                    throw new IOException("回传 tar 条目数超过上限 " + MAX_ENTRIES);
                }
                String name = entry.getName().replace('\\', '/');
                if (!name.startsWith(prefix) || !isSafeRelativePath(name)) {
                    throw new IOException("非法的回传条目: " + name);
                }
                if (entry.isSymbolicLink() || entry.isLink()) {
                    throw new IOException("不接受符号链接条目: " + name);
                }
                Path target = staging.resolve(name).normalize();
                if (!target.startsWith(staging)) {
                    throw new IOException("回传条目越界: " + name);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                // 不能在这里 close(tar)：会关闭整个流，后续条目全部读不到。
                Files.copy(tar, target, StandardCopyOption.REPLACE_EXISTING);
                totalBytes += Files.size(target);
                if (totalBytes > maxBytes) {
                    throw new IOException("回传工作区总大小超过上限 " + maxBytes + " 字节");
                }
            }
        }
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> walk = Files.walk(from)) {
            for (Path path : walk.toList()) {
                Path target = to.resolve(from.relativize(path).toString()).normalize();
                if (!target.startsWith(to)) {
                    throw new IOException("复制越界: " + path);
                }
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteMissing(Path staged, Path workspace) throws IOException {
        List<Path> local;
        try (Stream<Path> walk = Files.walk(workspace)) {
            local = walk.filter(Files::isRegularFile).toList();
        }
        for (Path file : local) {
            Path relative = workspace.relativize(file);
            if (isToolCache(relative)) {
                continue;
            }
            if (!Files.exists(staged.resolve(relative))) {
                Files.deleteIfExists(file);
            }
        }
    }

    private static void deleteRecursively(Path target) {
        try (Stream<Path> walk = Files.walk(target)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // 临时目录清理失败不影响执行结果
        }
    }

    static boolean isSafeRelativePath(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String normalized = value.replace('\\', '/');
        if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) {
            return false;
        }
        for (String segment : normalized.split("/")) {
            if (segment.equals("..")) {
                return false;
            }
        }
        return true;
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

    record SkillMount(String name, Path dir, String remotePrefix) {
    }

    private record PackedFile(String entryName, Path source) {
    }
}
