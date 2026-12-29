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
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 启动时把 classpath:workbench-skills/{docx,pptx,xlsx,skill-crafter}/SKILL.md
 * 幂等同步到 ai_workbench_skill / ai_workbench_skill_file。
 *
 * <p>表未初始化时只记录日志，不阻塞应用启动。</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BuiltinWorkbenchSkillSync implements ApplicationRunner {

    private static final Pattern URL_NAME = Pattern.compile("workbench-skills/([^/]+)/SKILL\\.md$");

    private final AiWorkbenchSkillMapper skillMapper;

    private final AiWorkbenchSkillFileMapper fileMapper;

    @Override
    public void run(ApplicationArguments args) {
        try {
            sync();
        } catch (Exception e) {
            log.warn("工作台内置技能同步失败（可能未执行 ai_workbench.sql），已跳过: {}", e.getMessage());
        }
    }

    public void sync() throws Exception {
        ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath*:workbench-skills/*/SKILL.md");
        int count = 0;
        for (Resource resource : resources) {
            String url = resource.getURL().toString();
            Matcher matcher = URL_NAME.matcher(url);
            String name = matcher.find() ? matcher.group(1) : null;
            if (name == null || name.isBlank()) {
                log.warn("无法从资源路径解析技能名: {}", url);
                continue;
            }
            String content;
            try (var in = resource.getInputStream()) {
                content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            WorkbenchSkillService.SkillMeta meta = WorkbenchSkillService.parseMeta(name, content);
            upsert(name, meta, content);
            count++;
        }
        log.info("工作台内置技能同步完成: {} 个", count);
    }

    private void upsert(String name, WorkbenchSkillService.SkillMeta meta, String content) {
        AiWorkbenchSkill skill = skillMapper.selectOne(new LambdaQueryWrapper<AiWorkbenchSkill>()
            .eq(AiWorkbenchSkill::getName, name)
            .last("LIMIT 1"));
        if (skill != null && !"BUILTIN".equals(skill.getSource()) && !"EXTERNAL".equals(skill.getSource())) {
            log.error("内置技能与已有 {} 技能同名，跳过覆盖: {}", skill.getSource(), name);
            return;
        }
        Date now = new Date();
        if (skill == null) {
            skill = new AiWorkbenchSkill();
            skill.setName(name);
            skill.setDisplayName(name);
            skill.setDescription(meta.description());
            skill.setSource("BUILTIN");
            skill.setVisibility("PUBLIC");
            skill.setOwnerUserKey("");
            skill.setPublishStatus("APPROVED");
            skill.setVersion("1.0.0");
            skill.setProducesFiles(meta.producesFiles() ? 1 : 0);
            skill.setStatus("active");
            skill.setDelFlag("0");
            skill.setCreateBy("system");
            skill.setCreateTime(now);
            skill.setPublishedAt(now);
            skill.setPublishedBy("system");
            skill.setUpdateTime(now);
            skillMapper.insert(skill);
        } else {
            skill.setDisplayName(name);
            skill.setDescription(meta.description());
            skill.setSource("BUILTIN");
            skill.setVisibility("PUBLIC");
            skill.setOwnerUserKey("");
            skill.setPublishStatus("APPROVED");
            if (skill.getPublishedAt() == null) {
                skill.setPublishedAt(now);
            }
            skill.setPublishedBy("system");
            skill.setVersion("1.0.0");
            skill.setProducesFiles(meta.producesFiles() ? 1 : 0);
            skill.setStatus("active");
            skill.setUpdateBy("system");
            skill.setUpdateTime(now);
            skillMapper.updateById(skill);
        }

        fileMapper.delete(new LambdaQueryWrapper<AiWorkbenchSkillFile>()
            .eq(AiWorkbenchSkillFile::getSkillId, skill.getId()));
        AiWorkbenchSkillFile file = new AiWorkbenchSkillFile();
        file.setSkillId(skill.getId());
        file.setFilePath("/SKILL.md");
        file.setFileContent(content);
        fileMapper.insert(file);
    }
}
