package com.wanji.know.service.impl;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.IoUtil;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.dto.skill.SkillFileItem;
import com.wanji.know.dto.skill.SkillFilePayload;
import com.wanji.know.dto.skill.SkillWorkspaceState;
import com.wanji.know.mapper.AiSkillInstanceMapper;
import com.wanji.know.domain.AiSkillInstance;
import com.wanji.know.service.ISkillWorkspaceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * 技能工作区：用户草稿 / 个人实例 / 遗留全局目录。
 */
@Service
@Slf4j
public class SkillWorkspaceServiceImpl implements ISkillWorkspaceService {

    @Autowired
    private AiSkillInstanceMapper instanceMapper;

    private static final String WORKSPACE_DIR = "skill-workspace";
    private static final String USERS_DIR = "users";
    private static final String DRAFTS_DIR = "drafts";
    private static final String SKILLS_DIR = "skills";
    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z0-9]+([_-][a-z0-9]+)*$");
    private static final Pattern TEXT_NAME = Pattern
            .compile("(?i).+\\.(md|txt|json|ya?ml|yml|sh|js|ts|xml|csv|html?|css|py|bat|cmd)$");
    private static final long MAX_READ_BYTES = 5 * 1024 * 1024;

    /** zip 上传与解压防爆阈值 */
    private static final long MAX_ZIP_UPLOAD_BYTES = 52L * 1024 * 1024;
    private static final long MAX_UNZIP_TOTAL_BYTES = 120L * 1024 * 1024;
    private static final long MAX_UNZIP_ENTRY_BYTES = 48L * 1024 * 1024;
    private static final int MAX_ZIP_ENTRY_COUNT = 4000;

    @Override
    public SkillWorkspaceState initWorkspace(String skillName, String displayName, String ownerUsername) throws IOException {
        String sname = sanitizeSkillName(skillName);
        Path root = resolveEffectiveRoot(sname, ownerUsername);
        Files.createDirectories(root.resolve("references"));
        Files.createDirectories(root.resolve("scripts"));
        Files.createDirectories(root.resolve("assets"));
        Path skillMd = root.resolve("SKILL.md");
        if (!Files.exists(skillMd)) {
            String title = StringUtils.isNotEmpty(displayName) ? displayName.trim() : skillName;
            String body = "# " + title + "\n\n## 使用说明\n\n";
            Files.writeString(skillMd, body, StandardCharsets.UTF_8);
        }
        SkillWorkspaceState st = loadStateInternal(root, sname);
        st.setRootAbsPath(root.toString());
        return st;
    }

    @Override
    public void writeSkillMd(String skillName, String content, String ownerUsername) throws IOException {
        String sname = sanitizeSkillName(skillName);
        Path root = resolveEffectiveRoot(sname, ownerUsername);
        Path p = root.resolve("SKILL.md");
        ensureUnderRoot(root, p);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content == null ? "" : content, StandardCharsets.UTF_8);
    }

    @Override
    public SkillFileItem uploadToFolder(String skillName, String kind, MultipartFile file, String ownerUsername) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("空文件");
        }
        if (!"ref".equals(kind) && !"script".equals(kind) && !"asset".equals(kind)) {
            throw new ServiceException("kind 需为 ref、script 或 asset");
        }
        String orig = file.getOriginalFilename();
        if (StringUtils.isEmpty(orig) || orig.contains("/") || orig.contains("\\") || orig.contains(",")) {
            throw new ServiceException("非法文件名");
        }
        String sub = switch (kind) {
            case "ref" -> "references";
            case "asset" -> "assets";
            default -> "scripts";
        };
        String sname = sanitizeSkillName(skillName);
        Path root = resolveEffectiveRoot(sname, ownerUsername);
        Path target = root.resolve(sub).resolve(orig).normalize();
        ensureUnderRoot(root, target);
        Files.createDirectories(target.getParent());
        try (InputStream in = file.getInputStream()) {
            IoUtil.copy(in, Files.newOutputStream(target));
        }
        String vpath = "/" + sub + "/" + orig;
        String relToProfile = WORKSPACE_DIR + "/" + sname + "/" + sub + "/" + orig;
        String text = readTextIfSmall(target, orig);
        return new SkillFileItem(orig, vpath, relToProfile, text);
    }

    @Override
    public void deleteFile(String skillName, String virtualPath, String ownerUsername) throws IOException {
        if (StringUtils.isEmpty(virtualPath)) {
            return;
        }
        Path rel = toFsPath(virtualPath);
        if (rel.equals(Path.of("SKILL.md")) || rel.toString().replace('\\', '/').equals("SKILL.md")) {
            throw new ServiceException("不能删除 SKILL.md");
        }
        Path root = resolveEffectiveRoot(sanitizeSkillName(skillName), ownerUsername);
        Path del = root.resolve(rel).normalize();
        ensureUnderRoot(root, del);
        if (Files.isDirectory(del)) {
            throw new ServiceException("不能删除目录");
        }
        Files.deleteIfExists(del);
    }

    @Override
    public SkillWorkspaceState loadState(String skillName, String ownerUsername) throws IOException {
        String sname = sanitizeSkillName(skillName);
        Path root = resolveEffectiveRoot(sname, ownerUsername);
        SkillWorkspaceState st = loadStateInternal(root, sname);
        st.setRootAbsPath(root.toString());
        return st;
    }

    @Override
    public SkillWorkspaceState loadStateByInstance(String username, Long instanceId) throws IOException {
        if (instanceId == null || StringUtils.isEmpty(username)) {
            throw new ServiceException("实例或用户无效");
        }
        Path root = resolveUserInstanceRoot(username, instanceId);
        if (!Files.isDirectory(root)) {
            throw new ServiceException("个人工作区不存在");
        }
        String skillName = String.valueOf(instanceId);
        SkillWorkspaceState st = loadStateInternal(root, skillName);
        st.setRootAbsPath(root.toString());
        return st;
    }

    @Override
    public SkillWorkspaceState loadPartnerUserWorkspace(String username) throws IOException {
        if (StringUtils.isEmpty(username)) {
            throw new ServiceException("用户无效");
        }
        Path userRoot = resolveUserRoot(username);
        SkillWorkspaceState st = new SkillWorkspaceState();
        st.setRootAbsPath(userRoot.toString());
        if (!Files.isDirectory(userRoot)) {
            Files.createDirectories(userRoot.resolve(SKILLS_DIR));
            st.setWorkspaceFiles(List.of());
            st.setWorkspaceFolders(List.of("/skills"));
            return st;
        }
        List<SkillFileItem> files = new ArrayList<>();
        List<String> folders = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(userRoot)) {
            List<Path> all = walk.collect(Collectors.toList());
            for (Path p : all) {
                if (p.equals(userRoot)) {
                    continue;
                }
                Path rel = userRoot.relativize(p);
                String posix = posixPath(rel);
                if (posix.isEmpty()) {
                    continue;
                }
                if (Files.isDirectory(p)) {
                    folders.add("/" + posix);
                    continue;
                }
                if (!Files.isRegularFile(p)) {
                    continue;
                }
                String name = p.getFileName().toString();
                if (isWorkspaceJunkFile(name)) {
                    continue;
                }
                String v = "/" + posix;
                String sp = WORKSPACE_DIR + "/" + USERS_DIR + "/" + username + "/" + posix;
                String c = readTextIfSmall(p, name);
                files.add(new SkillFileItem(name, v, sp, c == null ? "" : c));
            }
        }
        folders.sort(Comparator.naturalOrder());
        st.setWorkspaceFiles(files);
        st.setWorkspaceFolders(folders);
        return st;
    }

    @Override
    public List<SkillFilePayload> collectFilesForDb(String skillName, String ownerUsername) throws IOException {
        Path root = resolveEffectiveRoot(sanitizeSkillName(skillName), ownerUsername);
        if (!Files.isDirectory(root)) {
            return Collections.emptyList();
        }
        List<SkillFilePayload> all = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path f : walk.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> posixPath(root.relativize(p))))
                    .collect(Collectors.toList())) {
                Path relToRoot = root.relativize(f);
                String posix = posixPath(relToRoot);
                if (posix.isEmpty()) {
                    continue;
                }
                String name = f.getFileName().toString();
                if (isWorkspaceJunkFile(name)) {
                    continue;
                }
                String v = "/" + posix;
                String c = readTextIfSmall(f, name);
                all.add(new SkillFilePayload(v, c == null ? "" : c));
            }
        }
        return all;
    }

    @Override
    public void replaceAllWorkspaceFiles(String skillName, List<SkillFilePayload> files,
            boolean preserveNonSkillOnEmptyBody, String ownerUsername) throws IOException {
        String sname = sanitizeSkillName(skillName);
        Path root = resolveEffectiveRoot(sname, ownerUsername);
        Files.createDirectories(root);
        /* 先快照再清空：JSON 可能未带二进制或 zip 导入后前端仍以空串占位，需从磁盘恢复 */
        Map<String, byte[]> snapshot = readWorkspaceSnapshotBytes(root);
        wipeWorkspaceChildren(root);
        if (files == null || files.isEmpty()) {
            return;
        }
        for (SkillFilePayload item : files) {
            if (item == null || StringUtils.isEmpty(item.getPath())) {
                continue;
            }
            String path = normalizeVirtualPath(item.getPath());
            if (path.contains("..") || !path.startsWith("/")) {
                throw new ServiceException("非法文件路径: " + item.getPath());
            }
            String rel = path.substring(1);
            if (rel.isEmpty()) {
                continue;
            }
            Path target = root.resolve(rel).normalize();
            ensureUnderRoot(root, target);
            Files.createDirectories(target.getParent());
            String body = item.getContent();
            boolean isSkillMd = "/SKILL.md".equalsIgnoreCase(path);
            if (isSkillMd) {
                Files.writeString(target, body == null ? "" : body, StandardCharsets.UTF_8);
                continue;
            }
            byte[] prev = snapshot.get(path);
            if (preserveNonSkillOnEmptyBody) {
                boolean missingOrEmpty = body == null || body.isEmpty();
                if (!missingOrEmpty) {
                    Files.writeString(target, body, StandardCharsets.UTF_8);
                } else if (prev != null && prev.length > 0) {
                    Files.write(target, prev);
                } else if (body != null) {
                    Files.writeString(target, "", StandardCharsets.UTF_8);
                }
                continue;
            }
            if (body == null) {
                if (prev != null) {
                    Files.write(target, prev);
                }
            } else {
                Files.writeString(target, body, StandardCharsets.UTF_8);
            }
        }
    }

    /** 清空前缓存工作区全部常规文件字节，虚拟路径（以 / 开头）为键 */
    private Map<String, byte[]> readWorkspaceSnapshotBytes(Path root) throws IOException {
        Map<String, byte[]> map = new HashMap<>();
        if (!Files.exists(root) || !Files.isDirectory(root)) {
            return map;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path f : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                String name = f.getFileName().toString();
                if (isWorkspaceJunkFile(name)) {
                    continue;
                }
                Path relToRoot = root.relativize(f);
                String posix = posixPath(relToRoot);
                if (posix.isEmpty()) {
                    continue;
                }
                String key = normalizeVirtualPath("/" + posix);
                map.put(key, Files.readAllBytes(f));
            }
        }
        return map;
    }

    @Override
    public void mergeWorkspaceFiles(String skillName, List<SkillFilePayload> files, String ownerUsername)
            throws IOException {
        if (files == null || files.isEmpty()) {
            return;
        }
        String sname = sanitizeSkillName(skillName);
        Path root = resolveEffectiveRoot(sname, ownerUsername);
        Files.createDirectories(root);
        for (SkillFilePayload item : files) {
            if (item == null || StringUtils.isEmpty(item.getPath())) {
                continue;
            }
            String path = normalizeVirtualPath(item.getPath());
            if (path.contains("..") || !path.startsWith("/")) {
                throw new ServiceException("非法文件路径: " + item.getPath());
            }
            String rel = path.substring(1);
            if (rel.isEmpty()) {
                continue;
            }
            Path relNorm = Path.of(rel.replace('\\', '/')).normalize();
            String posix = posixPath(relNorm).replace('\\', '/').trim().toLowerCase(Locale.ROOT);
            if ("skill.md".equals(posix)) {
                throw new ServiceException("请使用 SKILL.md 专属接口写入主文档");
            }
            Path target = root.resolve(relNorm).normalize();
            ensureUnderRoot(root, target);
            Files.createDirectories(target.getParent());
            Files.writeString(target, item.getContent() == null ? "" : item.getContent(), StandardCharsets.UTF_8);
        }
    }

    @Override
    public void moveWorkspaceIfPresent(String fromSkillName, String toSkillName) throws IOException {
        String from = sanitizeSkillName(fromSkillName);
        String to = sanitizeSkillName(toSkillName);
        if (from.equals(to)) {
            return;
        }
        Path fromRoot = resolveLegacyRoot(from);
        Path toRoot = resolveLegacyRoot(to);
        if (!Files.exists(fromRoot)) {
            return;
        }
        if (Files.exists(toRoot)) {
            throw new ServiceException("目标技能工作区目录已存在，无法重命名技能目录");
        }
        Files.createDirectories(toRoot.getParent());
        Files.move(fromRoot, toRoot);
    }

    @Override
    public void deleteWorkspaceIfPresent(String skillName) throws IOException {
        if (StringUtils.isEmpty(skillName)) {
            return;
        }
        String sname = sanitizeSkillName(skillName);
        Path root;
        try {
            root = resolveLegacyRoot(sname);
        } catch (ServiceException e) {
            log.warn("跳过工作区删除，技能英文名不合法: {}", skillName);
            return;
        }
        if (!Files.exists(root)) {
            return;
        }
        log.info("删除技能工作区目录: {}", root);
        if (!FileUtil.del(root.toFile()) && Files.exists(root)) {
            deleteRecursively(root);
        }
        if (Files.exists(root)) {
            throw new IOException("技能工作区目录未能完全删除: " + root);
        }
    }

    @Override
    public String readSkillMdPreviewLines(String skillName, int lineCount, String ownerUsername) throws IOException {
        if (lineCount <= 0) {
            return null;
        }
        Path root = resolveEffectiveRoot(sanitizeSkillName(skillName), ownerUsername);
        Path md = locateSkillMdFile(root);
        if (md == null) {
            return null;
        }
        String raw = readTextFileLenient(md);
        return firstNLines(raw, lineCount);
    }

    @Override
    public String readSkillMdContent(String skillName, int maxChars) throws IOException {
        return readSkillMdContent(skillName, maxChars, null);
    }

    private String readSkillMdContent(String skillName, int maxChars, String ownerUsername) throws IOException {
        Path root = resolveEffectiveRoot(sanitizeSkillName(skillName), ownerUsername);
        Path md = locateSkillMdFile(root);
        if (md == null) {
            return null;
        }
        String raw = readTextFileLenient(md);
        if (raw == null) {
            return null;
        }
        if (maxChars > 0 && raw.length() > maxChars) {
            return raw.substring(0, maxChars) + "\n\n…（内容过长已截断）";
        }
        return raw;
    }

    @Override
    public boolean hasNonEmptySkillMd(String skillName, String ownerUsername) throws IOException {
        Path root = resolveEffectiveRoot(sanitizeSkillName(skillName), ownerUsername);
        Path md = locateSkillMdFile(root);
        if (md == null) {
            return false;
        }
        String s = readTextFileLenient(md);
        return StringUtils.isNotEmpty(s != null ? s.trim() : "");
    }

    @Override
    public boolean hasNonEmptySkillMd(String skillName) throws IOException {
        return hasNonEmptySkillMd(skillName, null);
    }

    private static String firstNLines(String text, int n) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        String norm = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = norm.split("\n", -1);
        int take = Math.min(n, lines.length);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < take; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString();
    }

    private static String normalizeVirtualPath(String path) {
        String p = path.trim().replace('\\', '/');
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return p;
    }

    @Override
    public SkillWorkspaceState importWorkspaceFromZip(String skillName, String displayName, MultipartFile zipFile,
            String ownerUsername) throws IOException {
        if (zipFile == null || zipFile.isEmpty()) {
            throw new ServiceException("请上传 zip 压缩包");
        }
        if (zipFile.getSize() > MAX_ZIP_UPLOAD_BYTES) {
            throw new ServiceException("压缩包大小不能超过约 50MB");
        }
        String orig = zipFile.getOriginalFilename();
        String lower = orig == null ? "" : orig.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".zip")) {
            throw new ServiceException("请上传扩展名为 .zip 的压缩包");
        }

        String sname = sanitizeSkillName(skillName);
        Path unpackParent = Files.createTempDirectory("skill-zip-import-");
        Path unpackRoot = unpackParent.resolve("unpack");
        Files.createDirectories(unpackRoot);
        Path tmpZip = unpackParent.resolve("upload.zip");
        try {
            Files.copy(zipFile.getInputStream(), tmpZip, StandardCopyOption.REPLACE_EXISTING);
            unzipSafe(tmpZip, unpackRoot);

            Path contentRoot = detectSkillPackageRoot(unpackRoot);
            if (contentRoot == null) {
                throw new ServiceException("压缩包内未找到 SKILL.md：请将其放在压缩包根目录，或单层文件夹内（如 my-skill/SKILL.md）");
            }

            Path workspaceRoot = resolveEffectiveRoot(sname, ownerUsername);
            wipeWorkspaceChildren(workspaceRoot);
            copyTree(contentRoot, workspaceRoot);
            purgeMacOsMetadataFiles(workspaceRoot);
            normalizeSkillMdFilename(workspaceRoot);
            normalizeWorkspaceTextFilesToUtf8(workspaceRoot);
            ensureSkillMdAfterImport(workspaceRoot);

            SkillWorkspaceState st = loadStateInternal(workspaceRoot, sname);
            st.setRootAbsPath(workspaceRoot.toString());
            return st;
        } finally {
            deleteRecursively(unpackParent);
        }
    }

    /**
     * 解压 zip：优先 UTF-8 条目名；若遇非 UTF-8 文件名（常见于 Windows 资源管理器打包），依次尝试 GB18030、ISO-8859-1，
     * 最后再试 ZipInputStream + GB18030（规避 ZipFile 对 UTF-8 flag 的强制解码）。
     */
    private void unzipSafe(Path zipPath, Path destDir) throws IOException {
        Charset gb18030 = Charset.forName("GB18030");
        List<Charset> zipFileCharsets = List.of(StandardCharsets.UTF_8, gb18030, StandardCharsets.ISO_8859_1);
        IOException charsetFailure = null;
        for (Charset charset : zipFileCharsets) {
            try {
                wipeWorkspaceChildren(destDir);
                unzipWithZipFile(zipPath, destDir, charset);
                return;
            } catch (IOException e) {
                if (!isZipEntryNameCharsetFailure(e)) {
                    throw e;
                }
                charsetFailure = e;
                log.warn("zip 条目名 {} 解码失败: {}", charset.name(), e.getMessage());
            }
        }
        try {
            wipeWorkspaceChildren(destDir);
            unzipWithZipInputStream(zipPath, destDir, gb18030);
        } catch (IOException e) {
            if (charsetFailure != null) {
                throw new ServiceException(
                        "无法解析压缩包内文件名编码，请用 UTF-8 重新打包，或在 Windows 下用「压缩为 ZIP」而非第三方工具")
                        .setDetailMessage(charsetFailure.toString());
            }
            throw e;
        }
    }

    private static boolean isZipEntryNameCharsetFailure(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof CharacterCodingException) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String m = msg.toLowerCase(Locale.ROOT);
                if (m.contains("malformed") && m.contains("input")) {
                    return true;
                }
                if (m.contains("input length =")) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    private void unzipWithZipFile(Path zipPath, Path destDir, Charset charset) throws IOException {
        Path base = destDir.normalize().toAbsolutePath();
        byte[] buf = new byte[8192];
        long totalWritten = 0;
        int entryCount = 0;
        try (ZipFile zf = new ZipFile(zipPath.toFile(), charset)) {
            java.util.Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRY_COUNT) {
                    throw new ServiceException("压缩包内文件条目过多");
                }
                String name = normalizeZipEntryPath(entry.getName());
                if (name == null) {
                    continue;
                }
                if (entry.isDirectory() || name.endsWith("/")) {
                    continue;
                }

                Path out = base.resolve(name).normalize().toAbsolutePath();
                ensureUnderZipBase(base, out);
                Files.createDirectories(out.getParent());

                long entryWritten = 0;
                try (InputStream in = zf.getInputStream(entry);
                        OutputStream os = Files.newOutputStream(out, StandardOpenOption.CREATE,
                                StandardOpenOption.TRUNCATE_EXISTING)) {
                    int read;
                    while ((read = in.read(buf)) > 0) {
                        entryWritten += read;
                        totalWritten += read;
                        if (entryWritten > MAX_UNZIP_ENTRY_BYTES) {
                            throw new ServiceException("压缩包内单个文件过大");
                        }
                        if (totalWritten > MAX_UNZIP_TOTAL_BYTES) {
                            throw new ServiceException("解压后总体积过大");
                        }
                        os.write(buf, 0, read);
                    }
                }
            }
        }
    }

    private void unzipWithZipInputStream(Path zipPath, Path destDir, Charset charset) throws IOException {
        Path base = destDir.normalize().toAbsolutePath();
        byte[] buf = new byte[8192];
        long totalWritten = 0;
        int entryCount = 0;
        try (InputStream fis = Files.newInputStream(zipPath);
                ZipInputStream zis = new ZipInputStream(fis, charset)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRY_COUNT) {
                    throw new ServiceException("压缩包内文件条目过多");
                }
                String name = normalizeZipEntryPath(entry.getName());
                if (name == null) {
                    zis.closeEntry();
                    continue;
                }
                if (entry.isDirectory() || name.endsWith("/")) {
                    zis.closeEntry();
                    continue;
                }

                Path out = base.resolve(name).normalize().toAbsolutePath();
                ensureUnderZipBase(base, out);
                Files.createDirectories(out.getParent());

                long entryWritten = 0;
                try (OutputStream os = Files.newOutputStream(out, StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING)) {
                    int read;
                    while ((read = zis.read(buf)) > 0) {
                        entryWritten += read;
                        totalWritten += read;
                        if (entryWritten > MAX_UNZIP_ENTRY_BYTES) {
                            throw new ServiceException("压缩包内单个文件过大");
                        }
                        if (totalWritten > MAX_UNZIP_TOTAL_BYTES) {
                            throw new ServiceException("解压后总体积过大");
                        }
                        os.write(buf, 0, read);
                    }
                }
                zis.closeEntry();
            }
        }
    }

    /**
     * 去掉前导斜杠、拒绝 .. 片段与绝对路径逃逸
     */
    private static String normalizeZipEntryPath(String rawName) {
        if (rawName == null || rawName.isEmpty()) {
            return null;
        }
        String s = rawName.replace('\\', '/');
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        if (s.isEmpty()) {
            return null;
        }
        for (String p : s.split("/")) {
            if (p.isEmpty()) {
                continue;
            }
            if (isMacOsMetadataPathSegment(p)) {
                return null;
            }
            if (".".equals(p) || "..".equals(p)) {
                throw new ServiceException("压缩包内含非法路径");
            }
        }
        return s;
    }

    private static void ensureUnderZipBase(Path baseAbs, Path candidate) {
        Path b = baseAbs.normalize().toAbsolutePath();
        Path c = candidate.normalize().toAbsolutePath();
        if (!c.startsWith(b)) {
            throw new ServiceException("压缩包内含非法路径");
        }
    }

    /**
     * 在解压目录中寻找含 SKILL.md 的包根（根目录或唯一一层子目录）。
     */
    private Path detectSkillPackageRoot(Path unpackRoot) throws IOException {
        Path mdHere = locateSkillMdFile(unpackRoot);
        if (mdHere != null) {
            Path parent = mdHere.getParent();
            return parent == null ? unpackRoot : parent;
        }
        List<Path> subdirs = tryListNonHiddenDirectories(unpackRoot);
        /* 单层包装：解压后仅此一子目录且其中含 SKILL.md */
        Path single = soleMeaningfulSubdir(subdirs);
        if (single != null) {
            Path nested = locateSkillMdFile(single);
            if (nested != null && nested.getParent() != null) {
                return nested.getParent().normalize().toAbsolutePath();
            }
        }
        return null;
    }

    private Path soleMeaningfulSubdir(List<Path> subdirs) {
        List<Path> real = subdirs.stream()
                .filter(p -> {
                    String n = p.getFileName().toString();
                    return !"__MACOSX".equalsIgnoreCase(n);
                })
                .collect(Collectors.toList());
        return real.size() == 1 ? real.get(0) : null;
    }

    private List<Path> tryListNonHiddenDirectories(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isDirectory)
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return !name.startsWith(".") && !"__MACOSX".equalsIgnoreCase(name);
                    })
                    .collect(Collectors.toList());
        }
    }

    /** 返回 SKILL.md 或 skill.md 的路径（若存在） */
    private static Path locateSkillMdFile(Path dir) {
        if (!Files.isDirectory(dir)) {
            return null;
        }
        Path a = dir.resolve("SKILL.md");
        if (Files.isRegularFile(a)) {
            return a;
        }
        Path b = dir.resolve("skill.md");
        return Files.isRegularFile(b) ? b : null;
    }

    private void wipeWorkspaceChildren(Path workspaceRoot) throws IOException {
        Files.createDirectories(workspaceRoot);
        try (Stream<Path> s = Files.list(workspaceRoot)) {
            List<Path> children = s.collect(Collectors.toList());
            for (Path child : children) {
                deleteRecursively(child);
            }
        }
    }

    private void copyTree(Path source, Path target) throws IOException {
        Path src = source.normalize().toAbsolutePath();
        Path dst = target.normalize().toAbsolutePath();
        Files.walkFileTree(src, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Path relative = src.relativize(dir);
                Path destDir = dst.resolve(relative);
                Files.createDirectories(destDir);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path relative = src.relativize(file);
                Path destFile = dst.resolve(relative).normalize().toAbsolutePath();
                Files.createDirectories(destFile.getParent());
                Files.copy(file, destFile, StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void normalizeSkillMdFilename(Path workspaceRoot) throws IOException {
        Path upper = workspaceRoot.resolve("SKILL.md");
        if (Files.isRegularFile(upper)) {
            return;
        }
        Path lower = workspaceRoot.resolve("skill.md");
        if (Files.isRegularFile(lower)) {
            Files.move(lower, upper, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 将工作区内文本文件统一转为 UTF-8（zip 导入常见 GBK 编码） */
    private void normalizeWorkspaceTextFilesToUtf8(Path workspaceRoot) throws IOException {
        try (Stream<Path> walk = Files.walk(workspaceRoot)) {
            for (Path f : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                String name = f.getFileName().toString();
                if (!TEXT_NAME.matcher(name).matches()) {
                    continue;
                }
                if (Files.size(f) > MAX_READ_BYTES) {
                    continue;
                }
                String text = decodeTextBytes(Files.readAllBytes(f));
                Files.writeString(f, text, StandardCharsets.UTF_8);
            }
        }
    }

    /** 删除 macOS 压缩/拷贝产生的元数据文件（{@code ._*、.DS_Store}） */
    private void purgeMacOsMetadataFiles(Path workspaceRoot) throws IOException {
        if (!Files.isDirectory(workspaceRoot)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(workspaceRoot)) {
            for (Path f : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                String name = f.getFileName().toString();
                if (isWorkspaceJunkFile(name)) {
                    Files.deleteIfExists(f);
                }
            }
        }
    }

    /** Zip 解压后与原包一致，不强行创建 references/scripts/assets；只要存在 SKILL.md */
    private void ensureSkillMdAfterImport(Path workspaceRoot) throws IOException {
        Path md = workspaceRoot.resolve("SKILL.md");
        if (!Files.isRegularFile(md)) {
            throw new ServiceException("导入后仍未找到 SKILL.md，请检查压缩包结构");
        }
    }

    private void deleteRecursively(Path path) throws IOException {
        if (Files.notExists(path)) {
            return;
        }
        if (Files.isDirectory(path)) {
            try (Stream<Path> walk = Files.walk(path)) {
                List<Path> rev = walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
                for (Path p : rev) {
                    Files.deleteIfExists(p);
                }
            }
        } else {
            Files.deleteIfExists(path);
        }
    }

    private SkillWorkspaceState loadStateInternal(Path root, String skillName) throws IOException {
        SkillWorkspaceState st = new SkillWorkspaceState();
        Path md = root.resolve("SKILL.md");
        if (Files.exists(md)) {
            st.setSkillMd(readTextFileLenient(md));
        } else {
            st.setSkillMd("# 新技能\n\n## 使用说明\n\n");
        }
        if (isStandardWorkspaceLayout(root)) {
            st.setRefFiles(listSubtreeFilesFlat(root, "references", skillName));
            st.setScriptFiles(listSubtreeFilesFlat(root, "scripts", skillName));
            st.setAssetFiles(listSubtreeFilesFlat(root, "assets", skillName));
            st.setWorkspaceFiles(List.of());
        } else {
            st.setWorkspaceFiles(listAllWorkspaceFilesExceptSkillMd(root, skillName));
            st.setRefFiles(List.of());
            st.setScriptFiles(List.of());
            st.setAssetFiles(List.of());
        }
        return st;
    }

    /**
     * 顶层只允许 SKILL.md 与 references、scripts、assets 三个目录（可不存在），则为「自定义创建」树；
     * 否则（zip 内含其它目录或顶层文件）用 workspaceFiles 回显全貌。
     */
    private boolean isStandardWorkspaceLayout(Path workspaceRoot) throws IOException {
        if (!Files.isDirectory(workspaceRoot)) {
            return false;
        }
        try (Stream<Path> s = Files.list(workspaceRoot)) {
            for (Path c : s.collect(Collectors.toList())) {
                String n = c.getFileName().toString();
                if ("SKILL.md".equalsIgnoreCase(n) && Files.isRegularFile(c)) {
                    continue;
                }
                if (Files.isDirectory(c)
                        && ("references".equals(n) || "scripts".equals(n) || "assets".equals(n))) {
                    continue;
                }
                return false;
            }
        }
        return true;
    }

    private static String posixPath(Path pathRelativeToSkillRoot) {
        if (pathRelativeToSkillRoot == null) {
            return "";
        }
        return pathRelativeToSkillRoot.toString().replace('\\', '/');
    }

    /** references / scripts / assets 下的全部文件（任意深度），虚拟路径形如 /references/a/x.md */
    private List<SkillFileItem> listSubtreeFilesFlat(Path root, String subdir, String skillName) throws IOException {
        Path base = root.resolve(subdir);
        if (!Files.isDirectory(base)) {
            return List.of();
        }
        List<SkillFileItem> list = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(base)) {
            for (Path f : walk.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> posixPath(root.relativize(p))))
                    .collect(Collectors.toList())) {
                Path relToRoot = root.relativize(f);
                String name = f.getFileName().toString();
                if (isWorkspaceJunkFile(name)) {
                    continue;
                }
                String posix = posixPath(relToRoot);
                String v = "/" + posix;
                String sp = workspaceServerPath(skillName, relToRoot);
                String c = readTextIfSmall(f, name);
                list.add(new SkillFileItem(name, v, sp, c == null ? "" : c));
            }
        }
        return list;
    }

    /** 工作区内除 SKILL.md 外的全部常规文件（用于 zip / 非标布局回显） */
    private List<SkillFileItem> listAllWorkspaceFilesExceptSkillMd(Path root, String skillName) throws IOException {
        List<SkillFileItem> list = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path f : walk.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> posixPath(root.relativize(p))))
                    .collect(Collectors.toList())) {
                Path relToRoot = root.relativize(f);
                String posix = posixPath(relToRoot);
                if (posix.isEmpty() || "SKILL.md".equalsIgnoreCase(posix)) {
                    continue;
                }
                String name = f.getFileName().toString();
                if (isWorkspaceJunkFile(name)) {
                    continue;
                }
                String v = "/" + posix;
                String sp = workspaceServerPath(skillName, relToRoot);
                String c = readTextIfSmall(f, name);
                list.add(new SkillFileItem(name, v, sp, c == null ? "" : c));
            }
        }
        return list;
    }

    private static String workspaceServerPath(String skillName, Path relativeToWorkspaceRoot) {
        return WORKSPACE_DIR + "/" + skillName + "/" + posixPath(relativeToWorkspaceRoot);
    }

    /**
     * macOS 在 zip/拷贝时写入的 AppleDouble（{@code ._filename}，常见 4KB）与 {@code .DS_Store}。
     */
    private static boolean isMacOsMetadataPathSegment(String segment) {
        if (segment == null || segment.isEmpty()) {
            return false;
        }
        if ("__MACOSX".equalsIgnoreCase(segment) || ".DS_Store".equals(segment)) {
            return true;
        }
        return segment.startsWith("._");
    }

    private static boolean isMacOsMetadataFileName(String fileName) {
        return fileName != null && (fileName.startsWith("._") || ".DS_Store".equals(fileName));
    }

    /**
     * 工作区列表与快照中忽略的杂项文件：NFS 句柄暂存、macOS 元数据等。
     */
    private static boolean isWorkspaceJunkFile(String fileName) {
        return isNfsSillyRenameStub(fileName) || isMacOsMetadataFileName(fileName);
    }

    /**
     * NFS 在“仍有进程占用时删除原文件”会生成以 {@code .nfs} 打头的句柄暂存名，不纳入技能包列表
     */
    private static boolean isNfsSillyRenameStub(String fileName) {
        return fileName != null && fileName.startsWith(".nfs");
    }

    private String readTextIfSmall(Path f, String name) throws IOException {
        if (TEXT_NAME.matcher(name).matches()) {
            long size = Files.size(f);
            if (size > MAX_READ_BYTES) {
                return "";
            }
            return readTextFileLenient(f);
        }
        return "";
    }

    private String readTextFileLenient(Path f) throws IOException {
        long size = Files.size(f);
        if (size > MAX_READ_BYTES) {
            return "";
        }
        return decodeTextBytes(Files.readAllBytes(f));
    }

    private static String decodeTextBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        String utf8 = tryDecodeStrict(bytes, StandardCharsets.UTF_8);
        if (utf8 != null) {
            return utf8;
        }
        String gb = tryDecodeStrict(bytes, Charset.forName("GB18030"));
        if (gb != null) {
            return gb;
        }
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static String tryDecodeStrict(byte[] bytes, Charset charset) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private Path toFsPath(String virtualPath) {
        String p = virtualPath.replace('\\', '/').trim();
        if (p.startsWith("/")) {
            p = p.substring(1);
        }
        return Path.of(p);
    }

    @Override
    public Path resolveUserInstanceRootPath(String username, Long instanceId) {
        if (instanceId == null || StringUtils.isEmpty(username)) {
            throw new ServiceException("实例或用户无效");
        }
        return resolveUserInstanceRoot(username, instanceId);
    }

    @Override
    public String resolveUserWorkspaceRootAbsolutePath(String username) {
        if (StringUtils.isEmpty(username)) {
            throw new ServiceException("用户无效");
        }
        return resolveUserRoot(username).toString();
    }

    @Override
    public String buildInstanceWorkspaceRelPath(String username, Long instanceId) {
        return WORKSPACE_DIR + "/" + USERS_DIR + "/" + username + "/" + SKILLS_DIR + "/" + instanceId;
    }

    @Override
    public boolean instanceWorkspaceExists(String username, Long instanceId) {
        return Files.isDirectory(resolveUserInstanceRoot(username, instanceId));
    }

    @Override
    public int countInstanceFiles(String username, Long instanceId) {
        Path root = resolveUserInstanceRoot(username, instanceId);
        if (!Files.isDirectory(root)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            return (int) walk.filter(Files::isRegularFile)
                    .filter(p -> !isWorkspaceJunkFile(p.getFileName().toString()))
                    .count();
        } catch (IOException e) {
            return 0;
        }
    }

    @Override
    public boolean pathExists(Path path) {
        return path != null && Files.exists(path);
    }

    @Override
    public void promoteDraftOrLegacyToInstance(String username, String skillName, Long instanceId) throws IOException {
        String sname = sanitizeSkillName(skillName);
        Path target = resolveUserInstanceRoot(username, instanceId);
        Path draft = resolveUserDraftRoot(username, sname);
        Path legacy = resolveLegacyRoot(sname);
        if (Files.isDirectory(draft)) {
            copyWorkspaceTree(draft, target);
            deleteDirectoryQuietly(draft);
            return;
        }
        if (Files.isDirectory(legacy)) {
            copyWorkspaceTree(legacy, target);
            return;
        }
        if (!Files.isDirectory(target)) {
            initWorkspaceAtRoot(target, skillName);
        }
    }

    @Override
    public void copyWorkspaceTree(Path sourceRoot, Path targetRoot) throws IOException {
        if (sourceRoot == null || targetRoot == null) {
            return;
        }
        if (!Files.isDirectory(sourceRoot)) {
            throw new ServiceException("源工作区不存在");
        }
        Files.createDirectories(targetRoot);
        copyTree(sourceRoot, targetRoot);
        purgeMacOsMetadataFiles(targetRoot);
    }

    @Override
    public void deleteUserInstanceWorkspace(String username, Long instanceId) throws IOException {
        Path root = resolveUserInstanceRoot(username, instanceId);
        deleteDirectoryQuietly(root);
    }

    @Override
    public void deleteUserDraftWorkspace(String username, String skillName) throws IOException {
        deleteDirectoryQuietly(resolveUserDraftRoot(username, sanitizeSkillName(skillName)));
    }

    private Path resolveEffectiveRoot(String skillName, String ownerUsername) {
        if (StringUtils.isNotEmpty(ownerUsername) && instanceMapper != null) {
            AiSkillInstance owned = instanceMapper.selectOwnedBySkillName(ownerUsername, skillName);
            if (owned != null) {
                Path inst = resolveUserInstanceRoot(ownerUsername, owned.getId());
                if (Files.isDirectory(inst)) {
                    return inst;
                }
            }
            Path draft = resolveUserDraftRoot(ownerUsername, skillName);
            if (Files.isDirectory(draft)) {
                return draft;
            }
        }
        Path legacy = resolveLegacyRoot(skillName);
        if (Files.isDirectory(legacy)) {
            return legacy;
        }
        if (StringUtils.isNotEmpty(ownerUsername)) {
            return resolveUserDraftRoot(ownerUsername, skillName);
        }
        return legacy;
    }

    private Path resolveUserDraftRoot(String username, String skillName) {
        return Path.of(WanjiConfig.getProfile(), WORKSPACE_DIR, USERS_DIR, username, DRAFTS_DIR, skillName)
                .normalize();
    }

    private Path resolveUserRoot(String username) {
        return Path.of(WanjiConfig.getProfile(), WORKSPACE_DIR, USERS_DIR, username).normalize();
    }

    private Path resolveUserInstanceRoot(String username, Long instanceId) {
        return Path.of(WanjiConfig.getProfile(), WORKSPACE_DIR, USERS_DIR, username, SKILLS_DIR,
                String.valueOf(instanceId)).normalize();
    }

    private Path resolveLegacyRoot(String skillName) {
        if (!NAME_PATTERN.matcher(skillName).matches()) {
            throw new ServiceException("技能名称不合法");
        }
        return Path.of(WanjiConfig.getProfile(), WORKSPACE_DIR, skillName).normalize();
    }

    private void initWorkspaceAtRoot(Path root, String skillName) throws IOException {
        Files.createDirectories(root.resolve("references"));
        Files.createDirectories(root.resolve("scripts"));
        Files.createDirectories(root.resolve("assets"));
        Path skillMd = root.resolve("SKILL.md");
        if (!Files.exists(skillMd)) {
            Files.writeString(skillMd, "# " + skillName + "\n\n## 使用说明\n\n", StandardCharsets.UTF_8);
        }
    }

    private void deleteDirectoryQuietly(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        log.info("删除工作区目录: {}", root);
        if (!FileUtil.del(root.toFile()) && Files.exists(root)) {
            deleteRecursively(root);
        }
    }

    private Path resolveRoot(String skillName) {
        return resolveLegacyRoot(skillName);
    }

    private void ensureUnderRoot(Path root, Path absolute) {
        if (!absolute.normalize().startsWith(root.normalize())) {
            throw new ServiceException("非法路径");
        }
    }

    private String sanitizeSkillName(String name) {
        if (StringUtils.isEmpty(name)) {
            throw new ServiceException("技能名称为空");
        }
        return name.trim().toLowerCase();
    }

}
