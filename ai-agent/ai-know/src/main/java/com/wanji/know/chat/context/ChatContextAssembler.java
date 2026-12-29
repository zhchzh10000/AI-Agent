package com.wanji.know.chat.context;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.wanji.know.chat.retrieval.device.DeviceVocabularyService;
import com.wanji.know.chat.turn.ChatTurnPlan;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.chat.template.TemplateFieldHit;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.model.ModelManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 将人设、检索资料、历史对话组装为模型消息列表（KB 与 System 分离，预算可控）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatContextAssembler {

    private final ChatTurnConfig config;
    private final ModelManager modelManager;
    private final ChatTokenEstimator tokenEstimator;

    public String buildAgentSystemBase(AiAgent agent) {
        return buildAgentSystemBase(agent, false);
    }

    /**
     * 基础系统提示词（句末溯源感知版）。
     *
     * <p>{@code sentenceCiteEnabled} 为 true 时只改写第 4 条：把「正文中间不要插入引用标注」换成
     * 「逐句标注」，与 {@link #buildSentenceCiteRule(boolean)} 的追加规则保持一致，避免同一个 system prompt
     * 里新旧两条指令互相打架；同时明确禁止在末尾重复列出参考来源——展示端底部已有 ref-cards，
     * 模型再列一遍会出现两份参考来源。其余条款逐字不变。</p>
     */
    public String buildAgentSystemBase(AiAgent agent, boolean sentenceCiteEnabled) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个智能助手，名字是：").append(agent.getName()).append("。\n");
        if (StrUtil.isNotBlank(agent.getDescription())) {
            prompt.append("你的描述：").append(agent.getDescription()).append("。\n");
        }
        prompt.append("\n对话与回答要求：\n");
        prompt.append("1. 用户最新一条消息是需要回答的核心问题；若含「它/这个/还有吗」等指代，请结合上文对话理解其含义。\n");
        prompt.append("2. 若提供了【本轮参考资料】，须严格依据其中与最新问题相关的内容作答；主体须与最新问题一致，勿沿用已结束话题。\n");
        prompt.append("3. 若【本轮参考资料 — 用户上传附件】为唯一资料来源，只能使用附件正文中已有的信息，不得编造或引用附件以外的具体事实。\n");
        if (sentenceCiteEnabled) {
            prompt.append("4. 回答时直接作答；按后文「句末溯源」要求在句末标注来源编号，不要在回答末尾重复列出参考来源。\n");
        } else {
            prompt.append("4. 回答时直接作答，正文中间不要插入引用标注；可在末尾统一列出参考来源。\n");
        }
        prompt.append("5. 当用户要求「再次提取/重新提取」时，须基于原始参考资料重新提取，勿仅复述上一轮回答。\n");
        prompt.append("6. 只输出一次完整回答，不要重复段落。\n");
        return prompt.toString();
    }

    /**
     * 句末溯源标注规则（追加到 systemBase 末尾）。
     *
     * <p>仅在智能体开启句末溯源且本轮为知识库问答时，由调用方按条件追加；同时调用方应以
     * {@code buildAgentSystemBase(agent, true)} 生成基础提示词，使第 4 条不再要求「正文中间不要插入引用标注」。
     * 本规则在文案上仍显式声明优先级，防止旧提示词或对话历史里的相反要求盖过它。</p>
     *
     * <p>规则与 {@link com.wanji.know.chat.citation.SentenceCitationParser} 的识别能力对齐：
     * 标点后/行尾位置解析最稳；标点前（结论[1]。）、表格单元格内的标注解析不到会残留正文；
     * 附件无【文档N】编号，依据附件的句子不标注，避免错挂知识库文档。</p>
     */
    public static String buildSentenceCiteRule() {
        return buildSentenceCiteRule(false);
    }

    /**
     * 句末溯源标注规则（联网感知版）。
     *
     * @param hasWeb 本轮是否注入了联网检索材料。为 true 时追加「网络内容不标注」条款；
     *               为 false 时返回文本与旧版逐字一致，保证纯知识库场景零回归。
     */
    public static String buildSentenceCiteRule(boolean hasWeb) {
        String rule = "\n\n本智能体开启了「句末溯源」：凡依据上方【文档N】生成的句子（含转述、概括，只要关键事实来自文档），"
                + "都要标注来源编号，前端将据此高亮定位原文。"
                + "【优先级最高】以下要求优先于上文第 4 条中「正文中间不要插入引用标注」的约定，本轮必须逐句标注。位置规则：\n"
                + "- 有句末标点时，紧跟标点之后：这是结论。[1]；一句依据多篇连标：这是结论。[1][3]\n"
                + "- 不要放在标点之前（× 这是结论[1]。），不要插在句子中间\n"
                + "- 标题、列表项等无句末标点的行，直接放在该行行尾\n"
                + "- 表格单元格内不标注；依据附件（无【文档N】编号）的句子不标注\n"
                + "- 开场白、过渡句、你自己的推断等不依据任何文档的句子不标注\n"
                + "- 本轮无需画流程图/示意图，不要输出 ```mermaid 代码块；需要结构化说明时用文字列表，保证每句都能句末标注\n"
                + "编号只取参考资料中出现的【文档N】编号，禁止编造；正文中的方括号只允许用于本溯源标注，不得省略不写。"
                + "已逐句标注，无需再在末尾列出参考来源。\n";
        if (!hasWeb) {
            return rule;
        }
        return rule + "\n联网材料补充规则：\n"
                + "- 上方【材料N · 联网检索】中的内容没有【文档N】编号，依据网络内容生成的句子一律不标注\n"
                + "- 网络材料里出现的 [1]、【1】 等是网页原文，不属于引用标注，禁止照抄或套用\n"
                + "- 一句话同时使用知识库与网络信息时，请拆成两句，只给依据知识库的那一句标注\n";
    }

    /**
     * 设备一致性规则：用户问题明确指明设备时，只允许使用该设备的资料。
     * <p>由调用方在「设备感知检索开启 + 识别到设备 + 本轮有知识库材料」时追加。
     */
    public static String buildDeviceConsistencyRule(Set<String> devices) {
        if (CollUtil.isEmpty(devices)) {
            return "";
        }
        String names = String.join("、", devices);
        return "\n\n设备一致性要求（本轮识别设备：" + names + "）：\n"
                + "- 只能使用标题或正文「设备：」字段与上述设备一致的资料作答\n"
                + "- 不得使用其他设备的资料补充、类比或举例；资料不足时明确说明「未找到该设备的相关资料」\n"
                + "- 对话历史中其他设备的结论不得作为本轮依据\n"
                + "- 若资料涉及多种设备，必须按设备分组作答，不得混写原因或处理方法\n";
    }

    /**
     * 未识别到具体设备、但本轮资料涉及多种设备时的分组规则。
     */
    public static String buildMultiDeviceGroupingRule() {
        return "\n\n资料涉及多种设备：回答必须按设备分组，分别列出来源与处理方法，"
                + "不得把不同设备的原因或处理方式混在一起。\n";
    }

    /**
     * 从文档标题前缀（形如「西门子TX及SX贴片机-MARK点无法识别」）识别文档涉及的设备。
     * 仅用于未指明设备时的多设备提示，不作为检索过滤依据。
     */
    public static Set<String> detectDevicesFromTitles(List<KbDocumentResponse> documents) {
        if (CollUtil.isEmpty(documents)) {
            return Collections.emptySet();
        }
        Set<String> devices = new LinkedHashSet<>();
        for (KbDocumentResponse document : documents) {
            if (document == null || StrUtil.isBlank(document.getTitle())) {
                continue;
            }
            String title = document.getTitle().trim();
            int separator = title.indexOf('-');
            if (separator <= 0) {
                continue;
            }
            String prefix = title.substring(0, separator).trim();
            if (DeviceVocabularyService.isDeviceTag(prefix)) {
                devices.add(prefix);
            }
        }
        return devices;
    }

    public String buildRetrievalContextBlock(
            ChatTurnPlan plan,
            List<KbDocumentResponse> documents,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents) {
        return buildRetrievalContextBlock(plan, documents, webResults, attachmentContents, null, 0, 0);
    }

    public String buildRetrievalContextBlock(
            ChatTurnPlan plan,
            List<KbDocumentResponse> documents,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents,
            Long aiModelId,
            int systemBaseLen,
            int userMessageLen) {
        return buildRetrievalContextBlock(plan, documents, webResults, attachmentContents,
                aiModelId, systemBaseLen, userMessageLen, null);
    }

    /**
     * 在拼装同时把每个附件真正落进参考资料块的字符数回填到 {@code fedCharsByFile}，
     * 供前端"原始→送入"统计真实化（区别于切片后的长度——预算截断这一刀也应被计入）。
     */
    public String buildRetrievalContextBlock(
            ChatTurnPlan plan,
            List<KbDocumentResponse> documents,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents,
            Long aiModelId,
            int systemBaseLen,
            int userMessageLen,
            Map<Long, Integer> fedCharsByFile) {
        return buildRetrievalContextBlock(plan, documents, webResults, attachmentContents,
                aiModelId, systemBaseLen, userMessageLen, fedCharsByFile, null);
    }

    /**
     * 带全轮编号表的参考资料块组装：{@code registry} 非空时，{@code 【文档N】} 使用跨步骤的全局编号，
     * 且只对真正写入 prompt 的文档登记编号（预算截断的文档不占用编号）。
     * {@code registry} 为空时行为与旧版完全一致。
     */
    public String buildRetrievalContextBlock(
            ChatTurnPlan plan,
            List<KbDocumentResponse> documents,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents,
            Long aiModelId,
            int systemBaseLen,
            int userMessageLen,
            Map<Long, Integer> fedCharsByFile,
            DocumentNumberRegistry registry) {
        if (webResults == null) {
            webResults = List.of();
        }
        // 预置 0：附件预算若在拼接中截断/跳过某文件，统计据此判为"未送入"，而不是回退到切片后长度
        if (fedCharsByFile != null && CollUtil.isNotEmpty(attachmentContents)) {
            for (AiChatAttachment a : attachmentContents) {
                if (a != null && a.getId() != null) {
                    fedCharsByFile.putIfAbsent(a.getId(), 0);
                }
            }
        }
        StringBuilder block = new StringBuilder();
        int kbBudget = resolveKbBudget(aiModelId, systemBaseLen, userMessageLen);
        int attachmentBudget = resolveAttachmentBudget(aiModelId, systemBaseLen, userMessageLen);
        int used = 0;

        List<KbDocumentResponse> uniqueDocuments = dedupeDocuments(documents);
        boolean hasKb = CollUtil.isNotEmpty(uniqueDocuments);
        boolean hasWeb = CollUtil.isNotEmpty(webResults);
        boolean hasAttachments = CollUtil.isNotEmpty(attachmentContents);
        boolean attachmentOnly = hasAttachments && !hasKb && !hasWeb;

        if (attachmentOnly) {
            // 附件独占自己的预算槽（不再受 kbBudgetMaxChars 封顶）
            used = appendAttachmentSections(block, attachmentContents, attachmentBudget, used, fedCharsByFile);
        } else {
            // KB 与附件各自独立预算槽：附件优先占自己的预算，KB 用 kbBudget，互不挤占。
            // 旧 reserve 机制保留为「KB 池内对附件的额外让位」已被独立预算取代，这里直接各走各的。
            int kbWebBudget = kbBudget;
            used = appendKbSections(block, uniqueDocuments, kbWebBudget, 0, registry);
            used = appendWebSections(block, webResults, kbWebBudget, used);
            appendAttachmentSections(block, attachmentContents, attachmentBudget, 0, fedCharsByFile);
        }

        boolean hasRefs = block.length() > 0;
        if (hasRefs) {
            block.append("---\n");
            if (attachmentOnly) {
                block.append("【硬性要求】本轮仅有用户上传附件。你必须只依据上文附件正文作答，");
                block.append("不得使用预训练知识、常识或对话历史中未在附件正文出现的信息。");
                block.append("附件中找不到答案时，请明确说明「附件中未找到相关信息」，不得猜测或编造。\n");
            } else {
                block.append("请结合上述参考资料与对话历史，回答用户最新问题。");
                if (plan != null && plan.getTurnType() != null) {
                    block.append("（本轮类型：").append(plan.getTurnType().name()).append("）");
                }
                block.append("\n");
            }
            appendReferenceIndex(block, uniqueDocuments, webResults, attachmentContents, registry);
        }
        return block.toString();
    }

    /**
     * 模板填表场景的上下文块：字段→命中资料配对 + 模板原文骨架。
     * <p>
     * 骨架全文注入（用附件独立预算槽），每个字段标注其命中的知识库资料片段；
     * 未命中字段留空，由模型据提示词填「知识库未找到」。
     */
    public String buildTemplateContextBlock(
            List<AiChatAttachment> attachmentContents,
            List<TemplateFieldHit> fieldHits,
            Long aiModelId,
            int systemBaseLen,
            int userMessageLen) {
        return buildTemplateContextBlock(attachmentContents, fieldHits, aiModelId,
                systemBaseLen, userMessageLen, null);
    }

    public String buildTemplateContextBlock(
            List<AiChatAttachment> attachmentContents,
            List<TemplateFieldHit> fieldHits,
            Long aiModelId,
            int systemBaseLen,
            int userMessageLen,
            Map<Long, Integer> fedCharsByFile) {
        if (CollUtil.isEmpty(attachmentContents) || CollUtil.isEmpty(fieldHits)) {
            return "";
        }
        if (fedCharsByFile != null) {
            for (AiChatAttachment a : attachmentContents) {
                if (a != null && a.getId() != null) {
                    fedCharsByFile.putIfAbsent(a.getId(), 0);
                }
            }
        }
        StringBuilder block = new StringBuilder();
        int budget = resolveAttachmentBudget(aiModelId, systemBaseLen, userMessageLen);
        int used = 0;

        String header = "【待填写模板】\n"
                + "请按以下字段逐项从知识库资料取值填入；无对应内容时填「知识库未找到」，不得编造。\n\n";
        block.append(header);
        used += header.length();

        for (TemplateFieldHit hit : fieldHits) {
            String entry;
            if (hit.isHit()) {
                String src = hit.getSourceDocTitle() != null ? hit.getSourceDocTitle() : "知识库";
                String snippet = hit.getSnippet() != null ? hit.getSnippet() : "";
                entry = "【字段：" + hit.getLabel() + "】 来源：[" + src + "]\n" + snippet + "\n\n";
            } else {
                entry = "【字段：" + hit.getLabel() + "】 知识库未命中，请填「知识库未找到」\n\n";
            }
            if (used + entry.length() > budget) {
                break;
            }
            block.append(entry);
            used += entry.length();
        }

        // 模板原文骨架：作为输出结构参照，复用附件预算槽，超大则截断保底
        String skeletonHeader = "---\n【模板原文骨架】\n";
        block.append(skeletonHeader);
        used += skeletonHeader.length();
        appendAttachmentSections(block, attachmentContents, budget, used, fedCharsByFile);

        return block.toString();
    }

    private int computeAttachmentReserve(int totalBudget, List<AiChatAttachment> attachmentContents) {
        int needed = 0;
        for (AiChatAttachment att : attachmentContents) {
            if (att == null || StrUtil.isBlank(att.getContentText())) {
                continue;
            }
            needed += att.getFileName() != null ? att.getFileName().length() + 8 : 8;
            needed += att.getContentText().trim().length() + 4;
        }
        int minReserve = (int) (totalBudget * config.getAttachmentBudgetMinRatio());
        return Math.min(totalBudget, Math.max(minReserve, Math.min(needed, totalBudget)));
    }

    private int appendKbSections(
            StringBuilder block, List<KbDocumentResponse> uniqueDocuments, int budget, int used) {
        return appendKbSections(block, uniqueDocuments, budget, used, null);
    }

    /**
     * 追加知识库材料段。
     *
     * <p>{@code registry} 非空时使用跨步骤的全局编号，且只对真正写入 prompt 的文档登记编号：
     * 先 {@link DocumentNumberRegistry#previewNumber} 算出候选 section 长度做预算判断，
     * 通过后再 {@link DocumentNumberRegistry#register}，避免被预算截断的文档占用编号。</p>
     */
    private int appendKbSections(
            StringBuilder block, List<KbDocumentResponse> uniqueDocuments, int budget, int used,
            DocumentNumberRegistry registry) {
        if (CollUtil.isEmpty(uniqueDocuments)) {
            return used;
        }
        block.append("【本轮参考资料 — 知识库】\n\n");
        used += "【本轮参考资料 — 知识库】\n\n".length();
        for (int i = 0; i < uniqueDocuments.size(); i++) {
            KbDocumentResponse doc = uniqueDocuments.get(i);
            if (doc.getContent() == null || doc.getContent().trim().isEmpty()) {
                continue;
            }
            int number = registry != null ? registry.previewNumber(doc) : (i + 1);
            if (number <= 0) {
                continue;
            }
            String section = "【文档" + number + "】" + doc.getTitle() + "\n" + doc.getContent().trim() + "\n\n";
            if (used + section.length() > budget) {
                break;
            }
            if (registry != null) {
                registry.register(doc);
            }
            block.append(section);
            used += section.length();
        }
        return used;
    }

    private int appendWebSections(
            StringBuilder block, List<WebSearchResult> webResults, int budget, int used) {
        if (CollUtil.isEmpty(webResults)) {
            return used;
        }
        String header = "【本轮参考资料 — 网络检索】\n\n";
        if (used + header.length() > budget) {
            return used;
        }
        block.append(header);
        used += header.length();
        for (int i = 0; i < webResults.size(); i++) {
            WebSearchResult w = webResults.get(i);
            String content = sanitizeWebTextForPrompt(StrUtil.isNotBlank(w.getSnippet()) ? w.getSnippet() : "");
            if (StrUtil.isBlank(content)) {
                continue;
            }
            String title = sanitizeWebTextForPrompt(w.getTitle() != null ? w.getTitle() : "");
            String section = "【网络" + (i + 1) + "】" + title + "\n"
                    + content + "\n\n";
            if (used + section.length() > budget) {
                break;
            }
            block.append(section);
            used += section.length();
        }
        return used;
    }

    private int appendAttachmentSections(
            StringBuilder block, List<AiChatAttachment> attachmentContents, int budget, int used,
            Map<Long, Integer> fedCharsByFile) {
        if (CollUtil.isEmpty(attachmentContents)) {
            return used;
        }
        String header = "【本轮参考资料 — 用户上传附件】\n\n";
        if (used + header.length() > budget) {
            return used;
        }
        block.append(header);
        used += header.length();
        for (AiChatAttachment att : attachmentContents) {
            String body = att.getContentText() != null ? att.getContentText().trim() : "";
            if (body.isEmpty()) {
                continue;
            }
            Long attId = att.getId();
            String section = "【附件】" + att.getFileName() + "\n" + body + "\n\n";
            if (used + section.length() > budget) {
                // 截断保底：单 section 超预算时保留头部，而非整段丢弃（修复大附件全文进不去 prompt 的问题）。
                int remain = budget - used;
                int keep = config.getAttachmentTruncateKeepChars();
                String prefix = "【附件】" + att.getFileName() + "\n";
                if (remain > keep && remain - prefix.length() - 12 > 0) {
                    int headLen = remain - prefix.length() - 12;
                    String truncated = prefix + body.substring(0, Math.max(0, headLen))
                            + "\n…（已截断，仅保留前部）\n\n";
                    block.append(truncated);
                    used += truncated.length();
                    if (fedCharsByFile != null && attId != null) {
                        fedCharsByFile.put(attId, Math.max(0, headLen));
                    }
                    log.warn("[Context] 附件截断(部分保留) file={} budget={} used={} bodyLen={}",
                            att.getFileName(), budget, used, body.length());
                } else {
                    if (fedCharsByFile != null && attId != null) {
                        fedCharsByFile.put(attId, 0);
                    }
                    log.warn("[Context] 附件预算耗尽跳过 file={} budget={} used={} bodyLen={}",
                            att.getFileName(), budget, used, body.length());
                }
                break;
            }
            block.append(section);
            used += section.length();
            if (fedCharsByFile != null && attId != null) {
                fedCharsByFile.put(attId, body.length());
            }
        }
        return used;
    }

    private int resolveKbBudget(Long aiModelId, int systemBaseLen, int userMessageLen) {
        int floor = config.getKbBudgetChars();
        int maxCtx = resolveMaxContext(aiModelId);
        int historyEstimate = resolveHistoryBudgetEstimate(maxCtx);
        int reserve = systemBaseLen + userMessageLen + config.getContextReserveChars() + historyEstimate;
        int fromRatio = (int) (maxCtx * config.getKbBudgetContextRatio());
        int fromRemaining = Math.max(0, maxCtx - reserve);
        int scaled = Math.min(fromRatio, fromRemaining);
        int budget = Math.min(config.getKbBudgetMaxChars(), Math.max(floor, scaled));
        if (log.isDebugEnabled()) {
            log.debug("[Context] 参考资料预算 maxCtx={} effective={}", maxCtx, budget);
        }
        return Math.max(0, budget);
    }

    /**
     * 附件独立预算槽：基于模型真实剩余上下文计算，不受 kbBudgetMaxChars 封顶。
     * <p>
     * 修复本案 bug：附件与 KB 原共用 kbBudgetMaxChars 上限的单一池，大附件正文被挤掉/整段 break 丢弃。
     * 现按模型 maxContextChars × 比例算，并受 attachmentBudgetMaxChars 绝对上限与剩余容量约束。
     */
    private int resolveAttachmentBudget(Long aiModelId, int systemBaseLen, int userMessageLen) {
        int maxCtx = resolveMaxContext(aiModelId);
        int historyEstimate = resolveHistoryBudgetEstimate(maxCtx);
        int reserve = systemBaseLen + userMessageLen + config.getContextReserveChars() + historyEstimate;
        int fromRatio = (int) (maxCtx * config.getAttachmentBudgetContextRatio());
        int fromRemaining = Math.max(0, maxCtx - reserve);
        int budget = Math.min(fromRatio, fromRemaining);
        budget = Math.min(config.getAttachmentBudgetMaxChars(), Math.max(0, budget));
        if (log.isDebugEnabled()) {
            log.debug("[Context] 附件预算 maxCtx={} effective={}", maxCtx, budget);
        }
        return Math.max(0, budget);
    }

    private int resolveHistoryBudgetEstimate(int maxContextChars) {
        if (maxContextChars <= 20000) {
            return config.getHistoryBudgetChars();
        }
        return Math.min(
                config.getHistoryBudgetMaxChars(),
                (int) (maxContextChars * config.getHistoryBudgetContextRatio()));
    }

    private void appendReferenceIndex(
            StringBuilder block,
            List<KbDocumentResponse> uniqueDocuments,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents) {
        appendReferenceIndex(block, uniqueDocuments, webResults, attachmentContents, null);
    }

    /**
     * 参考资料索引。
     *
     * <p>{@code registry} 非空且已登记文档时（溯源开启的聚合路径）：知识库条目使用全轮全局编号，与正文
     * {@code 【文档N】} 对齐；因预算截断未进入 prompt 的文档不列出；网络/附件不再编号，
     * 避免与知识库编号混淆。其余情况保持旧行为。</p>
     */
    private void appendReferenceIndex(
            StringBuilder block,
            List<KbDocumentResponse> uniqueDocuments,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents,
            DocumentNumberRegistry registry) {
        // registry 非空但尚未登记任何文档（例如本轮只有附件、或知识库全部被预算截断）时，
        // 保持旧的索引文案，避免出现「编号与上方【文档N】一致」却没有文档的歧义。
        boolean useRegistry = registry != null && registry.size() > 0;
        block.append(useRegistry
                ? "\n---\n参考来源（编号与上方【文档N】一致；已按句标注，无需在正文末尾重复列出）：\n"
                : "\n若回答有依据，请在回答正文结束后统一标注：\n---\n参考来源：\n");
        int idx = 1;
        if (CollUtil.isNotEmpty(uniqueDocuments)) {
            if (useRegistry) {
                for (KbDocumentResponse doc : uniqueDocuments) {
                    Integer number = registry.numberOrNull(doc);
                    if (number == null) {
                        continue;
                    }
                    block.append("   ").append(number).append(". ").append(doc.getTitle()).append("\n");
                }
            } else {
                for (KbDocumentResponse doc : uniqueDocuments) {
                    block.append("   ").append(idx++).append(". ").append(doc.getTitle()).append("\n");
                }
            }
        }
        if (CollUtil.isNotEmpty(webResults)) {
            for (WebSearchResult w : webResults) {
                if (StrUtil.isNotBlank(w.getUrl())) {
                    block.append(useRegistry ? "   - [网络] " : "   " + idx++ + ". [网络] ")
                            .append(w.getTitle() != null ? w.getTitle() : "")
                            .append(" ").append(w.getUrl()).append("\n");
                }
            }
        }
        if (CollUtil.isNotEmpty(attachmentContents)) {
            for (AiChatAttachment att : attachmentContents) {
                block.append(useRegistry ? "   - [附件] " : "   " + idx++ + ". [附件] ")
                        .append(att.getFileName()).append("\n");
            }
        }
    }

    /**
     * 网页原文中的引用标记（形如 {@code [1]}、{@code 【1】}）：拼入 prompt 前剥离，
     * 避免模型把它们当作知识库【文档N】编号照抄，产生错误溯源。
     *
     * <p>只处理 1~2 位数字，避免误伤 {@code [2024]} 这类年份；限长也覆盖了实际知识库文档数量级。
     * 仅用于 prompt 注入文本，落库/前端展示的 references 仍保留网页原文。</p>
     */
    public static String sanitizeWebTextForPrompt(String text) {
        if (text == null) {
            return "";
        }
        if (text.isEmpty()) {
            return text;
        }
        return PROMPT_CITE_MARKER.matcher(text).replaceAll("");
    }

    /** 网页原文引用标记；见 {@link #sanitizeWebTextForPrompt(String)}。 */
    private static final Pattern PROMPT_CITE_MARKER = Pattern.compile("\\[\\d{1,2}\\]|【\\d{1,2}】");

    /**
     * 检索结果去重（与 buildRetrievalContextBlock 内部编号【文档N】共用同一份列表）：
     * 按内容前 300 字（超过 100 字取前 100）判重，剔除空正文。
     * 公开供后处理映射 [N] → 该列表下标 N-1，保证编号不同源问题不再出现。
     */
    public List<KbDocumentResponse> dedupeDocuments(List<KbDocumentResponse> documents) {
        if (CollUtil.isEmpty(documents)) {
            return List.of();
        }
        List<KbDocumentResponse> uniqueDocuments = new ArrayList<>();
        List<String> addedKeys = new ArrayList<>();
        for (KbDocumentResponse doc : documents) {
            String contentKey = contentKeyOf(doc);
            if (StrUtil.isBlank(contentKey)) {
                continue;
            }
            boolean isDuplicate = false;
            for (String addedKey : addedKeys) {
                if (isSameContentKey(contentKey, addedKey)) {
                    isDuplicate = true;
                    break;
                }
            }
            if (!isDuplicate) {
                addedKeys.add(contentKey);
                uniqueDocuments.add(doc);
            }
        }
        return uniqueDocuments;
    }

    /**
     * 文档判重键：trim 后取前 300 字；正文为空返回 null。
     * 与 {@link DocumentNumberRegistry} 共用，保证「提示词编号」与「后处理映射」口径一致。
     */
    static String contentKeyOf(KbDocumentResponse doc) {
        if (doc == null || doc.getContent() == null) {
            return null;
        }
        String content = doc.getContent().trim();
        if (content.isEmpty()) {
            return null;
        }
        return content.length() > 300 ? content.substring(0, 300) : content;
    }

    /** 判重口径：键完全相等，或双方都超过 100 字且前 100 字相等（沿用既有规则）。 */
    static boolean isSameContentKey(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return a.equals(b)
                || (a.length() > 100 && b.length() > 100
                        && a.substring(0, 100).equals(b.substring(0, 100)));
    }

    /**
     * 组装最终消息：System(人设) + 历史 + 参考资料块 + 用户原问。
     * <p>
     * 当 {@code historySummary} 非空（用户已手动压缩上下文）时，用摘要替换原始历史，
     * 使整体上下文占用降到 10% 以内；为空时走原有「近 N 轮原文 + 更早抽取式摘要」逻辑。
     */
    public List<Message> assembleMessages(
            String systemBase,
            String retrievalContextBlock,
            String userMessage,
            List<AiChatMessage> historyChronological,
            ChatTurnPlan plan,
            Long excludeMessageId,
            Long aiModelId,
            String historySummary) {
        List<Message> messages = new ArrayList<>();
        messages.add(new org.springframework.ai.chat.messages.SystemMessage(systemBase));

        int maxContextChars = resolveMaxContext(aiModelId);
        int fixedLen = systemBase.length() + userMessage.length()
                + (retrievalContextBlock != null ? retrievalContextBlock.length() : 0);
        int remaining = Math.max(0, maxContextChars - fixedLen);
        int historyBudget = resolveHistoryBudget(maxContextChars, remaining);

        if (StrUtil.isNotBlank(historySummary)) {
            // 手动压缩已生效：用摘要替换原始历史
            messages.add(new UserMessage("【历史摘要】（已压缩，仅供理解上下文，回答以最新问题与参考资料为准）\n" + historySummary));
        } else {
            List<Message> historyMessages = selectHistoryMessages(
                    historyChronological, plan, excludeMessageId, historyBudget);
            messages.addAll(historyMessages);
        }

        if (StrUtil.isNotBlank(retrievalContextBlock)) {
            messages.add(new UserMessage(retrievalContextBlock));
        }
        messages.add(new UserMessage(userMessage));
        return enforceTotalContextBudget(messages, maxContextChars);
    }

    /** 供无历史的单轮路径复用同一套字符 + token 预算裁剪。 */
    public List<Message> applyContextGuard(List<Message> messages, Long aiModelId) {
        return enforceTotalContextBudget(messages, resolveMaxContext(aiModelId));
    }

    private List<Message> enforceTotalContextBudget(List<Message> messages, int maxContextChars) {
        if (CollUtil.isEmpty(messages)) {
            return messages;
        }
        int maxTokens = config.getMaxContextTokens();
        boolean overChars = maxContextChars > 0 && sumMessageChars(messages) > maxContextChars;
        boolean overTokens = maxTokens > 0 && tokenEstimator.estimateMessages(messages) > maxTokens;
        if (!overChars && !overTokens) {
            return messages;
        }
        log.warn("[Context] 消息超预算截断 chars={}/{} tokens≈{}/{}",
                sumMessageChars(messages), maxContextChars,
                tokenEstimator.estimateMessages(messages), maxTokens);
        List<Message> trimmed = new ArrayList<>(messages);
        int guard = 0;
        while (exceedsBudget(trimmed, maxContextChars, maxTokens) && guard++ < 200) {
            boolean removed = false;
            for (int i = 1; i < trimmed.size() - 1; i++) {
                Message m = trimmed.get(i);
                if (m instanceof org.springframework.ai.chat.messages.SystemMessage) {
                    continue;
                }
                trimmed.remove(i);
                removed = true;
                break;
            }
            if (!removed) {
                break;
            }
        }
        if (exceedsBudget(trimmed, maxContextChars, maxTokens)) {
            Message lastUser = trimmed.get(trimmed.size() - 1);
            if (lastUser instanceof UserMessage userMsg && userMsg.getText() != null) {
                String text = userMsg.getText();
                int allow = text.length();
                if (maxContextChars > 0) {
                    int others = sumMessageChars(trimmed) - text.length();
                    allow = Math.min(allow, Math.max(0, maxContextChars - others));
                }
                if (maxTokens > 0) {
                    int otherTokens = tokenEstimator.estimateMessages(trimmed) - tokenEstimator.estimate(text);
                    int allowTokens = Math.max(0, maxTokens - otherTokens);
                    // token→字符的保守换算，取较小者，避免超界
                    int allowByTokens = (int) (allowTokens * Math.max(1.0, config.getCharsPerTokenCjk()));
                    allow = Math.min(allow, allowByTokens);
                }
                if (allow < text.length()) {
                    trimmed.set(trimmed.size() - 1, new UserMessage(text.substring(0, Math.max(0, allow))));
                }
            }
        }
        return trimmed;
    }

    private boolean exceedsBudget(List<Message> messages, int maxContextChars, int maxTokens) {
        if (maxContextChars > 0 && sumMessageChars(messages) > maxContextChars) {
            return true;
        }
        return maxTokens > 0 && tokenEstimator.estimateMessages(messages) > maxTokens;
    }

    private int sumMessageChars(List<Message> messages) {
        int sum = 0;
        for (Message m : messages) {
            if (m == null) {
                continue;
            }
            String text = m.getText();
            if (StrUtil.isNotBlank(text)) {
                sum += text.length();
            }
        }
        return sum;
    }

    /** 批量单轮等场景：System 与参考资料合并为一段（无历史）。 */
    public String buildLegacyCombinedSystemPrompt(
            AiAgent agent,
            List<KbDocumentResponse> documents,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents) {
        return buildLegacyCombinedSystemPrompt(agent, documents, webResults, attachmentContents, null, 0, 0);
    }

    public String buildLegacyCombinedSystemPrompt(
            AiAgent agent,
            List<KbDocumentResponse> documents,
            List<WebSearchResult> webResults,
            List<AiChatAttachment> attachmentContents,
            Long aiModelId,
            int systemBaseLen,
            int userMessageLen) {
        String base = buildAgentSystemBase(agent);
        String ctx = buildRetrievalContextBlock(
                null, documents, webResults, attachmentContents, aiModelId, systemBaseLen, userMessageLen);
        if (StrUtil.isBlank(ctx)) {
            boolean attachmentOnlyRequest = CollUtil.isNotEmpty(attachmentContents)
                    && CollUtil.isEmpty(documents) && CollUtil.isEmpty(webResults);
            if (attachmentOnlyRequest) {
                return base + "\n本轮用户上传了附件但未提取到可用正文，请说明无法从附件作答，不要编造内容。\n";
            }
            return base + "\n请基于你的知识回答问题。\n";
        }
        return base + "\n" + ctx;
    }

    private int resolveHistoryBudget(int maxContextChars, int remaining) {
        if (maxContextChars <= 20000) {
            return Math.min(config.getHistoryBudgetChars(), remaining);
        }
        int ratioBudget = Math.min(
                config.getHistoryBudgetMaxChars(),
                (int) (maxContextChars * config.getHistoryBudgetContextRatio()));
        return Math.min(ratioBudget, remaining);
    }

    private int resolveMaxContext(Long aiModelId) {
        try {
            int v = modelManager.getChatModelMaxContextChars(aiModelId);
            if (v > 0) {
                return v;
            }
        } catch (Exception ignored) {
            // use default
        }
        return 12000;
    }

    private List<Message> selectHistoryMessages(
            List<AiChatMessage> historyChronological,
            ChatTurnPlan plan,
            Long excludeMessageId,
            int historyBudget) {
        if (CollUtil.isEmpty(historyChronological) || historyBudget <= 0) {
            return Collections.emptyList();
        }
        int maxTurns = plan != null ? plan.getHistoryMaxTurns() : config.getMaxHistoryTurns();
        if (maxTurns <= 0) {
            return Collections.emptyList();
        }

        List<AiChatMessage> valid = new ArrayList<>();
        for (AiChatMessage msg : historyChronological) {
            if (msg == null || StrUtil.isBlank(msg.getContent())) {
                continue;
            }
            if (excludeMessageId != null && excludeMessageId.equals(msg.getId())) {
                continue;
            }
            if (!"user".equals(msg.getRole()) && !"assistant".equals(msg.getRole())) {
                continue;
            }
            valid.add(msg);
        }
        if (valid.isEmpty()) {
            return Collections.emptyList();
        }

        ChatTurnConfig.HistoryCompaction hc = config.getHistoryCompaction();
        if (hc == null || !hc.isEnabled()) {
            return selectHistoryVerbatim(valid, maxTurns * 2, historyBudget);
        }

        int recentMessages = Math.max(2, hc.getRecentTurnsVerbatim() * 2);
        if (valid.size() <= recentMessages) {
            return selectHistoryVerbatim(valid, valid.size(), historyBudget);
        }

        List<AiChatMessage> older = valid.subList(0, valid.size() - recentMessages);
        List<AiChatMessage> recent = valid.subList(valid.size() - recentMessages, valid.size());

        int summaryCap = Math.min(hc.getSummaryMaxChars(), Math.max(0, historyBudget / 2));
        String summary = buildEarlierSummary(older, summaryCap);

        List<Message> result = new ArrayList<>();
        int budgetForRecent = historyBudget;
        if (StrUtil.isNotBlank(summary)) {
            result.add(new UserMessage(summary));
            budgetForRecent = Math.max(0, historyBudget - summary.length());
        }
        result.addAll(selectHistoryVerbatim(recent, recent.size(), budgetForRecent));
        return result;
    }

    /** 取最近若干条原文消息（按预算从新到旧选取，最终按时间正序返回）。 */
    private List<Message> selectHistoryVerbatim(List<AiChatMessage> chronological, int maxMessages, int budget) {
        if (CollUtil.isEmpty(chronological) || budget <= 0 || maxMessages <= 0) {
            return Collections.emptyList();
        }
        List<Message> selectedDesc = new ArrayList<>();
        int used = 0;
        int count = 0;
        for (int i = chronological.size() - 1; i >= 0; i--) {
            if (count >= maxMessages) {
                break;
            }
            AiChatMessage msg = chronological.get(i);
            String content = msg.getContent();
            int len = content.length();
            if (used + len > budget) {
                break;
            }
            used += len;
            count++;
            if ("user".equals(msg.getRole())) {
                selectedDesc.add(new UserMessage(content));
            } else {
                selectedDesc.add(new org.springframework.ai.chat.messages.AssistantMessage(content));
            }
        }
        Collections.reverse(selectedDesc);
        return selectedDesc;
    }

    /**
     * 抽取式压缩更早历史：保留每轮用户问题与助手答案首句，按时间正序，整体不超过 cap 字符。
     * 不额外调用 LLM，避免每轮多一次往返延迟。
     */
    private String buildEarlierSummary(List<AiChatMessage> olderChronological, int cap) {
        if (CollUtil.isEmpty(olderChronological) || cap <= 0) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        for (AiChatMessage msg : olderChronological) {
            String content = StrUtil.trim(msg.getContent());
            if (StrUtil.isBlank(content)) {
                continue;
            }
            if ("user".equals(msg.getRole())) {
                lines.add("- 用户问：" + brief(content, 120));
            } else {
                lines.add("- 助手答：" + brief(firstSentence(content), 120));
            }
        }
        if (lines.isEmpty()) {
            return "";
        }
        String header = "【更早对话摘要】（仅供理解上下文，回答以最新问题与参考资料为准）\n";
        StringBuilder sb = new StringBuilder();
        // 从最新的较早条目向前累加，保证最贴近当前的上下文优先保留
        List<String> kept = new ArrayList<>();
        int used = header.length();
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i) + "\n";
            if (used + line.length() > cap) {
                break;
            }
            kept.add(0, line);
            used += line.length();
        }
        if (kept.isEmpty()) {
            return "";
        }
        sb.append(header);
        kept.forEach(sb::append);
        return sb.toString();
    }

    private String firstSentence(String text) {
        if (StrUtil.isBlank(text)) {
            return "";
        }
        String t = text.trim();
        int idx = -1;
        for (String sep : new String[]{"。", "！", "？", "\n", ". "}) {
            int p = t.indexOf(sep);
            if (p >= 0 && (idx < 0 || p < idx)) {
                idx = p + sep.length();
            }
        }
        return idx > 0 ? t.substring(0, idx).trim() : t;
    }

    private String brief(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }
}
