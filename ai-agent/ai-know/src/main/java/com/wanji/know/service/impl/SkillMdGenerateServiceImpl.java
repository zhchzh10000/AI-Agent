package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.dto.skill.SkillFileItem;
import com.wanji.know.dto.skill.SkillPackageGenerateResult;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.ISkillMdGenerateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 使用系统「模型管理」中已加载的默认 Chat 模型（getChatModel(null)）生成技能包 Markdown 草稿。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SkillMdGenerateServiceImpl implements ISkillMdGenerateService {

    private static final String SYS = "你是企业级智能体平台「技能包（Skill）」技术编辑。\n"
            + "根据用户给定的元信息，输出**仅有**一个 JSON 对象（不要 Markdown 围栏、不要前后解释），UTF-8，字段如下：\n"
            + "1) skillMd（string）：完整 SKILL.md 正文，GitHub 风格 Markdown。一级标题为技能展示名称或技能名；包含「能力说明」「适用场景」；"
            + "「工作流/使用方式」分步说明。若在 relatedDocs 中生成了 scripts/、references/、assets/ 下文件，须在 SKILL.md 中写清如何配合使用；若未生成某类文件则不要虚构目录内容。中文为主、简洁可执行。\n"
            + "2) relatedDocs（array）：按需附带的**工作区文件**（可为 0 条或多条），每项 {\"path\": \"...\", \"content\": \"...\"}；content 为完整 UTF-8 文本（说明用 Markdown，脚本用源码）。\n"
            + "   路径规则：必须以 / 开头，且只能落在 /scripts/、/references/、/assets/ 下；勿编造 SKILL.md（它单独在 skillMd 字段）。\n"
            + "   **按需判断**（不要为凑文件而生成用不到的内容）：\n"
            + "   - 若技能涉及本地自动化、批处理、格式转换、调用接口、数据处理、命令行工具等，再在 /scripts/ 下生成合适的脚本或配置示例（.py/.sh/.js 等），并可附带 README 说明依赖与运行方式；不需要脚本时不要生成 /scripts/ 下文件。\n"
            + "   - 若技能需要条款摘录、清单、模板、术语表、样例条文等可读参考，再在 /references/ 下生成对应 .md（或其它合适扩展名），并可附带 README 说明材料组织方式；不需要成套参考资料时不要强行塞满 references。\n"
            + "   - 若需要图标、示意图等静态资源说明，再在 /assets/ 下生成 README 等；否则可忽略 assets。\n"
            + "   relatedDocs 可为空数组，表示仅 SKILL.md 即可。\n"
            + "除上述 JSON 外不得输出任何字符。";

    private final ModelManager modelManager;

    @Override
    public SkillPackageGenerateResult generateSkillPackage(String skillName, String displayName, String description, String tags) {
        if (StringUtils.isEmpty(displayName) && StringUtils.isEmpty(description)) {
            throw new ServiceException("请至少填写展示名称或描述");
        }
        Object model = modelManager.getChatModel(null);
        if (!(model instanceof ChatModel)) {
            throw new ServiceException("未配置或当前默认模型不是对话（Chat）类型，请在系统「模型管理」中启用一路 Chat 模型");
        }
        ChatModel chatModel = (ChatModel) model;
        String user = "技能唯一标识 name: " + StrUtil.nullToEmpty(skillName) + "\n"
                + "展示名称: " + StrUtil.nullToEmpty(displayName) + "\n"
                + "技能描述: " + StrUtil.nullToEmpty(description) + "\n"
                + "标签: " + StrUtil.nullToEmpty(tags) + "\n"
                + "请生成上述 JSON（含 skillMd 与 relatedDocs）。";
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(SYS));
        messages.add(new UserMessage(user));
        try {
            var resp = chatModel.call(new Prompt(messages));
            if (resp.getResult() == null || resp.getResult().getOutput() == null) {
                return emptyResult("");
            }
            org.springframework.ai.chat.messages.Message out = resp.getResult().getOutput();
            String raw = "";
            if (out instanceof AssistantMessage am) {
                raw = StrUtil.nullToEmpty(am.getText());
            } else {
                raw = out.toString();
            }
            if (StrUtil.isBlank(raw)) {
                return emptyResult("");
            }
            return parseOrFallback(raw.trim());
        } catch (Exception e) {
            log.error("技能包草稿大模型生成失败", e);
            throw new ServiceException("生成失败: " + (e.getMessage() != null ? e.getMessage() : "请稍后重试"));
        }
    }

    private static SkillPackageGenerateResult emptyResult(String skillMd) {
        SkillPackageGenerateResult r = new SkillPackageGenerateResult();
        r.setSkillMd(skillMd);
        r.setRelatedFiles(List.of());
        return r;
    }

    private SkillPackageGenerateResult parseOrFallback(String raw) {
        String json = stripJsonFence(raw);
        try {
            JSONObject root = JSONUtil.parseObj(json);
            String skillMd = root.getStr("skillMd");
            if (StrUtil.isBlank(skillMd)) {
                log.warn("技能包生成 JSON 缺少 skillMd，回退为原始文本");
                return emptyResult(raw);
            }
            SkillPackageGenerateResult r = new SkillPackageGenerateResult();
            r.setSkillMd(skillMd);
            JSONArray arr = root.getJSONArray("relatedDocs");
            List<SkillFileItem> files = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.size(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    String path = normalizePath(o.getStr("path"));
                    String content = o.getStr("content");
                    if (!isAllowedGeneratedPath(path) || StrUtil.isBlank(content)) {
                        continue;
                    }
                    String name = fileNameFromPath(path);
                    files.add(new SkillFileItem(name, path, null, content));
                }
            }
            r.setRelatedFiles(files);
            return r;
        } catch (Exception e) {
            log.warn("技能包生成结果非预期 JSON，仅保留为 SKILL.md 草稿: {}", e.getMessage());
            return emptyResult(raw);
        }
    }

    private static String stripJsonFence(String raw) {
        String t = raw.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            if (nl > 0) {
                t = t.substring(nl + 1);
            }
            int end = t.lastIndexOf("```");
            if (end >= 0) {
                t = t.substring(0, end);
            }
        }
        return t.trim();
    }

    /** 统一为正斜杠、去首尾空白 */
    private static String normalizePath(String path) {
        if (path == null) {
            return "";
        }
        String p = path.trim().replace('\\', '/');
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return p;
    }

    /**
     * 仅允许技能包内的 scripts / references / assets 树，禁止 .. 等逃逸。
     */
    private static boolean isAllowedGeneratedPath(String path) {
        if (StrUtil.isBlank(path) || !path.startsWith("/") || path.contains("..")) {
            return false;
        }
        return path.startsWith("/scripts/")
                || path.startsWith("/references/")
                || path.startsWith("/assets/");
    }

    private static String fileNameFromPath(String path) {
        int slash = path.lastIndexOf('/');
        if (slash < 0 || slash >= path.length() - 1) {
            return path;
        }
        return path.substring(slash + 1);
    }
}
