package com.wanji.know.agent.workbench;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillFile;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 扫描外部技能目录，把系统级技能包注册为 EXTERNAL 技能。
 *
 * <p>外部技能只登记元数据和目录，不把文件写入 ai_workbench_skill_file。
 * 用户实例通过软链接（无法创建软链接时回退为复制）物化到工作区。</p>
 *
 * <p>目录约定：{wanji.agent.workbench.external-skills-dir}/{skill-name}/SKILL.md</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
@Order(100)
public class ExternalWorkbenchSkillSync implements ApplicationRunner {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,63}$");

    private static final long MAX_SKILL_MD_BYTES = 512 * 1024;

    private final AiWorkbenchSkillMapper skillMapper;

    private final AiWorkbenchSkillFileMapper fileMapper;

    private final WorkbenchProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        try {
            sync();
        } catch (Exception e) {
            log.warn("外部工作台技能同步失败，已跳过: {}", e.getMessage());
        }
    }

    public int sync() throws IOException {
        String configured = properties.getExternalSkillsDir();
        if (configured == null || configured.isBlank()) {
            return 0;
        }
        Path root = Path.of(configured).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            log.info("外部技能目录不存在，跳过: {}", root);
            return 0;
        }

        int count = 0;
        Set<String> seen = new HashSet<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (Path dir : stream) {
                if (!Files.isDirectory(dir)) {
                    continue;
                }
                String dirName = dir.getFileName().toString();
                if (dirName.startsWith(".")) {
                    continue;
                }
                Path skillMd = dir.resolve("SKILL.md");
                if (!Files.isRegularFile(skillMd)) {
                    continue;
                }
                if (Files.size(skillMd) > MAX_SKILL_MD_BYTES) {
                    log.warn("外部技能 SKILL.md 过大，跳过: {}", skillMd);
                    continue;
                }
                String markdown = Files.readString(skillMd, StandardCharsets.UTF_8)
                    .replace("\r\n", "\n")
                    .replace('\r', '\n');
                ExternalMeta meta = parseMeta(dirName, markdown);
                if (meta == null) {
                    continue;
                }
                if (upsert(dir.toAbsolutePath().normalize(), meta)) {
                    seen.add(meta.name());
                    count++;
                }
            }
        }
        disableMissing(root, seen);
        log.info("外部工作台技能同步完成: {} 个，目录={}", count, root);
        return count;
    }

    /**
     * 目录中已经不存在的 EXTERNAL 技能标记为 disabled，避免页面继续展示不可用技能。
     * 只更新状态，不删除数据库记录和用户实例。
     */
    private void disableMissing(Path root, Set<String> seen) {
        List<AiWorkbenchSkill> externals = skillMapper.selectList(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getSource, "EXTERNAL"));
        Date now = new Date();
        for (AiWorkbenchSkill skill : externals) {
            if (seen.contains(skill.getName()) || !"active".equals(skill.getStatus())) {
                continue;
            }
            Path path = skill.getExternalPath() == null ? null : Path.of(skill.getExternalPath()).toAbsolutePath().normalize();
            if (path != null && Files.isDirectory(path) && path.startsWith(root)) {
                continue;
            }
            skill.setStatus("disabled");
            skill.setUpdateBy("system");
            skill.setUpdateTime(now);
            skillMapper.updateById(skill);
            log.info("外部技能目录已不存在，标记为 disabled: {}", skill.getName());
        }
    }

    private boolean upsert(Path dir, ExternalMeta meta) {
        AiWorkbenchSkill existing = skillMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getName, meta.name())
            .last("LIMIT 1"));
        if (existing != null && !"EXTERNAL".equals(existing.getSource())) {
            log.warn("外部技能与已有 {} 技能同名，跳过: {}", existing.getSource(), meta.name());
            return false;
        }

        Date now = new Date();
        AiWorkbenchSkill skill = existing;
        if (skill == null) {
            // 清理同公开命名空间的历史软删除记录，避免唯一键冲突
            skillMapper.purgeDeletedByScopeName("", meta.name());
            skill = new AiWorkbenchSkill();
            skill.setName(meta.name());
            skill.setSource("EXTERNAL");
            skill.setStatus("active");
            skill.setDelFlag("0");
            skill.setCreateBy("system");
            skill.setCreateTime(now);
        }
        skill.setDisplayName(meta.displayName());
        skill.setDescription(meta.description());
        skill.setVersion(meta.version());
        skill.setRequiresMcp(meta.requiresMcp());
        skill.setProducesFiles(meta.producesFiles() ? 1 : 0);
        skill.setExternalPath(dir.toString());
        skill.setSource("EXTERNAL");
        skill.setVisibility("PUBLIC");
        skill.setOwnerUserKey("");
        skill.setPublishStatus("APPROVED");
        if (skill.getPublishedAt() == null) {
            skill.setPublishedAt(now);
        }
        skill.setPublishedBy("system");
        skill.setStatus("active");
        skill.setUpdateBy("system");
        skill.setUpdateTime(now);

        if (existing == null) {
            skillMapper.insert(skill);
        } else {
            skillMapper.updateById(skill);
            // 外部技能不应保留数据库文件副本
            fileMapper.delete(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
                .eq(AiWorkbenchSkillFile::getSkillId, skill.getId()));
        }
        return true;
    }

    private ExternalMeta parseMeta(String fallbackName, String markdown) {
        Map<String, Object> frontmatter;
        try {
            frontmatter = readFrontmatter(markdown);
        } catch (Exception e) {
            log.warn("外部技能 SKILL.md frontmatter 解析失败，跳过: {}，{}", fallbackName, e.getMessage());
            return null;
        }

        String name = text(frontmatter.get("name"));
        if (name == null || name.isBlank()) {
            name = fallbackName;
        }
        name = name.trim().toLowerCase(Locale.ROOT);
        if (!NAME_PATTERN.matcher(name).matches()) {
            log.warn("外部技能名不合规，跳过: {}", name);
            return null;
        }

        String description = text(frontmatter.get("description"));
        if (description == null) {
            description = "";
        }
        description = description.replaceAll("\\s+", " ").trim();
        if (description.isEmpty()) {
            description = name;
        }
        if (description.length() > 1024) {
            description = description.substring(0, 1024);
        }

        String displayName = text(frontmatter.get("display-name"));
        if (displayName == null || displayName.isBlank()) {
            displayName = name;
        }
        displayName = displayName.trim();
        if (displayName.length() > 128) {
            displayName = displayName.substring(0, 128);
        }

        String version = text(frontmatter.get("version"));
        Object metadata = frontmatter.get("metadata");
        if (metadata instanceof Map<?, ?> map) {
            String metadataVersion = text(map.get("version"));
            if (metadataVersion != null && !metadataVersion.isBlank()) {
                version = metadataVersion;
            }
        }
        if (version == null || version.isBlank()) {
            version = "0.1.0";
        }
        version = version.trim();
        if (version.length() > 32) {
            version = version.substring(0, 32);
        }

        boolean producesFiles = true;
        Object produces = frontmatter.get("produces-files");
        if (produces != null) {
            producesFiles = Boolean.parseBoolean(String.valueOf(produces).trim());
        }

        String requiresMcp = joinMcp(frontmatter.get("requires-mcp"));
        if (requiresMcp != null && requiresMcp.length() > 512) {
            requiresMcp = requiresMcp.substring(0, 512);
        }

        return new ExternalMeta(name, displayName, description, version, producesFiles, requiresMcp);
    }

    /**
     * 使用 SafeConstructor 解析 frontmatter，禁止任意对象反序列化。
     */
    private static Map<String, Object> readFrontmatter(String markdown) {
        if (!markdown.startsWith("---\n")) {
            return Map.of();
        }
        int end = markdown.indexOf("\n---", 4);
        if (end < 0) {
            return Map.of();
        }
        String yamlText = markdown.substring(4, end);
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new SafeConstructor(options));
        Object value = yaml.load(yamlText);
        if (value instanceof Map<?, ?> map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> result = (Map<String, Object>) map;
            return result;
        }
        return Map.of();
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String joinMcp(Object value) {
        if (value == null) {
            return null;
        }
        List<String> items = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    items.add(String.valueOf(item).trim());
                }
            }
        } else {
            for (String item : String.valueOf(value).split(",")) {
                if (!item.isBlank()) {
                    items.add(item.trim());
                }
            }
        }
        return items.isEmpty() ? null : String.join(",", items);
    }

    private record ExternalMeta(String name, String displayName, String description, String version,
            boolean producesFiles, String requiresMcp) {
    }
}
