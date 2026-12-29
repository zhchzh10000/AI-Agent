package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.constant.HttpStatus;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.ChatPipelineResult;
import com.wanji.know.chat.ChatTurnPipelineService;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.chat.image.ChatImageTurnPreparer;
import com.wanji.know.chat.image.PreparedTurn;
import com.wanji.know.chat.citation.CitationResult;
import com.wanji.know.chat.citation.SentenceCitationParser;
import com.wanji.know.chat.citation.SentenceRef;
import com.wanji.know.chat.retrieval.StageEvent;
import com.wanji.know.chat.retrieval.StageProgressEmitter;
import com.wanji.know.constant.AgentScopeMode;
import com.wanji.know.constant.AgentType;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.domain.*;
import com.wanji.know.dto.general.GeneralAgentConfigSnapshot;
import com.wanji.know.dto.request.BatchSingleTurnRequest;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.response.BatchSingleTurnResult;
import com.wanji.know.dto.response.ChatResponseRsult;
import com.wanji.know.dto.response.DocumentReference;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.dto.response.MessageVersionItem;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.mapper.*;
import com.wanji.know.util.AgentKnowledgeIdResolver;
import com.wanji.know.model.ModelManager;
import com.wanji.know.model.ChatModelPromptFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.wanji.know.service.IAiChatAttachmentService;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.service.ISessionKnowledgeSelectionService;
import com.wanji.know.service.support.AccessibleKnowledgeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * 聊天服务实现类
 *
 * @author wanji
 * @date 2026-02-03
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiChatServiceImpl extends ServiceImpl<AiChatSessionMapper, AiChatSession> implements IAiChatService {

    private final AiAgentMapper aiAgentMapper;
    private final AiModelMapper aiModelMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiChatFeedbackMapper aiChatFeedbackMapper;
    private final AiChatMessageVersionMapper aiChatMessageVersionMapper;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final IAiDocumentsService aiDocumentsService;
    private final IAiChatAttachmentService aiChatAttachmentService;
    private final com.wanji.know.service.support.ChatMessagePersistService chatMessagePersistService;
    private final ISessionKnowledgeSelectionService sessionKnowledgeSelectionService;
    private final ModelManager modelManager;
    private final WebSearchHelper webSearchHelper;
    private final ChatTurnPipelineService chatTurnPipelineService;
    private final com.wanji.know.chat.context.ChatTokenEstimator tokenEstimator;
    private final SentenceCitationParser sentenceCitationParser;
    private final com.wanji.know.chat.context.ChatContextAssembler contextAssembler;
    private final com.wanji.common.core.redis.RedisCache redisCache;
    private final IGeneralAgentConfigService generalAgentConfigService;
    private final AccessibleKnowledgeResolver accessibleKnowledgeResolver;
    private final ChatModelCapabilityResolver capabilityResolver;
    private final ChatImageTurnPreparer chatImageTurnPreparer;
    private final PlatformTransactionManager transactionManager;

    /**
     * 同请求流缓存：(uniqueKey|消息指纹) -> 缓存条目，避免重复请求导致大模型被调用两次；10 秒过期
     */
    private static final long STREAM_CACHE_TTL_MS = 10_000L;
    /** 上下文压缩中标志的 Redis key 前缀：chat:compact:{sessionId}。SETNX 占位防多 Pod 并发压缩，TTL 兜底防异常不清理。 */
    private static final String COMPACT_KEY_PREFIX = "chat:compact:";
    /** 压缩中标志 TTL（秒）：压缩最长约 4 分钟，留足余量到 10 分钟，超时自动清除（防 Pod 崩溃后死锁）。 */
    private static final long COMPACT_KEY_TTL_SEC = 600L;
    /** SSE stage 事件最小间隔：避免同线程连续 onNext 在浏览器里显示为同一毫秒批量到达。 */
    private static final Duration STAGE_SSE_GAP = Duration.ofMillis(100);
    private static final ConcurrentHashMap<String, StreamCacheEntry> STREAM_CACHE = new ConcurrentHashMap<>();
    /**
     * 同 key 并发时只构建一次：锁对象
     */
    private static final ConcurrentHashMap<String, Object> STREAM_LOCKS = new ConcurrentHashMap<>();

    /**
     * 后台清理：STREAM_CACHE 的过期条目仅在「同 key 再次访问」时才被移除，若某 key 缓存后再无人访问会永久驻留；
     * STREAM_LOCKS 在流异常/挂起未走到 doFinally 时也会泄漏。用守护线程定期清扫，避免 JVM 内存 Map 无界增长。
     */
    private static final java.util.concurrent.ScheduledExecutorService STREAM_CACHE_CLEANER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "stream-cache-cleaner");
                t.setDaemon(true);
                return t;
            });

    /**
     * 附件压缩摘要专用线程池：callOpenAIChat 是阻塞 IO，不能用 ForkJoinPool.commonPool（阻塞任务会
     * 占满少量线程致后续排队退化成串行）。固定线程池适合阻塞 IO 并发；守护线程，JVM 退出即销毁。
     */
    private static final java.util.concurrent.ExecutorService ATTACHMENT_SUMMARY_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(8, r -> {
                Thread t = new Thread(r, "attachment-summary");
                t.setDaemon(true);
                return t;
            });

    static {
        // 每 30 秒清理一次过期流缓存：STREAM_CACHE 的过期条目仅在「同 key 再次访问」时才被移除，
        // 若某 key 缓存后再无人访问会永久驻留（内存泄漏）。STREAM_LOCKS 由 doFinally 在流收尾时移除，
        // 此处不强行清理锁，避免误删正在进行中的流所持锁对象（破坏 synchronized 并发控制）。
        STREAM_CACHE_CLEANER.scheduleAtFixedRate(() -> {
            try {
                long now = System.currentTimeMillis();
                STREAM_CACHE.entrySet().removeIf(e ->
                        e.getValue() == null || now - e.getValue().putTime > STREAM_CACHE_TTL_MS);
            } catch (Throwable t) {
                // 清理任务绝不能抛出导致调度器静默停止
            }
        }, 30, 30, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static final class StreamCacheEntry {
        final Flux<Map<String, String>> flux;
        final long putTime;

        StreamCacheEntry(Flux<Map<String, String>> flux) {
            this.flux = flux;
            this.putTime = System.currentTimeMillis();
        }

        StreamCacheEntry(Flux<Map<String, String>> flux, long putTime) {
            this.flux = flux;
            this.putTime = putTime;
        }

        boolean isExpired() {
            return System.currentTimeMillis() - putTime > STREAM_CACHE_TTL_MS;
        }
    }

    @Override
    @Transactional
    public ChatResponseRsult chat(ChatRequest request) {
        log.info("收到聊天请求：uniqueKey={}, sessionId={}, message={}",
                request.getUniqueKey(), request.getSessionId(), request.getMessage());

        // 1. 查找智能体（访问时不需要检查发布状态，只要存在即可）
        AiAgent agent = new AiAgent();
        agent.setUniqueKey(request.getUniqueKey());
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>()
                        .eq(AiAgent::getUniqueKey, request.getUniqueKey()));

        if (CollUtil.isEmpty(agents)) {
            throw new RuntimeException("智能体不存在！");
        }
        agent = agents.get(0);

        applyGeneralChatConfig(agent, request);
        ensureKnowledgeSelectionForChat(agent, request, resolveCurrentUserIdQuietly());

        // 2. 获取或创建会话
        AiChatSession session = resolveSessionForChat(agent, request);

        // 3. 保存用户消息
        Long userMessageId = insertUserMessageAndBindAttachments(session, request);

        long syncPipelineStart = System.nanoTime();
        Long webUid = null;
        Long webDid = null;
        if (SecurityUtils.getLoginUser() != null) {
            webUid = SecurityUtils.getUserId();
            webDid = SecurityUtils.getDeptId();
        }
        ChatPipelineResult pipeline = chatTurnPipelineService.execute(
                agent, session.getId(), request, null, webUid, webDid);
        List<KbDocumentResponse> searchResults = pipeline.getSearchResults();
        List<WebSearchResult> webResults = pipeline.getWebResults();
        fillKbRefDocumentIds(request, searchResults);
        if (CollUtil.isNotEmpty(webResults)) {
            request.setWebSearchRefs(new java.util.ArrayList<>(webResults));
        } else {
            request.setWebSearchRefs(null);
        }
        log.info("系统提示词长度: {}, turnType={}", pipeline.totalPromptChars(),
                pipeline.getTurnPlan() != null ? pipeline.getTurnPlan().getTurnType() : "single");

        List<Message> messages = pipeline.getMessages();
        log.info("[耗时] 同步聊天-检索与拼消息(至调用模型前): {} ms | 知识库命中={} 联网条数={}",
                msSinceNanos(syncPipelineStart), searchResults.size(), webResults.size());

        // 6. 调用OpenAI API
        long tLlmSync = System.nanoTime();
        String aiReply = callOpenAIChat(messages, request.getAiModelId());
        log.info("[耗时] 同步聊天-大模型整段调用: {} ms", msSinceNanos(tLlmSync));

        // 如果返回的内容仍然是完整的AssistantMessage对象字符串，尝试再次提取
        if (aiReply != null && aiReply.startsWith("AssistantMessage")) {
            log.warn("检测到返回内容仍然是完整对象字符串，尝试再次提取");
            int textContentIndex = aiReply.indexOf("textContent=");
            if (textContentIndex > 0) {
                int start = textContentIndex + "textContent=".length();
                // 优先查找 ",metadata"（注意前面有逗号），这是最可靠的结束标记
                int metadataIndex = aiReply.indexOf(",metadata", start);
                int end;

                if (metadataIndex > start) {
                    // 找到了,metadata，这就是结束位置
                    end = metadataIndex;
                } else {
                    // 如果没有找到,metadata，尝试找结束括号]
                    int closingBracket = aiReply.indexOf("]", start);
                    if (closingBracket > start) {
                        end = closingBracket;
                    } else {
                        end = aiReply.length();
                    }
                }

                String extractedText = aiReply.substring(start, end).trim();
                if (!extractedText.isEmpty() && !extractedText.equals("null")) {
                    log.info("二次提取成功，内容: {}",
                            extractedText.length() > 100 ? extractedText.substring(0, 100) + "..." : extractedText);
                    aiReply = extractedText;
                } else {
                    log.error("二次提取失败，提取的文本为空，start={}, end={}, 原始内容前200字符: {}",
                            start, end, aiReply.length() > 200 ? aiReply.substring(0, 200) : aiReply);
                }
            } else {
                log.error("二次提取失败，未找到textContent=标记，原始内容前200字符: {}",
                        aiReply.length() > 200 ? aiReply.substring(0, 200) : aiReply);
            }
        }

        // 6.5. 检查并清理重复内容
        if (StrUtil.isNotBlank(aiReply)) {
            aiReply = removeDuplicateContent(aiReply);
        }

        // 6.6. 强制添加所有引用来源标注（确保所有检索到的文档都被标注）
        if (CollUtil.isNotEmpty(searchResults) && StrUtil.isNotBlank(aiReply)) {
            aiReply = ensureReferencesInReply(aiReply, searchResults);
        }

        // 7. 保存AI回复
        AiChatMessage aiMessage = new AiChatMessage();
        aiMessage.setSessionId(session.getId());
        aiMessage.setRole("assistant");
        aiMessage.setContent(aiReply);
        aiMessage.setRequestSource(resolveRequestSource(request));
        aiMessage.setMessageOrder(getNextMessageOrder(session.getId()));
        aiMessage.setUsedWebSearch(Boolean.TRUE.equals(request.getEnableWebSearch()) ? 1 : 0);
        if (CollUtil.isNotEmpty(searchResults)) {
            String documentIds = searchResults.stream()
                    .map(doc -> String.valueOf(doc.getDocumentId()))
                    .filter(id -> id != null)
                    .collect(Collectors.joining(","));
            aiMessage.setDocumentIds(documentIds);
        }
        aiMessage.setCreateTime(DateUtils.getNowDate());
        fillModelSnapshot(aiMessage, Boolean.TRUE.equals(request.getEnableWebSearch()), request.getAiModelId());
        aiChatMessageMapper.insert(aiMessage);

        // 8. 构建响应
        ChatResponseRsult response = new ChatResponseRsult();
        response.setSessionId(session.getId());
        response.setTitle(session.getTitle());
        response.setReply(aiReply);
        response.setMessageId(aiMessage.getId());
        response.setUserMessageId(userMessageId);

        if (CollUtil.isNotEmpty(searchResults)) {
            // 返回所有检索到的文档作为引用来源
            List<ChatResponseRsult.DocumentReference> documents = searchResults.stream()
                    .map(doc -> {
                        ChatResponseRsult.DocumentReference ref = new ChatResponseRsult.DocumentReference();
                        ref.setDocumentId(doc.getDocumentId());
                        ref.setTitle(doc.getTitle());
                        ref.setContent(doc.getContent());
                        return ref;
                    })
                    .collect(Collectors.toList());
            response.setDocuments(documents);
        }

        return response;
    }

    /**
     * 移除回复中的重复内容
     * 检测并移除连续重复的段落或句子
     *
     * @param reply AI回复内容
     * @return 清理后的回复内容
     */
    private String removeDuplicateContent(String reply) {
        if (StrUtil.isBlank(reply))
            return reply;
        String trimmed = reply.trim();
        int len = trimmed.length();

        // 0) 整段重复两遍：大模型常先输出一遍再完整输出第二遍，直接保留前半段
        if (len >= 200) {
            int half = len / 2;
            String firstHalf = trimmed.substring(0, half).trim();
            String secondHalf = trimmed.substring(half).trim();
            int compareLen = Math.min(100, Math.min(firstHalf.length(), secondHalf.length()));
            if (compareLen >= 50 && firstHalf.substring(0, compareLen).equals(secondHalf.substring(0, compareLen))) {
                log.info("[DEDUP] 规则0-整段重复两遍: 总长={} 截断至前半段", len);
                return firstHalf;
            }
            if (secondHalf.length() >= 80
                    && firstHalf.contains(secondHalf.substring(0, Math.min(80, secondHalf.length())))) {
                log.info("[DEDUP] 规则0-后半段与前半段重复: 截断至前半段");
                return firstHalf;
            }
        }

        // 0a) 引用行末扩展名后紧跟内容（#或中文，无换行）= 重复块粘连，在扩展名处截断
        int refPos = trimmed.indexOf("参考来源");
        if (refPos >= 0 && trimmed.contains("[附件]")) {
            int bestEnd = -1;
            for (String ext : new String[] { ".docx", ".pdf", ".doc" }) {
                int extLen = ext.length();
                int idx = trimmed.toLowerCase().indexOf(ext, refPos);
                while (idx >= 0) {
                    if (idx + extLen < trimmed.length()) {
                        char next = trimmed.charAt(idx + extLen);
                        if (next == '#' || next == '合' || next == '下' || next == '如'
                                || (next >= 0x4E00 && next <= 0x9FFF)) {
                            int endPos = idx + extLen;
                            if (bestEnd < 0 || endPos > bestEnd)
                                bestEnd = endPos;
                        }
                    }
                    idx = trimmed.toLowerCase().indexOf(ext, idx + 1);
                }
            }
            if (bestEnd > 0) {
                log.info("[DEDUP] 规则0a-扩展名后粘连: 已截断");
                return trimmed.substring(0, bestEnd).trim();
            }
        }

        // 0b) 通用去重：若末尾存在与前面相同的大段内容（流式拼接导致重复），则截断
        if (len >= 200) {
            int maxBlock = Math.min(1500, len / 2 - 10);
            for (int blockLen = maxBlock; blockLen >= 80; blockLen -= (blockLen > 200 ? 100 : 50)) {
                if (len - blockLen < blockLen + 50)
                    continue;
                String tailBlock = trimmed.substring(len - blockLen);
                int firstOccur = trimmed.indexOf(tailBlock);
                if (firstOccur >= 0 && firstOccur < len - blockLen - 50) {
                    log.info("[DEDUP] 规则0-通用去重: 末尾{}字符与前面重复，已截断", blockLen);
                    return trimmed.substring(0, len - blockLen).trim();
                }
            }
        }

        // 0c) 末尾重复后缀：流式截断后仍可能追加了 "-site"、".png" 等尾段，导致
        // "logo-site.png--site.png"，去掉末尾已在前面出现过的后缀
        if (len >= 15) {
            int maxSuffix = Math.min(30, len - 3);
            for (int suffixLen = maxSuffix; suffixLen >= 5; suffixLen--) {
                if (len - suffixLen < 5)
                    continue;
                String suffix = trimmed.substring(len - suffixLen);
                int firstOccur = trimmed.indexOf(suffix);
                if (firstOccur >= 0 && firstOccur < len - suffixLen) {
                    log.info("[DEDUP] 规则0c-末尾重复后缀: 去掉末尾{}字符 [{}]", suffixLen, suffix.replace("\n", "↵"));
                    return trimmed.substring(0, len - suffixLen).trim();
                }
            }
        }

        int firstRef = trimmed.indexOf("---\n参考来源：");
        if (firstRef < 0)
            firstRef = trimmed.indexOf("\n---\n参考来源：");
        if (firstRef < 0)
            firstRef = trimmed.indexOf("参考来源：");

        // 2b2) 优先：引用行（N. [附件] xxx.pdf/docx/doc）结束后若有额外内容则截断
        if (trimmed.contains("参考来源") && trimmed.contains("[附件]")) {
            int refStart = trimmed.indexOf("参考来源");
            // 找参考来源之后最后一个 .pdf / .docx / .doc（所在行含[附件]）
            int lastExtEnd = -1;
            String lower = trimmed.toLowerCase();
            for (String ext : new String[] { ".docx", ".pdf", ".doc" }) {
                int p = lower.indexOf(ext, refStart);
                while (p >= 0) {
                    int lineStart = trimmed.lastIndexOf('\n', p) + 1;
                    int lineEnd = Math.min(p + ext.length() + 50, trimmed.length());
                    String line = lineStart < lineEnd ? trimmed.substring(lineStart, lineEnd) : "";
                    if (line.contains("[附件]")) {
                        lastExtEnd = Math.max(lastExtEnd, p + ext.length());
                    }
                    p = lower.indexOf(ext, p + 1);
                }
            }
            if (lastExtEnd > 0) {
                String afterRef = trimmed.substring(lastExtEnd).trim();
                if (afterRef.length() > 3) {
                    log.info("[DEDUP] 规则2b2-引用行后多余内容: 已截断（末尾{}字符）", afterRef.length());
                    return trimmed.substring(0, lastExtEnd).trim();
                }
            }
        }

        // 1) 若 "---\n参考来源：" 出现多次，整块重复，保留第一处（注意：表格行含---可能误匹配，故2b2优先）
        if (firstRef >= 0) {
            int searchFrom = firstRef + 10;
            int secondRef = trimmed.indexOf("---\n参考来源：", searchFrom);
            if (secondRef < 0)
                secondRef = trimmed.indexOf("\n---\n参考来源：", searchFrom);
            if (secondRef > 0) {
                log.info("[DEDUP] 规则1-多次参考来源: 已移除后半部分");
                return trimmed.substring(0, secondRef).trim();
            }
        }

        // 2) 参考来源后紧跟重复表格：如 "1. [附件] xxx| 序号 | 产品名称 |"（同一行拼接）或换行后重复表头
        String tableHeader = "| 序号 | 产品名称 |";
        if (firstRef < 0)
            firstRef = trimmed.indexOf("参考来源：");
        int table1 = trimmed.indexOf(tableHeader);
        if (table1 < 0)
            table1 = trimmed.indexOf("| 序号 |"); // 兼容表头变体
        if (table1 >= 0 && firstRef >= 0) {
            int afterRef = firstRef + 8;
            int table2 = trimmed.indexOf(tableHeader, afterRef);
            if (table2 < 0)
                table2 = trimmed.indexOf("| 序号 |", afterRef);
            if (table2 > table1) {
                String fromDup = trimmed.substring(table2);
                String[] lines = fromDup.split("\n");
                int endLineIdx = 0;
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i].trim();
                    if (StrUtil.isBlank(line)) {
                        endLineIdx = i;
                        break;
                    }
                    if (!line.startsWith("|")) {
                        endLineIdx = i;
                        break;
                    }
                    if (line.contains("补充") || line.contains("合同汇总")) {
                        endLineIdx = i;
                        break;
                    }
                    endLineIdx = i + 1;
                }
                int removeLen = 0;
                for (int i = 0; i < endLineIdx && i < lines.length; i++) {
                    removeLen += lines[i].length() + (i < lines.length - 1 ? 1 : 0);
                }
                String before = trimmed.substring(0, table2).trim();
                String after = fromDup.length() > removeLen ? fromDup.substring(removeLen).trim() : "";
                log.info("[DEDUP] 规则2-参考来源后重复表格: 已移除");
                return StrUtil.isNotBlank(after) ? before + "\n\n" + after : before;
            }
        }
        // 2b) 参考行与表格同一行拼接：如 "1. [附件] xxx.docx| 序号 |" 或 ".docx| 序号"
        int docxPipe = trimmed.indexOf(".docx|");
        if (docxPipe < 0)
            docxPipe = trimmed.indexOf(".doc|");
        if (docxPipe > 0 && firstRef >= 0 && docxPipe > firstRef) {
            int pipePos = trimmed.indexOf("|", docxPipe + 5);
            if (pipePos > docxPipe && pipePos < docxPipe + 80) {
                String before = trimmed.substring(0, docxPipe + 5).trim(); // 保留到 ".docx"
                String rest = trimmed.substring(docxPipe + 6).trim(); // 从 "|" 之后
                if (rest.startsWith("序号") || rest.startsWith("| 序号") || rest.contains("| 序号 |")) {
                    int tableStart = rest.indexOf("| 序号 |");
                    if (tableStart < 0)
                        tableStart = rest.indexOf("| 序号 |");
                    if (tableStart >= 0) {
                        String dupBlock = rest.substring(tableStart);
                        String[] lines = dupBlock.split("\n");
                        int endLineIdx = 0;
                        for (int i = 0; i < lines.length; i++) {
                            String line = lines[i].trim();
                            if (StrUtil.isBlank(line) || !line.startsWith("|") || line.contains("补充")
                                    || line.contains("合同汇总")) {
                                endLineIdx = i;
                                break;
                            }
                            endLineIdx = i + 1;
                        }
                        int removeLen = 0;
                        for (int i = 0; i < endLineIdx && i < lines.length; i++) {
                            removeLen += lines[i].length() + (i < lines.length - 1 ? 1 : 0);
                        }
                        String after = dupBlock.length() > removeLen ? dupBlock.substring(removeLen).trim() : "";
                        log.info("[DEDUP] 规则2b-.docx|拼接: 已移除");
                        return StrUtil.isNotBlank(after) ? before + "\n" + after : before;
                    }
                }
            }
        }

        // 3) 按段落去重
        String[] paragraphs = trimmed.split("\n\n");
        if (paragraphs.length <= 1)
            return reply;
        List<String> uniqueParagraphs = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (String paragraph : paragraphs) {
            String p = paragraph.trim();
            if (StrUtil.isBlank(p))
                continue;
            String key = p.length() > 100 ? p.substring(0, 100) : p;
            if (seenKeys.contains(key))
                continue;
            boolean similar = false;
            for (String sk : seenKeys) {
                if (key.length() > 50 && sk.length() > 50
                        && key.substring(0, Math.min(50, key.length()))
                                .equals(sk.substring(0, Math.min(50, sk.length())))) {
                    similar = true;
                    break;
                }
            }
            if (!similar) {
                seenKeys.add(key);
                uniqueParagraphs.add(paragraph);
            }
        }
        if (uniqueParagraphs.size() < paragraphs.length) {
            log.info("[DEDUP] 规则3-重复段落: 已移除 {} 个 (原始: {}, 清理后: {})",
                    paragraphs.length - uniqueParagraphs.size(), paragraphs.length, uniqueParagraphs.size());
            return String.join("\n\n", uniqueParagraphs);
        }
        return reply;
    }

    /**
     * 确保回复中包含所有引用来源标注
     * 如果AI回复中没有包含引用标注，则在末尾强制添加
     * 如果AI已经添加了引用标注，则保留AI的格式，不再重复添加
     *
     * @param reply         AI回复内容
     * @param searchResults 检索结果列表
     * @return 包含引用标注的回复内容
     */
    private String ensureReferencesInReply(String reply, List<KbDocumentResponse> searchResults) {
        if (StrUtil.isBlank(reply) || CollUtil.isEmpty(searchResults)) {
            return reply;
        }

        String trimmedReply = reply.trim();

        // 检查回复末尾是否已经包含引用来源标注（多种可能的格式）
        // 匹配模式：---\n参考来源： 或 ---\n引用来源： 或 \n---\n参考来源：
        boolean hasReferencesAtEnd = trimmedReply.matches(".*\n---\n参考来源：.*")
                || trimmedReply.matches(".*\n---\n引用来源：.*")
                || trimmedReply.matches(".*---\n参考来源：.*")
                || trimmedReply.matches(".*---\n引用来源：.*")
                || trimmedReply.contains("参考来源：")
                || trimmedReply.contains("引用来源：");

        // 如果已经包含引用标注，检查是否完整（至少包含一个文档引用）
        if (hasReferencesAtEnd) {
            // 查找引用标注的位置
            int refIndex = Math.max(
                    Math.max(
                            trimmedReply.lastIndexOf("\n---\n参考来源："),
                            trimmedReply.lastIndexOf("\n---\n引用来源：")),
                    Math.max(
                            trimmedReply.lastIndexOf("---\n参考来源："),
                            trimmedReply.lastIndexOf("---\n引用来源：")));

            if (refIndex < 0) {
                // 如果没有找到标准格式，尝试查找"参考来源："或"引用来源："
                refIndex = Math.max(
                        trimmedReply.lastIndexOf("参考来源："),
                        trimmedReply.lastIndexOf("引用来源："));
            }

            if (refIndex > 0) {
                String refSection = trimmedReply.substring(refIndex);
                // 检查引用部分是否包含至少一个文档引用（格式：数字. 标题）
                // 使用更宽松的匹配，只要包含数字和标题即可
                boolean hasDocumentRefs = refSection.matches(".*\\d+\\s*[.、]\\s*[^\\n]+.*");

                if (hasDocumentRefs) {
                    // AI已经添加了完整的引用标注，直接返回，不做任何修改
                    log.info("AI回复末尾已包含完整的引用标注，保留原格式");
                    return reply;
                } else {
                    // 引用部分格式不完整，移除旧的引用部分，重新添加
                    log.info("检测到引用标注格式不完整，移除后重新添加");
                    reply = trimmedReply.substring(0, refIndex).trim();
                }
            } else {
                // 虽然检测到包含"参考来源："，但可能是中间部分，不是末尾
                // 检查是否在末尾附近（最后200个字符内）
                int lastRefIndex = Math.max(
                        trimmedReply.lastIndexOf("参考来源："),
                        trimmedReply.lastIndexOf("引用来源："));
                if (lastRefIndex > 0 && lastRefIndex > trimmedReply.length() - 200) {
                    // 在末尾附近，检查格式
                    String refSection = trimmedReply.substring(lastRefIndex);
                    boolean hasDocumentRefs = refSection.matches(".*\\d+\\s*[.、]\\s*[^\\n]+.*");
                    if (hasDocumentRefs) {
                        log.info("AI回复末尾已包含完整的引用标注，保留原格式");
                        return reply;
                    }
                }
            }
        }

        // 如果回复中间有引用标注（如[文档1]），移除它们，统一在末尾添加
        // 移除回答中间的引用标注，保持回答流畅自然
        String cleanedReply = reply.replaceAll("\\[文档\\d+\\]", "")
                .replaceAll("\\[文档\\s*\\d+\\]", "")
                .replaceAll("（文档\\d+）", "")
                .replaceAll("\\(文档\\d+\\)", "")
                .replaceAll("\\[文档\\s*\\d+\\s*\\]", "")
                .trim();

        // 确保回复末尾有换行，然后添加引用来源
        if (!cleanedReply.endsWith("\n") && !cleanedReply.endsWith("。") && !cleanedReply.endsWith(".")) {
            cleanedReply += "\n";
        }

        // 构建引用来源标注（统一在末尾，格式清晰）
        StringBuilder references = new StringBuilder("\n---\n参考来源：\n");
        int refNum = 1;
        for (KbDocumentResponse doc : searchResults) {
            if (doc.getDocumentId() != null && StrUtil.isNotBlank(doc.getTitle())) {
                references.append(refNum).append(". ").append(doc.getTitle()).append("\n");
                refNum++;
            }
        }

        // 在回复末尾添加引用来源
        return cleanedReply + references.toString();
    }

    /**
     * 批量评测：将联网检索结果附录到回复末尾（知识库来源已由 {@link #ensureReferencesInReply} 处理）。
     */
    private String appendWebReferencesToReply(String reply, List<WebSearchResult> webResults) {
        if (StrUtil.isBlank(reply) || CollUtil.isEmpty(webResults)) {
            return reply;
        }
        if (reply.contains("联网参考来源")) {
            return reply;
        }
        StringBuilder sb = new StringBuilder();
        if (!reply.endsWith("\n")) {
            sb.append('\n');
        }
        sb.append("\n---\n联网参考来源：\n");
        int n = 1;
        for (WebSearchResult w : webResults) {
            if (w == null) {
                continue;
            }
            String title = StrUtil.emptyToDefault(w.getTitle(), "链接" + n);
            String url = w.getUrl() != null ? w.getUrl().trim() : "";
            if (StrUtil.isNotBlank(url)) {
                sb.append(n).append(". [").append(title.replace("]", "］").replace("[", "［")).append("](").append(url)
                        .append(")\n");
            } else {
                sb.append(n).append(". ").append(title).append('\n');
            }
            n++;
        }
        return reply.trim() + sb;
    }

    /** 批量评测落库用：与前端 MarkdownPreview / 聊天 references 结构对齐 */
    private String buildBatchReferencesJson(List<KbDocumentResponse> searchResults, List<WebSearchResult> webResults) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (CollUtil.isNotEmpty(searchResults)) {
            for (KbDocumentResponse doc : searchResults) {
                if (doc == null || doc.getDocumentId() == null) {
                    continue;
                }
                list.add(kbReferenceToMap(doc));
            }
        }
        if (CollUtil.isNotEmpty(webResults)) {
            for (WebSearchResult w : webResults) {
                if (w == null) {
                    continue;
                }
                Map<String, Object> m = new HashMap<>();
                m.put("documentId", "");
                m.put("documentName", w.getTitle() != null ? w.getTitle() : "");
                m.put("url", w.getUrl() != null ? w.getUrl() : "");
                m.put("sourceType", "web");
                list.add(m);
            }
        }
        return list.isEmpty() ? null : JSONUtil.toJsonStr(list);
    }

    /**
     * 构建 KB 引用 Map（聊天 references 事件与批量评测共用）。
     * <p>相比早期仅 documentId/documentName/snippet，额外带：
     * <ul>
     *   <li>{@code pageNumber}：chunk 所属页（用于前端预览定位到页）；</li>
     *   <li>{@code quote}：chunk 原文（足够长以便在源文档中唯一命中做高亮，而非只取 snippet 前 200 字）；</li>
     *   <li>{@code sourceType}：固定 "kb"。</li>
     * </ul>
     * 用 HashMap 以便安全处理 null（如 pageNumber 可能为空）。</p>
     */
    private Map<String, Object> kbReferenceToMap(KbDocumentResponse doc) {
        Map<String, Object> m = new HashMap<>();
        m.put("documentId", doc.getDocumentId() != null ? String.valueOf(doc.getDocumentId()) : "");
        m.put("documentName", doc.getTitle() != null ? doc.getTitle() : "");
        String content = stripTitlePrefix(doc.getContent(), doc.getTitle());
        m.put("snippet", content != null ? content.substring(0, Math.min(200, content.length())) : "");
        m.put("quote", content != null ? content.substring(0, Math.min(500, content.length())) : "");
        m.put("pageNumber", doc.getPageNumber() != null ? doc.getPageNumber() : 0);
        m.put("sourceType", "kb");
        m.put("score", 0.95);
        return m;
    }

    /**
     * 去掉检索正文拼接的「标题：…\n」前缀。
     * <p>该前缀只在 ES 索引 / 补片段时由 {@code AiDocumentsServiceImpl} 拼进 chunk 正文，
     * <b>并非源文档自身内容</b>。若原样作为引用 quote/snippet 下发，前端在 docx 渲染 DOM 中
     * 按该文本做高亮定位时会因「标题：xxx」在源文档中不存在而永远匹配失败（表现：点击引用无高亮、无法定位）。
     * 这里在构建引用时统一剔除，保证 quote 能在源文档里唯一命中。</p>
     */
    private static String stripTitlePrefix(String content, String title) {
        if (content == null || StrUtil.isBlank(title)) {
            return content;
        }
        String prefix = "标题：" + title + "\n";
        if (content.startsWith(prefix)) {
            return content.substring(prefix.length());
        }
        return content;
    }

    private void fillKbRefDocumentIds(ChatRequest request, List<KbDocumentResponse> searchResults) {
        if (request == null) {
            return;
        }
        if (CollUtil.isEmpty(searchResults)) {
            request.setKbRefDocumentIds(null);
            return;
        }
        request.setKbRefDocumentIds(searchResults.stream()
                .map(KbDocumentResponse::getDocumentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList()));
    }

    /**
     * 解析 Chat 模型：{@code aiModelId == null} 用平台当前启用的 chat 模型；否则按主键加载并实例化。
     */
    private ResolvedChatModel resolveChatModelForBatch(Long aiModelId) {
        Object model = modelManager.getChatModel(aiModelId);
        if (!(model instanceof ChatModel)) {
            throw new RuntimeException("当前模型不是 ChatModel 类型");
        }
        Long resolvedId = aiModelId;
        if (resolvedId == null) {
            AiModel row = CollUtil.getFirst(aiModelMapper.selectEnabledListByModelType("chat"));
            String modelName = row != null ? row.getModelName() : "default";
            return new ResolvedChatModel((ChatModel) model, modelName, row != null ? row.getId() : null);
        }
        AiModel row = aiModelMapper.selectById(resolvedId);
        if (row == null || !"chat".equalsIgnoreCase(StrUtil.nullToEmpty(row.getModelType()))
                || !"1".equals(StrUtil.nullToEmpty(row.getStatus()))) {
            throw new RuntimeException("指定的 Chat 模型不存在或未启用");
        }
        return new ResolvedChatModel((ChatModel) model, row.getModelName(), resolvedId);
    }

    private record ResolvedChatModel(ChatModel chatModel, String modelName, Long aiModelId) {
    }

    @Override
    public BatchSingleTurnResult invokeSingleTurnNoPersist(BatchSingleTurnRequest request) {
        if (request == null || StrUtil.isBlank(request.getUniqueKey()) || StrUtil.isBlank(request.getMessage())) {
            throw new IllegalArgumentException("uniqueKey 与 message 不能为空");
        }
        AiAgent agent = new AiAgent();
        agent.setUniqueKey(request.getUniqueKey());
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, request.getUniqueKey()));
        if (CollUtil.isEmpty(agents)) {
            throw new RuntimeException("智能体不存在！");
        }
        agent = agents.get(0);

        Long batchUid = null;
        Long batchDid = null;
        if (SecurityUtils.getLoginUser() != null) {
            batchUid = SecurityUtils.getUserId();
            batchDid = SecurityUtils.getDeptId();
        }
        ChatRequest kbStub = new ChatRequest();
        kbStub.setUniqueKey(request.getUniqueKey());
        kbStub.setMessage(request.getMessage());
        kbStub.setSelectedKnowledgeIds(request.getSelectedKnowledgeIds());
        kbStub.setEnableWebSearch(request.getEnableWebSearch());
        kbStub.setAiModelId(request.getAiModelId());
        ensureKnowledgeSelectionForChat(agent, kbStub, batchUid);

        ChatPipelineResult pipeline = chatTurnPipelineService.executeSingleTurn(
                agent, kbStub, batchUid, batchDid);
        List<KbDocumentResponse> searchResults = pipeline.getSearchResults();
        List<WebSearchResult> webResults = pipeline.getWebResults();
        fillKbRefDocumentIds(kbStub, searchResults);

        List<Message> messages = pipeline.getMessages();
        ResolvedChatModel resolved = resolveChatModelForBatch(request.getAiModelId());
        long t0 = System.currentTimeMillis();
        String aiReply = callOpenAIChat(messages, resolved.chatModel(), resolved.aiModelId());
        log.info("批量评测单轮回复长度: {}", aiReply != null ? aiReply.length() : 0);

        if (aiReply != null && aiReply.startsWith("AssistantMessage")) {
            int textContentIndex = aiReply.indexOf("textContent=");
            if (textContentIndex > 0) {
                int start = textContentIndex + "textContent=".length();
                int metadataIndex = aiReply.indexOf(",metadata", start);
                int end = metadataIndex > start ? metadataIndex : aiReply.length();
                if (end <= start) {
                    int closingBracket = aiReply.indexOf("]", start);
                    end = closingBracket > start ? closingBracket : aiReply.length();
                }
                String extractedText = aiReply.substring(start, end).trim();
                if (StrUtil.isNotBlank(extractedText) && !"null".equals(extractedText)) {
                    aiReply = extractedText;
                }
            }
        }

        if (StrUtil.isNotBlank(aiReply)) {
            aiReply = removeDuplicateContent(aiReply);
        }
        if (CollUtil.isNotEmpty(searchResults) && StrUtil.isNotBlank(aiReply)) {
            aiReply = ensureReferencesInReply(aiReply, searchResults);
        }
        if (CollUtil.isNotEmpty(webResults) && StrUtil.isNotBlank(aiReply)) {
            aiReply = appendWebReferencesToReply(aiReply, webResults);
        }
        long latencyMs = System.currentTimeMillis() - t0;
        BatchSingleTurnResult batchRes = new BatchSingleTurnResult(aiReply, resolved.modelName(),
                resolved.aiModelId(), latencyMs);
        batchRes.setReferencesJson(buildBatchReferencesJson(searchResults, webResults));
        return batchRes;
    }

    private String callOpenAIChat(List<Message> messages, Long aiModelId) {
        return callOpenAIChat(messages, null, aiModelId);
    }

    /**
     * 调用 Chat 模型；{@code modelOverride} 非空时用于批量评测指定 ai_model（与已缓存实例一致时避免重复解析）。
     */
    private String callOpenAIChat(List<Message> messages, ChatModel modelOverride, Long aiModelIdForLog) {
        try {
            logChatInvokeDetail(messages, false, aiModelIdForLog);
            org.springframework.ai.chat.model.ChatModel chatModel = modelOverride;
            if (chatModel == null) {
                Object model = modelManager.getChatModel(aiModelIdForLog);
                if (!(model instanceof org.springframework.ai.chat.model.ChatModel)) {
                    throw new RuntimeException("当前模型不是 ChatModel 类型");
                }
                chatModel = (org.springframework.ai.chat.model.ChatModel) model;
            }

            Prompt prompt = new Prompt(messages);
            // Spring AI 1.1.2中，call方法返回ChatResponse
            var aiResponse = chatModel.call(prompt);

            log.info("AI响应类型: {}", aiResponse.getClass().getName());

            // 获取响应内容
            if (aiResponse.getResult() != null && aiResponse.getResult().getOutput() != null) {
                org.springframework.ai.chat.messages.Message output = aiResponse.getResult().getOutput();
                log.info("输出消息类型: {}", output.getClass().getName());

                // 检查是否是AssistantMessage类型
                if (output instanceof org.springframework.ai.chat.messages.AssistantMessage) {
                    org.springframework.ai.chat.messages.AssistantMessage assistantMessage = (org.springframework.ai.chat.messages.AssistantMessage) output;

                    // 方法1（推荐）：Spring AI 1.1.x Content#getText()，避免依赖 toString 格式
                    try {
                        String text = assistantMessage.getText();
                        if (StrUtil.isNotBlank(text)) {
                            log.debug("通过 AssistantMessage.getText() 获取回复，长度: {}", text.length());
                            return text;
                        }
                    } catch (Exception e) {
                        log.warn("AssistantMessage.getText() 失败: {}", e.getMessage());
                    }

                    // 方法2：反射读取 AbstractMessage.textContent（字段在父类，不在 AssistantMessage 本类）
                    try {
                        java.lang.reflect.Field textContentField = org.springframework.ai.chat.messages.AbstractMessage.class
                                .getDeclaredField("textContent");
                        textContentField.setAccessible(true);
                        Object textContent = textContentField.get(assistantMessage);
                        if (textContent != null) {
                            String text = textContent.toString();
                            log.info("通过反射获取 textContent: {}",
                                    text.length() > 100 ? text.substring(0, 100) + "..." : text);
                            return text;
                        }
                    } catch (Exception e) {
                        log.warn("无法通过反射获取 textContent: {}", e.getMessage());
                    }

                    // 方法3：从 toString() 提取（兼容旧逻辑；结束标记需同时匹配 ", metadata" 与 ",metadata"）
                    String toString = assistantMessage.toString();
                    log.info("AssistantMessage toString长度: {}", toString.length());
                    log.debug("AssistantMessage toString前200字符: {}",
                            toString.length() > 200 ? toString.substring(0, 200) : toString);

                    int textContentIndex = toString.indexOf("textContent=");
                    if (textContentIndex >= 0) {
                        int start = textContentIndex + "textContent=".length();
                        int end = toString.length();
                        int metaSp = toString.indexOf(", metadata", start);
                        int meta = toString.indexOf(",metadata", start);
                        if (metaSp > start) {
                            end = Math.min(end, metaSp);
                        }
                        if (meta > start) {
                            end = Math.min(end, meta);
                        }
                        if (end == toString.length()) {
                            int closingBracket = toString.indexOf("]", start);
                            if (closingBracket > start) {
                                end = closingBracket;
                            }
                        }

                        String text = toString.substring(start, end).trim();
                        if (!text.isEmpty() && !"null".equals(text)) {
                            log.info("从 toString 提取的 textContent: {}",
                                    text.length() > 100 ? text.substring(0, 100) + "..." : text);
                            return text;
                        }
                        log.warn("从 toString 提取的 textContent 为空，start={}, end={}", start, end);
                    } else {
                        log.warn("未找到 textContent= 标记，toString 前200字符: {}",
                                toString.length() > 200 ? toString.substring(0, 200) : toString);
                    }

                    log.error("无法从 AssistantMessage 解析正文");
                    throw new RuntimeException("无法解析模型返回的 AssistantMessage 正文");
                } else {
                    // 其他类型，尝试toString()
                    log.warn("输出消息不是AssistantMessage类型: {}", output.getClass().getName());
                    return output.toString();
                }
            }
            throw new RuntimeException("AI响应为空");
        } catch (Exception e) {
            log.error("调用OpenAI API失败", e);
            throw new RuntimeException("AI服务调用失败：" + e.getMessage());
        }
    }

    private AiModel resolveChatModelEntity(Long aiModelId) {
        if (aiModelId != null) {
            return aiModelMapper.selectById(aiModelId);
        }
        return CollUtil.getFirst(aiModelMapper.selectEnabledListByModelType("chat"));
    }

    /**
     * 记录一次大模型调用参数（非流式/流式共用）。
     */
    private void logChatInvokeDetail(List<Message> messages, boolean stream, Long aiModelId) {
        try {
            AiModel chat;
            if (aiModelId != null) {
                chat = aiModelMapper.selectById(aiModelId);
            } else {
                chat = CollUtil.getFirst(aiModelMapper.selectEnabledListByModelType("chat"));
            }
            if (chat == null) {
                log.info("调用大模型请求: stream={}, modelType=chat, aiModelId={}, 未找到启用模型, messageCount={}",
                        stream, aiModelId, messages != null ? messages.size() : 0);
                return;
            }
            JSONObject cfg = StrUtil.isNotBlank(chat.getConfig()) ? JSONUtil.parseObj(chat.getConfig()) : null;
            Object temperature = cfg != null ? cfg.get("temperature") : null;
            Object topP = cfg != null ? cfg.get("topP") : null;
            Object maxTokens = cfg != null ? cfg.get("maxTokens") : null;
            Object frequencyPenalty = cfg != null ? cfg.get("frequencyPenalty") : null;
            Object presencePenalty = cfg != null ? cfg.get("presencePenalty") : null;
            Object thinkingCfg = cfg != null ? cfg.get("thinking") : null;
            Object chatTemplateKwargs = cfg != null ? cfg.get("chat_template_kwargs") : null;
            java.util.Map<String, Object> vendorPreview = com.wanji.know.model.openapi.OpenAiVendorConfigExtras
                    .mergeForSpringAiExtraBody(cfg);
            com.wanji.know.model.openapi.OpenAiVendorConfigExtras.ensureGlmThinkingEnabled(
                    chat.getModelName(), cfg, vendorPreview);
            String modelUrl = StrUtil.blankToDefault(chat.getModelUrl(), "");
            String endpointHint = StrUtil.isBlank(modelUrl)
                    ? modelUrl
                    : com.wanji.know.util.OpenAiApiEndpoint.parse(modelUrl).chatCompletionsUrl();
            String msgPreview = buildMessagePreview(messages);
            log.info(
                    "调用大模型请求: stream={}, aiModelId={}, provider={}, apiUrl={}, endpointHint={}, model={}, temperature={}, topP={}, maxTokens={}, frequencyPenalty={}, presencePenalty={}, thinkingCfg={}, chatTemplateKwargs={}, vendorExtraKeys={}, messageCount={}, messagePreview={}",
                    stream,
                    chat.getId(),
                    chat.getProviderName(),
                    modelUrl,
                    endpointHint,
                    chat.getModelName(),
                    temperature,
                    topP,
                    maxTokens,
                    frequencyPenalty,
                    presencePenalty,
                    thinkingCfg,
                    chatTemplateKwargs,
                    vendorPreview.isEmpty() ? "[]" : vendorPreview.keySet(),
                    messages != null ? messages.size() : 0,
                    msgPreview);
        } catch (Exception e) {
            log.warn("记录大模型调用参数日志失败: {}", e.getMessage());
        }
    }

    private String buildMessagePreview(List<Message> messages) {
        if (CollUtil.isEmpty(messages)) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        int max = Math.min(messages.size(), 6);
        for (int i = 0; i < max; i++) {
            Message m = messages.get(i);
            String role = m != null && m.getMessageType() != null ? m.getMessageType().name().toLowerCase() : "unknown";
            String text = "";
            try {
                text = m != null ? StrUtil.nullToEmpty(m.getText()) : "";
            } catch (Exception ignore) {
            }
            text = text.replace("\n", "\\n");
            if (text.length() > 80) {
                text = text.substring(0, 80) + "...";
            }
            sb.append("{role=").append(role).append(",len=").append(text.length()).append(",text=").append(text)
                    .append("}");
            if (i < max - 1) {
                sb.append(", ");
            }
        }
        if (messages.size() > max) {
            sb.append(", ... total=").append(messages.size());
        }
        sb.append("]");
        return sb.toString();
    }

    /**
     * 获取下一条消息的序号
     */
    private Integer getNextMessageOrder(Long sessionId) {
        AiChatMessage lastMessage = aiChatMessageMapper.selectOne(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 1"));
        return lastMessage == null ? 1 : lastMessage.getMessageOrder() + 1;
    }

    @Override
    @Transactional
    public AiChatSession createSession(Long agentId, String title, String userKey) {
        return createSession(agentId, title, userKey, ChatSource.PLATFORM.getCode());
    }

    @Override
    @Transactional
    public AiChatSession createSession(Long agentId, String title, String userKey, String source) {
        AiChatSession session = new AiChatSession();
        session.setAgentId(agentId);
        session.setTitle(title);
        session.setSessionKey(IdUtil.fastSimpleUUID());
        // 传入 default 或空时优先用当前登录用户名（/know/chat）；公开页传入 guestKey 保持不变
        String effectiveUserKey = StrUtil.isNotBlank(userKey) && !"default".equals(userKey)
                ? userKey
                : (StrUtil.isNotBlank(getCurrentUsername()) ? getCurrentUsername() : "default");
        session.setUserKey(effectiveUserKey);
        session.setSource(ChatSource.fromCode(source).getCode());
        // 通用智能体会话固化创建时的模型/提示词快照；已有会话沿用，不随管理端配置漂移
        if (agentId != null) {
            AiAgent sessionAgent = aiAgentMapper.selectById(agentId);
            if (sessionAgent != null && AgentType.GENERAL.equals(sessionAgent.getAgentType())) {
                session.setGeneralConfigSnapshotJson(JSONUtil.toJsonStr(generalAgentConfigService.createSnapshot()));
            }
        }
        session.setCreateTime(DateUtils.getNowDate());
        session.setUpdateTime(session.getCreateTime());
        session.setCreateBy(getCurrentUsername());
        save(session);
        return session;
    }

    @Override
    public AiChatSession getLatestSessionByAgentAndUserKey(Long agentId, String userKey) {
        if (agentId == null || StrUtil.isBlank(userKey)) {
            return null;
        }
        return getOne(new LambdaQueryWrapper<AiChatSession>()
                .eq(AiChatSession::getAgentId, agentId)
                .eq(AiChatSession::getUserKey, userKey)
                .and(w -> w.isNull(AiChatSession::getDeleted).or().eq(AiChatSession::getDeleted, 0L))
                .orderByDesc(AiChatSession::getCreateTime)
                .last("LIMIT 1"));
    }

    @Override
    @Transactional
    public AiChatSession findOrCreateSessionByUserKey(Long agentId, String title, String userKey, String source) {
        AiChatSession existing = getLatestSessionByAgentAndUserKey(agentId, userKey);
        if (existing != null) {
            return existing;
        }
        return createSession(agentId, title, userKey, source);
    }

    private AiChatSession resolveSessionForChat(AiAgent agent, ChatRequest request) {
        if (request.getSessionId() != null) {
            AiChatSession session = getById(request.getSessionId());
            if (session == null
                    || (session.getDeleted() != null && session.getDeleted() > 0)
                    || !session.getAgentId().equals(agent.getId())) {
                throw new RuntimeException("会话不存在或不属于该智能体！");
            }
            if (StrUtil.isNotBlank(request.getExternalUserKey())
                    && !request.getExternalUserKey().equals(session.getUserKey())) {
                throw new RuntimeException("会话与用户标识不匹配！");
            }
            return session;
        }
        String title = StrUtil.isNotBlank(request.getTitle())
                ? request.getTitle()
                : request.getMessage().substring(0, Math.min(50, request.getMessage().length()));
        String userKey = StrUtil.isNotBlank(request.getExternalUserKey()) ? request.getExternalUserKey() : "default";
        String source = ChatSource.resolveForRequest(request.getChatSource(), request.getExternalChannelType());
        if (ChatSource.TICKET.getCode().equals(source)) {
            return findOrCreateSessionByUserKey(agent.getId(), title, userKey, source);
        }
        return createSession(agent.getId(), title, userKey, source);
    }

    @Override
    public List<AiChatSession> getSessions(Long agentId, String userKey) {
        LambdaQueryWrapper<AiChatSession> wrapper = new LambdaQueryWrapper<AiChatSession>()
                .eq(AiChatSession::getAgentId, agentId)
                // 与 AiChatSessionMapper.xml 一致：未删除（0 或 NULL）
                .and(w -> w.isNull(AiChatSession::getDeleted).or().eq(AiChatSession::getDeleted, 0L))
                // 置顶优先，其次最近活跃（提问自动刷新 update_time，未提问按创建时间）
                .orderByDesc(AiChatSession::getIsTop)
                .orderByDesc(AiChatSession::getUpdateTime)
                .orderByDesc(AiChatSession::getCreateTime);
        // userKey 为 null 或空表示不过滤（admin 不受权限控制）；否则按 user_key 过滤
        if (StrUtil.isNotBlank(userKey)) {
            wrapper.eq(AiChatSession::getUserKey, userKey);
        }
        List<AiChatSession> sessions = list(wrapper);
        fillMessageCount(sessions);
        fillCompacting(sessions);
        return sessions;
    }

    /** 批量回填每个会话是否正在压缩上下文（从 Redis 标志 chat:compact:{id} 读），供前端跨页面/刷新恢复"压缩中"态。 */
    private void fillCompacting(List<AiChatSession> sessions) {
        if (CollUtil.isEmpty(sessions)) {
            return;
        }
        for (AiChatSession s : sessions) {
            if (s.getId() == null) {
                continue;
            }
            try {
                Boolean compacting = redisCache.hasKey(COMPACT_KEY_PREFIX + s.getId());
                s.setCompacting(Boolean.TRUE.equals(compacting));
            } catch (Exception e) {
                log.warn("回填压缩态失败 sessionId={}", s.getId(), e);
                s.setCompacting(false);
            }
        }
    }

    /** 批量回填每个会话的消息数，供前端长会话提示；一次 GROUP BY 查询，避免逐会话 count。 */
    private void fillMessageCount(List<AiChatSession> sessions) {
        if (CollUtil.isEmpty(sessions)) {
            return;
        }
        List<Long> ids = sessions.stream().map(AiChatSession::getId).filter(Objects::nonNull).collect(Collectors.toList());
        if (ids.isEmpty()) {
            return;
        }
        List<com.wanji.know.domain.SessionMessageCount> counts = aiChatMessageMapper.countBySessionIds(ids);
        Map<Long, Integer> map = new HashMap<>();
        if (counts != null) {
            for (com.wanji.know.domain.SessionMessageCount c : counts) {
                if (c.getSessionId() != null) {
                    map.put(c.getSessionId(), c.getCount() == null ? 0 : c.getCount());
                }
            }
        }
        for (AiChatSession s : sessions) {
            s.setMessageCount(map.getOrDefault(s.getId(), 0));
        }
    }

    private String getCurrentUsername() {
        try {
            return SecurityUtils.getUsername();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    @Transactional
    public void deleteSession(Long sessionId) {
        // 软删除：只标记会话已删除（保留会话记录用于统计关联）
        if (sessionId == null) {
            return;
        }
        AiChatSession s = new AiChatSession();
        s.setId(sessionId);
        s.setDeleted(System.currentTimeMillis());
        updateById(s);
    }

    @Override
    public void setSessionTop(Long sessionId, Boolean top) {
        if (sessionId == null) {
            return;
        }
        AiChatSession s = new AiChatSession();
        s.setId(sessionId);
        s.setIsTop(Boolean.TRUE.equals(top));
        updateById(s);
    }

    @Override
    public Flux<String> streamChat(ChatRequest request) {
        log.info("收到流式聊天请求：uniqueKey={}, sessionId={}, message={}",
                request.getUniqueKey(), request.getSessionId(), request.getMessage());

        // 在请求线程提前获取 userId/deptId，避免 Mono 在异步线程执行时 SecurityContext 丢失导致额度无法记录
        Long webSearchUserId = null;
        Long webSearchDeptId = null;
        try {
            if (SecurityUtils.getLoginUser() != null) {
                webSearchUserId = SecurityUtils.getUserId();
                webSearchDeptId = SecurityUtils.getDeptId();
            }
        } catch (Exception e) {
            log.debug("获取当前用户信息失败（可能为未登录）: {}", e.getMessage());
        }
        if (Boolean.TRUE.equals(request.getEnableWebSearch())) {
            log.info("流式聊天启用联网检索，userId={} deptId={}", webSearchUserId, webSearchDeptId);
        }

        Long finalWebSearchUserId = webSearchUserId;
        Long finalWebSearchDeptId = webSearchDeptId;
        return Mono.fromCallable(() -> {
            final long pipelineStartNanos = System.nanoTime();
            // 1. 查找智能体
            AiAgent agent = new AiAgent();
            agent.setUniqueKey(request.getUniqueKey());
            List<AiAgent> agents = aiAgentMapper.selectList(
                    new LambdaQueryWrapper<AiAgent>()
                            .eq(AiAgent::getUniqueKey, request.getUniqueKey()));

            if (CollUtil.isEmpty(agents)) {
                throw new RuntimeException("智能体不存在！");
            }
            agent = agents.get(0);

            // 2. 获取或创建会话
            AiChatSession session = resolveSessionForChat(agent, request);

            // 3. 保存用户消息（重新生成时跳过，用户消息已存在）
            if (request.getRegenerateMessageId() == null) {
                insertUserMessageAndBindAttachments(session, request);
            }

            ChatPipelineResult pipeline = chatTurnPipelineService.execute(
                    agent, session.getId(), request, request.getRegenerateMessageId(),
                    finalWebSearchUserId, finalWebSearchDeptId);
            List<KbDocumentResponse> searchResults = pipeline.getSearchResults();
            List<WebSearchResult> webResults = pipeline.getWebResults();
            fillKbRefDocumentIds(request, searchResults);
            if (CollUtil.isNotEmpty(webResults)) {
                request.setWebSearchRefs(new java.util.ArrayList<>(webResults));
            } else {
                request.setWebSearchRefs(null);
            }
            log.info("系统提示词大小：{} turnType={}", pipeline.totalPromptChars(),
                    pipeline.getTurnPlan() != null ? pipeline.getTurnPlan().getTurnType() : "n/a");
            List<Message> messages = pipeline.getMessages();
            log.info("[耗时] 流式(legacy)-检索与拼消息(至调用模型前): {} ms | 知识库命中={} 联网条数={}",
                    msSinceNanos(pipelineStartNanos), searchResults.size(), webResults.size());

            return new StreamChatContext(agent, session, messages, searchResults,
                    request.getRegenerateMessageId(), Boolean.TRUE.equals(request.getEnableWebSearch()),
                    request.getAiModelId(), pipelineStartNanos);
        })
                .flatMapMany(context -> {
                    try {
                        logChatInvokeDetail(context.messages, true, context.aiModelId);
                        Object model = modelManager.getChatModel(context.aiModelId);
                        if (!(model instanceof org.springframework.ai.chat.model.ChatModel)) {
                            return Flux.error(new RuntimeException("当前模型不是 ChatModel 类型"));
                        }
                        org.springframework.ai.chat.model.ChatModel chatModel = (org.springframework.ai.chat.model.ChatModel) model;

                        Prompt prompt = new Prompt(context.messages);

                        final long llmStreamStartNanos = System.nanoTime();
                        AtomicBoolean firstLlmChunkLogged = new AtomicBoolean(false);
                        // 使用流式API
                        Flux<org.springframework.ai.chat.model.ChatResponse> responseFlux = chatModel.stream(prompt)
                                .doOnNext(cr -> {
                                    if (cr != null && firstLlmChunkLogged.compareAndSet(false, true)) {
                                        log.info(
                                                "[耗时] 流式(legacy)-大模型首包: {} ms (自发起 stream) | 自进入链路: {} ms | sessionId={}",
                                                msSinceNanos(llmStreamStartNanos),
                                                msSinceNanos(context.pipelineStartNanos),
                                                context.session.getId());
                                    }
                                });

                        // 提取文本内容并累积
                        StringBuilder fullText = new StringBuilder();
                        final StreamChatContext finalContext = context; // 用于在lambda中使用

                        return responseFlux
                                .map(chatResponse -> {
                                    try {
                                        log.debug("处理流式响应块，chatResponse类型: {}",
                                                chatResponse != null ? chatResponse.getClass().getName() : "null");
                                        if (chatResponse != null && chatResponse.getResult() != null) {
                                            log.debug("chatResponse.getResult() 不为空，类型: {}",
                                                    chatResponse.getResult().getClass().getName());
                                            if (chatResponse.getResult().getOutput() != null) {
                                                log.debug("chatResponse.getResult().getOutput() 不为空，类型: {}",
                                                        chatResponse.getResult().getOutput().getClass().getName());
                                                org.springframework.ai.chat.messages.Message output = chatResponse
                                                        .getResult()
                                                        .getOutput();
                                                log.debug("output 类型: {}, 是否是 AssistantMessage: {}",
                                                        output.getClass().getName(),
                                                        output instanceof org.springframework.ai.chat.messages.AssistantMessage);
                                                if (output instanceof org.springframework.ai.chat.messages.AssistantMessage) {
                                                    org.springframework.ai.chat.messages.AssistantMessage assistantMessage = (org.springframework.ai.chat.messages.AssistantMessage) output;
                                                    log.debug("output 是 AssistantMessage 类型，开始提取textContent");

                                                    // 简化逻辑：统一提取textContent
                                                    // 流式响应中，每次返回的是增量文本片段，理论上应该是纯文本
                                                    // 但实际上textContent可能包含metadata，需要统一处理
                                                    String extractedText = null;


                                                    // 直接使用 getText() 方法获取textContent
                                                    String rawText = assistantMessage.getText();
                                                    log.debug("通过getText()方法获取textContent，长度: {}, 值: {}",
                                                            rawText != null ? rawText.length() : 0,
                                                            rawText != null && rawText.length() > 200
                                                                    ? rawText.substring(0, 200) + "..."
                                                                    : rawText);

                                                    if (rawText != null && !rawText.isEmpty()) {
                                                        // 统一处理：如果包含 ", metadata="，提取前面的文本
                                                        // 流式响应中，textContent可能本身就是 "你, metadata={...}" 这样的格式
                                                        if (rawText.contains(", metadata=")
                                                                || rawText.contains(",metadata=")) {
                                                            int metaIndex = rawText.indexOf(", metadata=");
                                                            if (metaIndex < 0) {
                                                                metaIndex = rawText.indexOf(",metadata=");
                                                            }
                                                            if (metaIndex > 0) {
                                                                extractedText = rawText.substring(0, metaIndex);
                                                                log.debug("从textContent提取纯文本（包含metadata），提取结果: {}",
                                                                        extractedText.length() > 100
                                                                                ? extractedText.substring(0, 100)
                                                                                        + "..."
                                                                                : extractedText);
                                                            } else {
                                                                log.debug("textContent包含metadata但找不到分隔符，使用正则表达式清理");
                                                                extractedText = rawText
                                                                        .replaceAll(",\\s*metadata=\\{[^}]*\\}\\}", "");
                                                                log.debug("使用正则表达式清理后: {}",
                                                                        extractedText.length() > 100
                                                                                ? extractedText.substring(0, 100)
                                                                                        + "..."
                                                                                : extractedText);
                                                            }
                                                        } else {
                                                            // 纯文本，直接使用
                                                            extractedText = rawText;
                                                            log.debug("textContent是纯文本，直接使用: {}",
                                                                    extractedText.length() > 50
                                                                            ? extractedText.substring(0, 50) + "..."
                                                                            : extractedText);
                                                        }
                                                    } else {
                                                        log.debug("getText()返回null或空字符串");
                                                    }

                                                    // 方法2: 如果反射失败，使用toString并提取
                                                    if (extractedText == null || extractedText.trim().isEmpty()) {
                                                        String toString = assistantMessage.toString();
                                                        log.debug("使用toString，长度: {}, 前150字符: {}",
                                                                toString.length(),
                                                                toString.length() > 150 ? toString.substring(0, 150)
                                                                        : toString);

                                                        // 统一处理：如果包含 ", metadata="，提取前面的文本
                                                        if (toString.contains(", metadata=")
                                                                || toString.contains(",metadata=")) {
                                                            // 如果包含 textContent=，提取它后面的内容
                                                            if (toString.contains("textContent=")) {
                                                                int textIndex = toString.indexOf("textContent=");
                                                                String afterText = toString
                                                                        .substring(textIndex + "textContent=".length());
                                                                int metaIndex = afterText.indexOf(", metadata=");
                                                                if (metaIndex < 0) {
                                                                    metaIndex = afterText.indexOf(",metadata=");
                                                                }
                                                                if (metaIndex > 0) {
                                                                    extractedText = afterText.substring(0, metaIndex);
                                                                } else {
                                                                    extractedText = afterText;
                                                                }
                                                            } else {
                                                                int metaIndex = toString.indexOf(", metadata=");
                                                                if (metaIndex < 0) {
                                                                    metaIndex = toString.indexOf(",metadata=");
                                                                }
                                                                if (metaIndex > 0) {
                                                                    extractedText = toString.substring(0, metaIndex);
                                                                }
                                                            }
                                                            log.debug("从toString提取纯文本: {}", extractedText);
                                                        } else {
                                                            // 不包含metadata，可能是纯文本
                                                            extractedText = toString;
                                                            log.debug("toString是纯文本: {}", extractedText);
                                                        }
                                                    }

                                                    // 验证和返回提取的文本
                                                    if (extractedText != null && !extractedText.trim().isEmpty()) {
                                                        // 保留分片边界空白，避免流式拼接时吞掉换行导致 Markdown 结构粘连
                                                        if ((extractedText.startsWith("\"")
                                                                && extractedText.endsWith("\""))
                                                                || (extractedText.startsWith("'")
                                                                        && extractedText.endsWith("'"))) {
                                                            extractedText = extractedText.substring(1,
                                                                    extractedText.length() - 1);
                                                        }

                                                        // 最终检查：确保不包含 metadata（理论上不应该有，但保险起见）
                                                        if (extractedText.contains(", metadata=")
                                                                || extractedText.contains(",metadata=")) {
                                                            log.debug("ERROR: 提取的文本仍包含metadata！强制清理。原始: {}",
                                                                    extractedText);
                                                            int metaIndex = extractedText.indexOf(", metadata=");
                                                            if (metaIndex < 0) {
                                                                metaIndex = extractedText.indexOf(",metadata=");
                                                            }
                                                            if (metaIndex > 0) {
                                                                extractedText = extractedText.substring(0, metaIndex)
                                                                        .trim();
                                                                log.debug("强制清理后: {}", extractedText);
                                                            } else {
                                                                // 如果找不到分隔符，尝试使用正则表达式
                                                                extractedText = extractedText
                                                                        .replaceAll(",\\s*metadata=\\{[^}]*\\}\\}", "");
                                                                extractedText = extractedText.trim();
                                                                log.debug("使用正则表达式清理后: {}", extractedText);
                                                            }
                                                        }

                                                        // 最终验证和清理：确保是纯文本
                                                        // 再次检查并清理 metadata（防止遗漏）
                                                        if (extractedText != null
                                                                && (extractedText.contains(", metadata=")
                                                                        || extractedText.contains(",metadata="))) {
                                                            log.debug("最终验证前发现metadata，再次清理。原始: {}", extractedText);
                                                            int metaIndex = extractedText.indexOf(", metadata=");
                                                            if (metaIndex < 0) {
                                                                metaIndex = extractedText.indexOf(",metadata=");
                                                            }
                                                            if (metaIndex > 0) {
                                                                extractedText = extractedText.substring(0, metaIndex)
                                                                        .trim();
                                                                log.warn("再次清理后: {}", extractedText);
                                                            } else {
                                                                // 使用正则表达式
                                                                extractedText = extractedText
                                                                        .replaceAll(",\\s*metadata=\\{[^}]*\\}\\}", "")
                                                                        .trim();
                                                                log.debug("使用正则表达式再次清理后: {}", extractedText);
                                                            }
                                                        }

                                                        // 最终验证：确保是纯文本
                                                        if (extractedText != null && !extractedText.isEmpty()
                                                                && !extractedText.startsWith("AssistantMessage")
                                                                && !extractedText.contains("metadata=")
                                                                && !extractedText.contains("textContent=")
                                                                && !extractedText.equals("null")) {
                                                            fullText.append(extractedText);
                                                            log.debug("返回文本片段，长度: {}, 内容: {}",
                                                                    extractedText.length(),
                                                                    extractedText.length() > 50
                                                                            ? extractedText.substring(0, 50) + "..."
                                                                            : extractedText);
                                                            return extractedText;
                                                        } else {
                                                            log.debug("提取的文本不符合要求，跳过。内容: {}",
                                                                    extractedText != null
                                                                            && extractedText.length() > 100
                                                                                    ? extractedText.substring(0, 100)
                                                                                    : extractedText);
                                                            // 如果包含 metadata，尝试最后一次清理
                                                            if (extractedText != null
                                                                    && (extractedText.contains(", metadata=")
                                                                            || extractedText.contains(",metadata="))) {
                                                                int metaIndex = extractedText.indexOf(", metadata=");
                                                                if (metaIndex < 0) {
                                                                    metaIndex = extractedText.indexOf(",metadata=");
                                                                }
                                                                if (metaIndex > 0) {
                                                                    String finalText = extractedText
                                                                            .substring(0, metaIndex)
                                                                            .trim();
                                                                    if (!finalText.isEmpty()
                                                                            && !finalText.equals("null")) {
                                                                        fullText.append(finalText);
                                                                        log.warn("最后一次清理成功，返回: {}", finalText);
                                                                        return finalText;
                                                                    }
                                                                }
                                                            }
                                                            // 如果所有清理都失败，返回空字符串，避免发送包含metadata的数据
                                                            log.debug("无法提取纯文本，返回空字符串。原始extractedText: {}",
                                                                    extractedText);
                                                            return "";
                                                        }
                                                    } else {
                                                        log.debug("extractedText为null或空，无法返回文本");
                                                    }

                                                    // 最后尝试：直接从toString中提取，即使包含metadata也尝试提取
                                                    String toString = assistantMessage.toString();
                                                    log.debug("无法提取文本内容，尝试最后提取。toString前200字符: {}",
                                                            toString.length() > 200
                                                                    ? toString.substring(0, 200)
                                                                    : toString);

                                                    // 如果toString包含 ", metadata="，提取前面的内容
                                                    if (toString.contains(", metadata=")
                                                            || toString.contains(",metadata=")) {
                                                        int metaIndex = toString.indexOf(", metadata=");
                                                        if (metaIndex < 0) {
                                                            metaIndex = toString.indexOf(",metadata=");
                                                        }
                                                        if (metaIndex > 0) {
                                                            String lastTry = toString.substring(0, metaIndex).trim();
                                                            // 如果包含 textContent=，提取它
                                                            if (lastTry.contains("textContent=")) {
                                                                int textIndex = lastTry.indexOf("textContent=");
                                                                lastTry = lastTry
                                                                        .substring(textIndex + "textContent=".length())
                                                                        .trim();
                                                            }
                                                            if (!lastTry.isEmpty() && !lastTry.equals("null")
                                                                    && !lastTry.contains("metadata=")
                                                                    && !lastTry.contains("textContent=")) {
                                                                fullText.append(lastTry);
                                                                log.warn("最后提取成功，返回: {}", lastTry);
                                                                return lastTry;
                                                            }
                                                        }
                                                    }

                                                    // 如果所有方法都失败，返回空字符串，避免发送对象字符串
                                                    return "";
                                                } else {
                                                    log.warn("output 不是 AssistantMessage 类型，类型: {}",
                                                            output.getClass().getName());
                                                    // 如果不是 AssistantMessage，尝试直接 toString
                                                    String toString = output.toString();
                                                    log.warn("output.toString() 结果: {}",
                                                            toString.length() > 200 ? toString.substring(0, 200) + "..."
                                                                    : toString);
                                                    // 尝试从 toString 中提取
                                                    if (toString.contains("textContent=")
                                                            && toString.contains(", metadata=")) {
                                                        int textIndex = toString.indexOf("textContent=");
                                                        int metaIndex = toString.indexOf(", metadata=");
                                                        if (textIndex >= 0 && metaIndex > textIndex) {
                                                            String extracted = toString
                                                                    .substring(textIndex + "textContent=".length(),
                                                                            metaIndex)
                                                                    .trim();
                                                            log.warn("从toString提取文本: {}", extracted);
                                                            if (!extracted.isEmpty() && !extracted.equals("null")) {
                                                                fullText.append(extracted);
                                                                return extracted;
                                                            }
                                                        }
                                                    }
                                                    return "";
                                                }
                                            } else {
                                                log.warn("chatResponse.getResult().getOutput() 为null");
                                            }
                                        } else {
                                            log.warn("chatResponse.getResult() 为null");
                                        }
                                    } catch (Exception e) {
                                        log.error("处理流式响应块时出错", e);
                                        return "";
                                    }
                                    log.warn("所有提取方法都失败，返回空字符串");
                                    return "";
                                })
                                .filter(text -> text != null && !text.isEmpty())
                                .doOnComplete(() -> {
                                    // 流式响应完成后，保存完整的AI回复
                                    String completeReply = fullText.toString();
                                    if (!completeReply.isEmpty()) {
                                        // 清理和验证保存的内容
                                        completeReply = completeReply.trim();

                                        log.info("流式响应完成，累积文本长度: {}, 前200字符: {}",
                                                completeReply.length(),
                                                completeReply.length() > 200 ? completeReply.substring(0, 200)
                                                        : completeReply);

                                        // 清理所有 metadata 部分
                                        // 格式可能是：文本, metadata={...}] 或 textContent=文本, metadata={...}]
                                        if (completeReply.contains(", metadata=")
                                                || completeReply.contains(",metadata=")) {
                                            log.warn("保存前检测到metadata标记，开始清理，原始长度: {}, 前300字符: {}",
                                                    completeReply.length(),
                                                    completeReply.length() > 300 ? completeReply.substring(0, 300)
                                                            : completeReply);

                                            // 方法1: 使用正则表达式移除所有 ", metadata={...}]" 部分
                                            // 格式：, metadata={role=ASSISTANT, messageType=ASSISTANT, ...}]
                                            // 注意：metadata对象中可能包含嵌套结构，需要匹配到对应的 }]
                                            // 使用更精确的正则：匹配 ", metadata={" 到 "}]" 之间的所有内容
                                            String cleaned = completeReply.replaceAll(",\\s*metadata=\\{[^}]*\\}\\}",
                                                    "");

                                            // 如果正则没有匹配到，尝试手动提取每个文本片段
                                            if (cleaned.equals(completeReply) || cleaned.contains(", metadata=")
                                                    || cleaned.contains(",metadata=")) {
                                                log.warn("正则清理失败，使用手动提取方法");
                                                // 手动提取：找到所有 ", metadata=" 前面的文本
                                                StringBuilder sb = new StringBuilder();
                                                String[] parts = completeReply.split(",\\s*metadata=\\{[^}]*\\}\\}");
                                                for (String part : parts) {
                                                    part = part.trim();
                                                    if (!part.isEmpty() && !part.equals("null")) {
                                                        // 如果包含 textContent=，提取它
                                                        if (part.contains("textContent=")) {
                                                            String extracted = extractTextFromString(part);
                                                            if (extracted != null && !extracted.isEmpty()) {
                                                                sb.append(extracted);
                                                            }
                                                        } else if (!part.contains("metadata=")
                                                                && !part.contains("textContent=")) {
                                                            sb.append(part);
                                                        }
                                                    }
                                                }
                                                cleaned = sb.toString();
                                            }

                                            // 如果还有 textContent=，提取它
                                            if (cleaned.contains("textContent=")) {
                                                String extracted = extractTextFromString(cleaned);
                                                if (extracted != null && !extracted.isEmpty()) {
                                                    completeReply = extracted.trim();
                                                } else {
                                                    // 如果提取失败，尝试移除所有 textContent= 前缀
                                                    cleaned = cleaned.replaceAll("textContent=", "");
                                                    completeReply = cleaned.trim();
                                                }
                                            } else {
                                                completeReply = cleaned.trim();
                                            }

                                            // 再次清理：移除可能残留的 ], null 等
                                            completeReply = completeReply.replaceAll("\\]\\s*null", "");
                                            completeReply = completeReply.replaceAll("\\]\\s*$", "");
                                            completeReply = completeReply.replaceAll("null", "");

                                            log.info("清理后文本长度: {}, 前200字符: {}",
                                                    completeReply.length(),
                                                    completeReply.length() > 200 ? completeReply.substring(0, 200)
                                                            : completeReply);

                                            // 最终验证
                                            if (completeReply.contains("metadata=")
                                                    || completeReply.contains("textContent=")) {
                                                log.error("清理后仍然包含对象标记，跳过保存。内容: {}",
                                                        completeReply.length() > 200 ? completeReply.substring(0, 200)
                                                                : completeReply);
                                                return;
                                            }
                                        }

                                        // 最终验证：确保不是对象字符串
                                        if (completeReply.startsWith("AssistantMessage")
                                                || completeReply.contains("metadata=")) {
                                            log.error("最终验证失败，内容仍然是对象字符串，跳过保存");
                                            return;
                                        }

                                        // 句末溯源：开启且命中知识库时，解析 [N] 得干净正文 + sentenceRefs，
                                        // 与主流程（finalizeSentenceCitation）一致，避免 legacy 路径残留 [1] 却无引用。
                                        String finalContent = completeReply;
                                        String sentenceRefsJson = null;
                                        try {
                                            if (Boolean.TRUE.equals(finalContext.agent.getSentenceCiteEnabled())
                                                    && CollUtil.isNotEmpty(finalContext.searchResults)
                                                    && StrUtil.isNotBlank(completeReply)) {
                                                List<KbDocumentResponse> uniqueDocs =
                                                        contextAssembler.dedupeDocuments(finalContext.searchResults);
                                                CitationResult citation = sentenceCitationParser.parse(completeReply,
                                                        uniqueDocs);
                                                finalContent = citation.getCleanContent();
                                                if (CollUtil.isNotEmpty(citation.getSentenceRefs())) {
                                                    sentenceRefsJson = JSONUtil.toJsonStr(citation.getSentenceRefs());
                                                }
                                            }
                                        } catch (Exception e) {
                                            log.warn("句末溯源解析失败，降级为原正文: {}", e.getMessage());
                                        }

                                        try {
                                            String documentIds = CollUtil.isNotEmpty(finalContext.searchResults)
                                                    ? finalContext.searchResults.stream()
                                                            .map(doc -> String.valueOf(doc.getDocumentId()))
                                                            .filter(id -> id != null)
                                                            .collect(Collectors.joining(","))
                                                    : null;
                                            if (finalContext.regenerateMessageId != null) {
                                                int uw = finalContext.usedWebSearch ? 1 : 0;
                                                aiChatMessageMapper.updateContentAndDocumentIdsAndUsedWebSearchById(
                                                        finalContext.regenerateMessageId, finalContent, documentIds,
                                                        null, uw,
                                                        snapshotChatModelLabel(finalContext.aiModelId),
                                                        uw == 1 ? snapshotWebSearchEngineLabel() : null,
                                                        null, null, sentenceRefsJson);
                                                log.info("流式响应完成，更新AI回复成功（regenerate），messageId={}, 长度: {}",
                                                        finalContext.regenerateMessageId, finalContent.length());
                                            } else {
                                                AiChatMessage aiMessage = new AiChatMessage();
                                                aiMessage.setSessionId(finalContext.session.getId());
                                                aiMessage.setRole("assistant");
                                                aiMessage.setContent(finalContent);
                                                aiMessage.setRequestSource(resolveRequestSource(request));
                                                aiMessage.setMessageOrder(
                                                        getNextMessageOrder(finalContext.session.getId()));
                                                aiMessage.setDocumentIds(documentIds);
                                                aiMessage.setUsedWebSearch(finalContext.usedWebSearch ? 1 : 0);
                                                aiMessage.setCreateTime(DateUtils.getNowDate());
                                                aiMessage.setSentenceRefsJson(sentenceRefsJson);
                                                fillModelSnapshot(aiMessage, finalContext.usedWebSearch,
                                                        finalContext.aiModelId);
                                                aiChatMessageMapper.insert(aiMessage);
                                                log.info("流式响应完成，保存AI回复成功，长度: {}, 前100字符: {}",
                                                        finalContent.length(),
                                                        finalContent.length() > 100 ? finalContent.substring(0, 100)
                                                                : finalContent);
                                            }
                                        } catch (Exception e) {
                                            log.error("保存AI回复到数据库失败", e);
                                        }
                                    } else {
                                        log.warn("流式响应完成，但累积的文本为空，跳过保存");
                                    }
                                })
                                .onErrorResume(e -> {
                                    log.error("流式响应出错", e);
                                    return Flux.error(e);
                                });
                    } catch (

                Exception e) {
                        log.error("流式聊天处理失败", e);
                        return Flux.error(e);
                    }
                });

    }

    /**
     * 提取文本内容（用于流式响应，只提取增量文本）
     */
    private String extractStreamTextContent(org.springframework.ai.chat.messages.AssistantMessage assistantMessage) {
        try {
            // 方法1: 反射获取textContent（流式响应中应该是增量文本）
            java.lang.reflect.Field textContentField = assistantMessage.getClass()
                    .getDeclaredField("textContent");
            textContentField.setAccessible(true);
            Object textContent = textContentField.get(assistantMessage);
            if (textContent != null) {
                String text = textContent.toString();
                // 验证不是完整的对象字符串
                if (!text.startsWith("AssistantMessage") && !text.contains("metadata=")) {
                    return text;
                }
            }
        } catch (Exception e) {
            log.warn("反射获取textContent失败: {}", e.getMessage(), e);
        }

        // 方法2: 从toString中提取（流式响应中可能包含增量文本）
        String toString = assistantMessage.toString();
        // 如果toString本身就是纯文本（不包含对象结构），直接返回
        if (!toString.startsWith("AssistantMessage") && !toString.contains("metadata=")
                && !toString.contains("textContent=")) {
            return toString;
        }

        // 方法3: 从toString中提取textContent字段
        int textContentIndex = toString.indexOf("textContent=");
        if (textContentIndex > 0) {
            int start = textContentIndex + "textContent=".length();
            // 优先查找 ",metadata"（注意前面有逗号），这是最可靠的结束标记
            int metadataIndex = toString.indexOf(",metadata", start);
            int end;

            if (metadataIndex > start) {
                end = metadataIndex;
            } else {
                // 如果没有找到,metadata，尝试找结束括号]
                int closingBracket = toString.indexOf("]", start);
                if (closingBracket > start) {
                    end = closingBracket;
                } else {
                    end = toString.length();
                }
            }

            String text = toString.substring(start, end).trim();
            if (!text.isEmpty() && !text.equals("null")) {
                return text;
            }
        }

        return "";
    }

    /**
     * 从字符串中提取textContent（用于处理完整的对象字符串）
     * 格式可能是：
     * 1. textContent=你, metadata={...}]
     * 2. 你, metadata={...}]
     * 3. AssistantMessage[...textContent=你, metadata={...}]
     */
    private String extractTextFromString(String str) {
        if (str == null || str.isEmpty()) {
            return null;
        }

        // 如果字符串本身就是纯文本（不包含对象结构），直接返回
        if (!str.startsWith("AssistantMessage") && !str.contains("metadata=") && !str.contains("textContent=")) {
            return str;
        }

        String extractedText = null;

        // 方法1: 尝试提取textContent字段
        // 格式：textContent=你, metadata={...}]
        int textContentIndex = str.indexOf("textContent=");
        if (textContentIndex >= 0) {
            int start = textContentIndex + "textContent=".length();
            // 优先查找 ", metadata="（注意前面有逗号和空格）
            int metadataIndex = str.indexOf(", metadata=", start);
            int end;

            if (metadataIndex > start) {
                end = metadataIndex;
            } else {
                // 如果没有找到 ", metadata="，尝试找 ",metadata="（没有空格）
                metadataIndex = str.indexOf(",metadata=", start);
                if (metadataIndex > start) {
                    end = metadataIndex;
                } else {
                    // 最后尝试找结束括号 ]
                    int closingBracket = str.indexOf("]", start);
                    if (closingBracket > start) {
                        end = closingBracket;
                    } else {
                        end = str.length();
                    }
                }
            }

            extractedText = str.substring(start, end).trim();
            // 移除可能的引号
            if (extractedText.startsWith("\"") && extractedText.endsWith("\"")) {
                extractedText = extractedText.substring(1, extractedText.length() - 1);
            }
            if (extractedText.startsWith("'") && extractedText.endsWith("'")) {
                extractedText = extractedText.substring(1, extractedText.length() - 1);
            }

            // 如果提取的文本还包含 metadata=，递归提取
            if (extractedText != null
                    && (extractedText.contains(", metadata=") || extractedText.contains(",metadata="))) {
                String recursiveExtracted = extractTextFromString(extractedText);
                if (recursiveExtracted != null && !recursiveExtracted.isEmpty()) {
                    extractedText = recursiveExtracted;
                }
            }

            if (extractedText != null && !extractedText.isEmpty() && !extractedText.equals("null")) {
                log.debug("从textContent=提取成功: {}", extractedText);
                return extractedText;
            }
        }

        // 方法2: 如果textContent=不存在，尝试提取 ", metadata=" 前面的内容
        // 格式：你, metadata={...}]
        int metadataIndex = str.indexOf(", metadata=");
        if (metadataIndex < 0) {
            metadataIndex = str.indexOf(",metadata=");
        }
        if (metadataIndex > 0) {
            // 提取 metadata 前面的内容
            String beforeMetadata = str.substring(0, metadataIndex).trim();
            log.debug("提取metadata前的内容: {}", beforeMetadata);

            // 如果包含 textContent=，提取它
            if (beforeMetadata.contains("textContent=")) {
                extractedText = extractTextFromString(beforeMetadata);
                if (extractedText != null && !extractedText.isEmpty() && !extractedText.equals("null")) {
                    log.debug("从metadata前的textContent提取成功: {}", extractedText);
                    return extractedText;
                }
            } else if (!beforeMetadata.startsWith("AssistantMessage")
                    && !beforeMetadata.contains("metadata=")
                    && !beforeMetadata.contains("textContent=")) {
                // 纯文本，直接使用
                extractedText = beforeMetadata;
                // 移除可能的引号
                if (extractedText.startsWith("\"") && extractedText.endsWith("\"")) {
                    extractedText = extractedText.substring(1, extractedText.length() - 1);
                }
                if (extractedText.startsWith("'") && extractedText.endsWith("'")) {
                    extractedText = extractedText.substring(1, extractedText.length() - 1);
                }

                if (!extractedText.isEmpty() && !extractedText.equals("null")) {
                    log.debug("从metadata前提取成功: {}", extractedText);
                    return extractedText;
                }
            }
        }

        return null;
    }

    /**
     * 落库时记录模型管理中当前开启的对话模型、联网检索模型展示名（与当时配置一致）
     */
    private void fillModelSnapshot(AiChatMessage msg, boolean usedWebSearch, Long aiModelId) {
        msg.setChatModelName(snapshotChatModelLabel(aiModelId));
        msg.setWebSearchEngine(usedWebSearch ? snapshotWebSearchEngineLabel() : null);
    }

    /** 勾选知识库 id 转为父级名称快照（顿号拼接），写入用户消息供统计列表展示。 */
    private void applyBoundKnowledgeParentsToUserMessage(AiChatMessage userMessage, List<Long> selectedKnowledgeIds) {
        if (userMessage == null || !"user".equalsIgnoreCase(StrUtil.blankToDefault(userMessage.getRole(), ""))) {
            return;
        }
        userMessage.setBoundKnowledgeParents(buildBoundKnowledgeParentsSummary(selectedKnowledgeIds));
    }

    private void ensureKnowledgeSelectionForChat(AiAgent agent, ChatRequest request, Long userId) {
        if (agent == null || request == null) {
            return;
        }
        if (!request.isKnowledgeRetrievalEnabled()) {
            request.setSelectedKnowledgeIds(List.of());
            return;
        }
        // 通用智能体：动态范围；配置服务已校验 GENERAL + DYNAMIC 不变量
        if (AgentScopeMode.DYNAMIC.equals(agent.getScopeMode())) {
            if (userId == null) {
                throw new GeneralAgentException("请先登录", HttpStatus.UNAUTHORIZED);
            }
            boolean defaultAll = request.getSelectedKnowledgeIds() == null;
            List<Long> selected = accessibleKnowledgeResolver.validateAndNormalize(
                    userId, request.getSelectedKnowledgeIds());
            if (CollUtil.isEmpty(selected)) {
                if (defaultAll) {
                    // 未传 selectedKnowledgeIds 且用户没有任何可访问库：直接终止，不进入模型生成
                    throw new GeneralAgentException("暂无可检索的知识库，请联系管理员", HttpStatus.FORBIDDEN);
                }
                // 用户显式清空：本轮不使用知识库，按无检索正常回答，禁止回退为全部
                request.setEnableKnowledge(false);
                request.setSelectedKnowledgeIds(List.of());
                return;
            }
            request.setSelectedKnowledgeIds(selected);
            request.setKnowledgeScopeValidated(true);
            return;
        }
        // 普通智能体：保持原有固定绑定逻辑
        ensureFixedKnowledgeSelection(agent, request);
    }

    /**
     * 普通智能体固定绑定逻辑：原样保留，包括“请求与绑定无交集回退全部绑定库”的现有行为。
     */
    private void ensureFixedKnowledgeSelection(AiAgent agent, ChatRequest request) {
        if (agent == null || request == null) {
            return;
        }
        if (!request.isKnowledgeRetrievalEnabled()) {
            request.setSelectedKnowledgeIds(List.of());
            return;
        }
        List<Long> leafIds = AgentKnowledgeIdResolver.resolveRetrievalLeafIds(aiKnowledgeMapper, agent);
        List<Long> requested = request.getSelectedKnowledgeIds();
        if (CollUtil.isEmpty(leafIds)) {
            List<Long> validated = AgentKnowledgeIdResolver.filterValidLevel2Ids(aiKnowledgeMapper, requested);
            if (CollUtil.isNotEmpty(validated)) {
                log.info("[KB] 智能体 know_ids 未解析到叶子库，沿用请求中有效二级库 agentId={} count={} knowIds={}",
                        agent.getId(), validated.size(),
                        StrUtil.blankToDefault(agent.getKnowIds(), "(empty)"));
                request.setSelectedKnowledgeIds(validated);
                return;
            }
            log.info("[KB] 知识库开关已开但无可检索范围 agentId={} uniqueKey={} knowIds={} reqIds={} | "
                            + "请确认智能体已绑定二级知识库（仅选一级父库不会生效）",
                    agent.getId(), agent.getUniqueKey(),
                    StrUtil.blankToDefault(agent.getKnowIds(), "(empty)"), requested);
            request.setSelectedKnowledgeIds(List.of());
            return;
        }
        if (CollUtil.isEmpty(requested)) {
            request.setSelectedKnowledgeIds(leafIds);
            log.info("[KB] 请求未带 selectedKnowledgeIds，已从智能体绑定补全 agentId={} count={}",
                    agent.getId(), leafIds.size());
            return;
        }
        java.util.Set<Long> leafSet = new java.util.HashSet<>(leafIds);
        List<Long> matchedLeaves = requested.stream()
                .filter(id -> id != null && id > 0 && leafSet.contains(id))
                .distinct()
                .collect(Collectors.toList());
        if (CollUtil.isNotEmpty(matchedLeaves)) {
            request.setSelectedKnowledgeIds(matchedLeaves);
            return;
        }
        List<Long> validatedReq = AgentKnowledgeIdResolver.filterValidLevel2Ids(aiKnowledgeMapper, requested);
        List<Long> validatedInBound = validatedReq.stream()
                .filter(id -> leafSet.contains(id))
                .distinct()
                .collect(Collectors.toList());
        if (CollUtil.isNotEmpty(validatedInBound)) {
            log.info("[KB] 请求 ID 与绑定叶子库字面未交集，按 DB 校验后匹配 agentId={} count={}",
                    agent.getId(), validatedInBound.size());
            request.setSelectedKnowledgeIds(validatedInBound);
            return;
        }
        log.info("[KB] 请求的 selectedKnowledgeIds 与智能体绑定无交集，已回退为全部绑定叶子库 agentId={} reqIds={} leafCount={}",
                agent.getId(), requested, leafIds.size());
        request.setSelectedKnowledgeIds(leafIds);
    }

    /** 请求线程捕获当前用户 ID；未登录/匿名返回 null，由 GENERAL 守卫拒绝 */
    private Long resolveCurrentUserIdQuietly() {
        try {
            if (SecurityUtils.getLoginUser() != null) {
                return SecurityUtils.getUserId();
            }
        } catch (Exception ignore) {
            // 匿名/CRM 允许为 null；普通智能体语义不变
        }
        return null;
    }

    /** 本轮实际入口：API 记为 api，其余（Web/飞书/工单）记为 platform */
    private String resolveRequestSource(ChatRequest request) {
        if (request != null && ChatSource.API.getCode().equalsIgnoreCase(
                StrUtil.blankToDefault(request.getChatSource(), ""))) {
            return ChatSource.API.getCode();
        }
        return ChatSource.PLATFORM.getCode();
    }

    /**
     * 判断请求是否为通用智能体：优先按 uniqueKey，其次按 session 所属智能体。
     * 判断结果只用于缓存隔离，不能替代 Controller 层的类型分支与权限校验。
     */
    private boolean isGeneralAgentRequest(ChatRequest request) {
        if (request == null) {
            return false;
        }
        String uniqueKey = request.getUniqueKey();
        if (StrUtil.isNotBlank(uniqueKey)) {
            List<AiAgent> agents = aiAgentMapper.selectList(new LambdaQueryWrapper<AiAgent>()
                    .eq(AiAgent::getUniqueKey, uniqueKey));
            if (!agents.isEmpty()) {
                return AgentType.GENERAL.equals(agents.get(0).getAgentType());
            }
        }
        if (request.getSessionId() != null) {
            AiChatSession session = getById(request.getSessionId());
            if (session != null && session.getAgentId() != null) {
                AiAgent agent = aiAgentMapper.selectById(session.getAgentId());
                return agent != null && AgentType.GENERAL.equals(agent.getAgentType());
            }
        }
        return false;
    }

    /**
     * 通用智能体：应用会话配置快照。
     * 已有会话沿用快照，新会话在创建时写入最新配置。
     */
    private void applyGeneralChatConfig(AiAgent agent, ChatRequest request) {
        if (agent == null || request == null || !AgentType.GENERAL.equals(agent.getAgentType())) {
            return;
        }
        GeneralAgentConfigSnapshot snapshot = generalAgentConfigService.getSnapshot(request.getSessionId());
        if (request.getAiModelId() == null && snapshot.getDefaultModelId() != null) {
            request.setAiModelId(snapshot.getDefaultModelId());
        }
        request.setGeneralSystemPrompt(snapshot.getSystemPrompt());
        request.setChatSource(StrUtil.blankToDefault(request.getChatSource(), ChatSource.PLATFORM.getCode()));
    }

    private Long insertUserMessageAndBindAttachments(AiChatSession session, ChatRequest request) {
        AiChatMessage userMessage = new AiChatMessage();
        userMessage.setSessionId(session.getId());
        userMessage.setRole("user");
        userMessage.setContent(request.getMessage());
        userMessage.setMessageOrder(getNextMessageOrder(session.getId()));
        userMessage.setRequestSource(resolveRequestSource(request));
        userMessage.setCreateTime(DateUtils.getNowDate());
        applyBoundKnowledgeParentsToUserMessage(userMessage, request.getSelectedKnowledgeIds());
        userMessage.setSelectedKnowledgeIds(joinKnowledgeIds(request.getSelectedKnowledgeIds()));
        // 消息插入与附件严格认领同事务；认领失败时消息一并回滚
        chatMessagePersistService.insertAndClaim(
                userMessage, request.getAttachmentIds(), session.getUserKey());
        Boolean enableKnowledge = request.getEnableKnowledge();
        if (enableKnowledge == null) {
            enableKnowledge = CollUtil.isNotEmpty(request.getSelectedKnowledgeIds());
        }
        sessionKnowledgeSelectionService.saveSelection(
                session.getId(), request.getSelectedKnowledgeIds(), request.getEnableWebSearch(), enableKnowledge);
        return userMessage.getId();
    }

    /** 知识库 ID 列表 → 逗号分隔快照；null/空集合返回空串（表示「本次明确未选任何知识库」，与 null 老数据区分） */
    private String joinKnowledgeIds(List<Long> selectedKnowledgeIds) {
        if (CollUtil.isEmpty(selectedKnowledgeIds)) {
            return "";
        }
        return selectedKnowledgeIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }

    /** 逗号分隔快照 → 知识库 ID 列表 */
    private List<Long> parseKnowledgeIds(String csv) {
        if (StrUtil.isBlank(csv)) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String part : csv.split(",")) {
            if (StrUtil.isBlank(part)) {
                continue;
            }
            try {
                long id = Long.parseLong(part.trim());
                if (id > 0) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        return ids;
    }

    private String buildBoundKnowledgeParentsSummary(List<Long> selectedKnowledgeIds) {
        if (CollUtil.isEmpty(selectedKnowledgeIds)) {
            return null;
        }
        List<Long> ids = selectedKnowledgeIds.stream().filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) {
            return null;
        }
        List<AiKnowledge> nodes = aiKnowledgeMapper.selectList(
                new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, ids));
        if (CollUtil.isEmpty(nodes)) {
            return null;
        }
        Set<Long> parentIdSet = new HashSet<>();
        for (AiKnowledge k : nodes) {
            if (k != null && k.getLevel() != null && k.getLevel() == 2 && k.getParentId() != null) {
                parentIdSet.add(k.getParentId());
            }
        }
        Map<Long, String> parentNameById = new HashMap<>();
        if (!parentIdSet.isEmpty()) {
            List<AiKnowledge> parents = aiKnowledgeMapper.selectList(
                    new LambdaQueryWrapper<AiKnowledge>().in(AiKnowledge::getId, parentIdSet));
            for (AiKnowledge p : parents) {
                if (p != null && p.getId() != null) {
                    parentNameById.put(p.getId(), StrUtil.nullToEmpty(p.getName()).trim());
                }
            }
        }
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        for (AiKnowledge k : nodes) {
            if (k == null) {
                continue;
            }
            if (k.getLevel() != null && k.getLevel() == 2 && k.getParentId() != null) {
                String pn = parentNameById.get(k.getParentId());
                if (StrUtil.isNotBlank(pn)) {
                    labels.add(pn);
                } else {
                    String fallback = StrUtil.nullToEmpty(k.getName()).trim();
                    if (StrUtil.isNotBlank(fallback)) {
                        labels.add(fallback);
                    }
                }
            } else {
                String n = StrUtil.nullToEmpty(k.getName()).trim();
                if (StrUtil.isNotBlank(n)) {
                    labels.add(n);
                }
            }
        }
        if (labels.isEmpty()) {
            return null;
        }
        String joined = String.join("、", labels);
        return joined.length() > 500 ? joined.substring(0, 497) + "..." : joined;
    }

    private String snapshotChatModelLabel(Long aiModelId) {
        if (aiModelId != null) {
            return formatModelDisplay(aiModelMapper.selectById(aiModelId));
        }
        return formatModelDisplay(CollUtil.getFirst(aiModelMapper.selectEnabledListByModelType("chat")));
    }

    private String snapshotWebSearchEngineLabel() {
        return formatModelDisplay(aiModelMapper.selectEnabledByModelType("web_search"));
    }

    /** 自 startNanos 起的耗时（毫秒），用于链路分阶段日志 */
    private static long msSinceNanos(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static String formatModelDisplay(AiModel m) {
        if (m == null) {
            return null;
        }
        String p = m.getProviderName();
        String n = m.getModelName();
        if (StrUtil.isNotBlank(p) && StrUtil.isNotBlank(n)) {
            return p + " / " + n;
        }
        return StrUtil.isNotBlank(n) ? n : p;
    }

    /**
     * 流式聊天上下文
     */
    private static class StreamChatContext {
        final AiAgent agent;
        final AiChatSession session;
        final List<Message> messages;
        final List<KbDocumentResponse> searchResults;
        /** 重新生成时：要更新的 AI 消息 ID，流式完成后 update 而非 insert */
        final Long regenerateMessageId;
        final boolean usedWebSearch;
        /** 指定 ai_model.id，null 表示默认已加载 Chat */
        final Long aiModelId;
        /** 进入流式链路起点（保存用户消息后、检索前）的单调时间，用于与大模型首包对比 */
        final long pipelineStartNanos;

        StreamChatContext(AiAgent agent, AiChatSession session, List<Message> messages,
                List<KbDocumentResponse> searchResults, Long regenerateMessageId, boolean usedWebSearch,
                Long aiModelId, long pipelineStartNanos) {
            this.agent = agent;
            this.session = session;
            this.messages = messages;
            this.searchResults = searchResults;
            this.regenerateMessageId = regenerateMessageId;
            this.usedWebSearch = usedWebSearch;
            this.aiModelId = aiModelId;
            this.pipelineStartNanos = pipelineStartNanos;
        }
    }

    /**
     * 消息指纹 / 流缓存 key 计算方式：
     * 1. uniqueKey 部分：request.getUniqueKey()，空则用 "u"
     * 2. 消息部分：request.getMessage() 先 \r/\n 换空格、trim、连续空格压成单个空格
     * 3. 指纹 fp：消息长度≤200 则整段作为 fp，否则取前200字 + "|" + 长度 + "|" + hashCode
     * 4. 最终 key = uniqueKey + "|" + fp
     * 用于请求级去重：相同 key 复用同一 Flux，避免大模型被调两次。
     */
    private static String streamCacheKey(ChatRequest request, Long userId) {
        String uk = StrUtil.isBlank(request.getUniqueKey()) ? "u" : request.getUniqueKey().trim();
        String msg = request.getMessage() == null ? "" : request.getMessage();
        msg = msg.replace("\r", " ").replace("\n", " ").trim();
        while (msg.contains("  ")) {
            msg = msg.replace("  ", " ");
        }
        String fp = msg.length() <= 200 ? msg : msg.substring(0, 200) + "|" + msg.length() + "|" + msg.hashCode();
        String key = uk + "|" + fp;
        // 重新生成使用独立 key，不复用首次回答缓存
        if (request.getRegenerateMessageId() != null) {
            key = key + "|regen_" + request.getRegenerateMessageId();
        }
        // 联网检索、知识库选择影响回答内容，需纳入缓存 key
        key = key + "|web=" + Boolean.TRUE.equals(request.getEnableWebSearch());
        key = key + "|kbOn=" + request.isKnowledgeRetrievalEnabled();
        if (request.getSelectedKnowledgeIds() != null && !request.getSelectedKnowledgeIds().isEmpty()) {
            key = key + "|kb=" + request.getSelectedKnowledgeIds().stream().map(String::valueOf)
                    .collect(Collectors.joining(","));
        }
        // 附件内容影响回答，必须使用改写前的原始附件 ID 参与缓存 key，避免不同图片/文档串答
        if (CollUtil.isNotEmpty(request.getAttachmentIds())) {
            key = key + "|att=" + request.getAttachmentIds().stream().map(String::valueOf)
                    .collect(Collectors.joining(","));
        }
        key = key + "|mid=" + (request.getAiModelId() != null ? request.getAiModelId() : "def");
        // 普通智能体缓存 key 追加请求线程捕获的用户 ID，避免跨用户复用；未登录使用 anon
        key = key + "|uid=" + (userId != null ? userId : "anon");
        return key;
    }

    /**
     * 流式聊天整体链路（便于排查与维护）：
     * 1) Controller：SseEmitter + 单次
     * subscribe，onNext→emitter.send，onComplete→emitter.complete()，onError→emitter.completeWithError；断开/超时→dispose
     * 订阅。
     * 2) 本方法返回：startFlux.concatWith(chunkFlux).concatWith(afterChunksFlux)，外层
     * onErrorResume/replay().autoConnect(1)/doFinally 清缓存。
     * 3) 结束来源：① 主路径 = takeUntil(hasFinishReason)，收到大模型结束 chunk 即结束；② 兜底 =
     * timeout(90s) 无新数据；③ 取消/错误经 onErrorResume 转 Flux.empty()，保证链 onComplete。
     * 4) chunkFlux = responseFlux.publishOn(prefetch=1).doOnCancel(入库).concatMap(拼 chunk
     * 事件)；chunkFlux 完成→afterChunksFlux 执行。publish(1) 避免一次向上游要 256 个 token 再整批倒出。
     * 5) afterChunksFlux：defer 内入库 + 发 references + complete；异常时仍入库并发最小
     * complete，保证前端必收 complete。
     * 6) 前端中断：Controller dispose 订阅→chunkFlux 被 cancel→doOnCancel 入库。
     */
    @Override
    public Flux<Map<String, String>> streamChatWithMetadata(ChatRequest request) {
        return streamChatWithMetadata(request, false, null);
    }

    @Override
    public Flux<Map<String, String>> streamChatWithMetadata(ChatRequest request,
            boolean allowDirectImageInput, PreparedTurn preparedRegeneration) {
        // 请求线程捕获用户 ID，避免进入 Mono 后 SecurityContext 丢失
        Long streamUserId = resolveCurrentUserIdQuietly();
        boolean generalAgent = isGeneralAgentRequest(request);
        // 通用智能体的范围、配置、权限随请求变化，禁止读取或写入 STREAM_CACHE
        String cacheKey = generalAgent ? null : streamCacheKey(request, streamUserId);
        log.warn("[STREAM_DEBUG] streamChatWithMetadata 被调用 thread={} key={} sessionId={} msgLen={}",
                Thread.currentThread().getName(), cacheKey, request.getSessionId(),
                request.getMessage() != null ? request.getMessage().length() : 0);

        Object lock = generalAgent ? null : STREAM_LOCKS.computeIfAbsent(cacheKey, k -> new Object());
        if (!generalAgent) {
            synchronized (lock) {
                StreamCacheEntry entry = STREAM_CACHE.get(cacheKey);
                if (entry != null && !entry.isExpired()) {
                    log.warn("[STREAM_DEBUG] 命中同请求流缓存（未过期），复用 Flux 避免重复调用大模型 key={}", cacheKey);
                    // 缓存命中时仍需：1) 保存当前请求的用户消息 2) 重放时从 complete 事件解析内容并入库 AI 回复
                    return Mono.fromCallable(() -> prepareStreamContextForCacheHit(request))
                            .flatMapMany(ctx -> entry.flux
                                    .delayElements(Duration.ofMillis(20)) // 模拟流式发送，避免事件瞬间全部推导致前端渲染异常
                                    .doOnNext(event -> {
                                        if ("complete".equals(event.get("eventType"))) {
                                            String data = event.get("data");
                                            if (StrUtil.isNotBlank(data)) {
                                                saveAiReplyFromCompleteEvent(ctx, data);
                                            }
                                        }
                                    }))
                            .subscribeOn(Schedulers.boundedElastic());
                }
                if (entry != null && entry.isExpired()) {
                    STREAM_CACHE.remove(cacheKey);
                    log.info("[STREAM_DEBUG] 流缓存已过期，将重建 key={}", cacheKey);
                }
            }
        }
        log.warn("[STREAM_DEBUG] 未命中流缓存，将创建新流（会触发一次大模型） key={}", cacheKey);
        // 排查说明：若日志里出现两次「大模型 Flux 被订阅」，说明 flatMapMany 跑了两次 =
        // 本方法被调用了两次且第二次未命中缓存。请对照上方「streamChatWithMetadata 被调用」条数：若为 2 且 key
        // 相同则属并发竞态（考虑锁内建链）；若为 2 且 key 不同则两条请求的 uniqueKey/消息不一致；若为 1 则可能是框架对同一返回 Flux
        // 订阅了两次，需查 WebFlux/MVC 对 Flux 的消费方式。

        // 联网检索额度：必须在请求线程提前获取 userId/deptId，Mono.fromCallable 会在异步线程执行，其内
        // SecurityContext 无上下文导致取不到用户信息，进而 recordUsage 写入 user_id=-1，真实用户额度不会扣减
        Long webSearchUserId = null;
        Long webSearchDeptId = null;
        try {
            if (SecurityUtils.getLoginUser() != null) {
                webSearchUserId = SecurityUtils.getUserId();
                webSearchDeptId = SecurityUtils.getDeptId();
            }
        } catch (Exception e) {
            log.debug("获取当前用户信息失败（可能为未登录）: {}", e.getMessage());
        }
        if (Boolean.TRUE.equals(request.getEnableWebSearch())) {
            log.info("流式聊天(streamChatWithMetadata)启用联网检索，userId={} deptId={}", webSearchUserId, webSearchDeptId);
        }
        Long finalWebSearchUserId = webSearchUserId;
        Long finalWebSearchDeptId = webSearchDeptId;

        // 流程节点回显：先发送检索阶段事件（知识库 + 可选联网），客户端/飞书可立即展示进度。
        // 知识库 stage 仅在用户开启知识库检索时推送，与联网 stage 的开关门控保持对称，
        // 避免关闭知识库时仍回显「知识库搜索中」误导用户（此时 Pipeline 实际已 skipKb，不发 KB 检索）。
        Flux<Map<String, String>> stageKnowledgeFlux = request.isKnowledgeRetrievalEnabled()
                ? Flux.just(Map.of("eventType", "stage",
                        "data", "{\"step\":\"knowledge_retrieval\",\"label\":\"知识库搜索中\"}"))
                : Flux.empty();
        Flux<Map<String, String>> stageWebFlux = Boolean.TRUE.equals(request.getEnableWebSearch())
                ? Flux.just(Map.of("eventType", "stage",
                        "data", "{\"step\":\"web_retrieval\",\"label\":\"网络资源搜索中\"}"))
                : Flux.empty();
        Flux<Map<String, String>> stageSearchFlux = Flux.concat(stageKnowledgeFlux, stageWebFlux);

        // 边跑边推：unicast sink；delayElements 强制每条 stage 分帧推到 SSE（避免 Reactor 同线程 onNext 批量到达）。
        // 注意：unicast sink 的 asFlux() 只允许单订阅者。外层 flux 用 replay().refCount(1) 时，MVC 异步"先订后取消再重订"
        // 会重连 source，导致 liveProgressFlux 被二次订阅 → "Sinks.many().unicast() sinks only allow a single Subscriber"。
        // 故这里 publish().autoConnect(1) 把冷流转成热流，重连时复用同一上游订阅，不再二次订阅 unicast sink。
        Sinks.Many<StageEvent> progressSink = Sinks.many().unicast().onBackpressureBuffer();
        Flux<Map<String, String>> liveProgressFlux = progressSink.asFlux()
                .map(AiChatServiceImpl::stageEventToSseMap)
                .delayElements(STAGE_SSE_GAP)
                .publishOn(Schedulers.boundedElastic())
                .publish()
                .autoConnect(1);

        List<Map<String, String>> cachedEvents = Collections.synchronizedList(new ArrayList<>());
        Mono<StreamChatContextWithMetadata> contextMono = Mono.fromCallable(() -> {
            final long pipelineStartNanos = System.nanoTime();
            try {
                List<AiAgent> agents = aiAgentMapper.selectList(
                        new LambdaQueryWrapper<AiAgent>()
                                .eq(AiAgent::getUniqueKey, request.getUniqueKey()));
                if (CollUtil.isEmpty(agents)) {
                    throw new RuntimeException("智能体不存在！");
                }
                AiAgent agent = agents.get(0);

                applyGeneralChatConfig(agent, request);
                ensureKnowledgeSelectionForChat(agent, request, streamUserId);

                AiChatSession session = resolveSessionForChat(agent, request);

                ChatModelCapability capability = null;
                PreparedTurn prepared = null;
                if (allowDirectImageInput) {
                    // GENERAL 只读会话快照，不能把 applyGeneralChatConfig 写入的 ID 当成客户端显式模型
                    Long explicitModelId = AgentType.GENERAL.equals(agent.getAgentType())
                            ? null : request.getAiModelId();
                    capability = capabilityResolver.resolveForSession(session.getId(), explicitModelId);
                    request.setAiModelId(capability.modelId());
                    if (request.getRegenerateMessageId() == null) {
                        prepared = chatImageTurnPreparer.prepareNew(
                                session, request.getAttachmentIds(), capability);
                    } else {
                        if (preparedRegeneration == null) {
                            throw new IllegalStateException("重新生成缺少已预检的图片上下文");
                        }
                        prepared = preparedRegeneration;
                    }
                }

                // 3. 保存用户消息（重新生成时跳过，用户消息已存在）
                if (request.getRegenerateMessageId() == null) {
                    insertUserMessageAndBindAttachments(session, request);
                }

                List<Long> documentAttachmentIds = prepared != null
                        ? prepared.documentAttachmentIds() : request.getAttachmentIds();
                long retrieveWallStart = System.nanoTime();
                ChatPipelineResult pipeline = chatTurnPipelineService.execute(
                        agent, session.getId(), request, request.getRegenerateMessageId(),
                        finalWebSearchUserId, finalWebSearchDeptId, progressSink, null,
                        documentAttachmentIds);
                List<KbDocumentResponse> searchResults = pipeline.getSearchResults();
                List<WebSearchResult> webResults = pipeline.getWebResults();

                log.info("[耗时] 流式(metadata)-检索等待(知识库+联网并发): {} ms | 知识库命中={} 联网条数={}",
                        msSinceNanos(retrieveWallStart), searchResults.size(), webResults.size());
                log.info("检索数据条数：知识库={} 联网={}", searchResults.size(), webResults.size());

                fillKbRefDocumentIds(request, searchResults);
                if (CollUtil.isNotEmpty(webResults)) {
                    request.setWebSearchRefs(new java.util.ArrayList<>(webResults));
                } else {
                    request.setWebSearchRefs(null);
                }

                log.info("系统提示词大小：{} turnType={}", pipeline.totalPromptChars(),
                        pipeline.getTurnPlan() != null ? pipeline.getTurnPlan().getTurnType() : "n/a");
                List<Message> messages = pipeline.getMessages();
                if (prepared != null && prepared.hasImages()) {
                    messages = chatImageTurnPreparer.attachImages(messages, prepared.images());
                }
                log.info("[耗时] 流式(metadata)-至大模型 stream 前(检索+拼提示/消息): {} ms | sessionId={}",
                        msSinceNanos(pipelineStartNanos), session.getId());

                // 生成 messageId：重新生成用真实 id，首次回答用临时 id
                String messageId = request.getRegenerateMessageId() != null
                        ? String.valueOf(request.getRegenerateMessageId())
                        : "msg_" + System.currentTimeMillis() + "_" + session.getId();

                boolean usedWebSearch = Boolean.TRUE.equals(request.getEnableWebSearch());
                StreamChatContextWithMetadata context = new StreamChatContextWithMetadata(agent, session, messages,
                        searchResults, webResults, usedWebSearch, messageId, request.getRegenerateMessageId(),
                        request.getAiModelId(), pipelineStartNanos, pipeline.getRetrievalStats(),
                        pipeline.getProgressSink());
                context.setRequestSource(resolveRequestSource(request));
                context.setTemplateFieldHits(pipeline.getTemplateFieldHits());
                context.setAttachmentSummary(pipeline.getAttachmentSummary());
                context.setUniqueDocuments(pipeline.getUniqueDocuments());
                emitPostRetrievalProgressStages(progressSink, searchResults, webResults, usedWebSearch,
                        pipeline.getRetrievalStats(), pipeline.getTemplateFieldHits());
                return context;
            } finally {
                StageProgressEmitter.complete(progressSink);
            }
        }).subscribeOn(Schedulers.boundedElastic()).cache();

        // 边跑边推：liveProgressFlux 订阅时即启动 Pipeline（contextMono），检索线程实时 emit stage；
        // 与 SkillStreamServiceImpl 同构，避免 concat 顺序导致 Pipeline 未启动、progress 被整段 replay。
        Flux<Map<String, String>> flux = Flux.concat(
                stageSearchFlux,
                liveProgressFlux.doOnSubscribe(s -> Schedulers.boundedElastic().schedule(contextMono::subscribe)),
                contextMono.flatMapMany(context -> {
                    try {
                        Object model = modelManager.getChatModel(context.getAiModelId());
                        if (!(model instanceof org.springframework.ai.chat.model.ChatModel)) {
                            return Flux.error(new RuntimeException("当前模型不是 ChatModel 类型"));
                        }
                        org.springframework.ai.chat.model.ChatModel chatModel = (org.springframework.ai.chat.model.ChatModel) model;

                        AiModel chatModelEntity = resolveChatModelEntity(context.getAiModelId());
                        java.util.Map<String, Object> promptVendorExtras = ChatModelPromptFactory
                                .vendorExtrasForModel(chatModelEntity);
                        log.info("[STREAM_DEBUG] Prompt vendorExtraKeys={} model={}",
                                promptVendorExtras.isEmpty() ? "[]" : promptVendorExtras.keySet(),
                                chatModelEntity != null ? chatModelEntity.getModelName() : "null");
                        Prompt prompt = ChatModelPromptFactory.buildPrompt(context.getMessages(), chatModelEntity);

                        String startData = "{\"messageId\":\"" + context.getMessageId() + "\",\"status\":\"thinking\"}";
                        Map<String, String> startEvent = Map.of("eventType", "start", "data", startData);

                        log.info("[STREAM_DEBUG] 开始流式响应 sessionId={} messageId={}", context.getSession().getId(),
                                context.getMessageId());
                        logChatInvokeDetail(context.getMessages(), true, context.getAiModelId());

                        // 关键：MVC 异步会先订后取消再由另一线程重订，若用 refCount(1) 会断开导致重连=大模型调两次。改为 autoConnect(1)
                        // 连接后不断开，多订阅者共享同一次调用。
                        // 结束信号：1) 主路径 = 大模型返回 finish reason 时结束（takeUntil），入库 + 发 complete 给前端；2) 前端中断
                        // = doOnCancel 入库；3) 兜底 = 超时结束。
                        // 收到 finish 后 takeUntil 会 cancel 上游，上游可能回传 onError，用 onErrorResume 统一转成
                        // Flux.empty() 保证链以 onComplete 收尾，afterChunksFlux 必跑、前端必收 complete。
                        // ★ 两段式超时（GLM/OpenAI 推理网关不流式吐思考，而是服务端憋住整个思考阶段再一次性吐，实测首包可达 75s+）：
                        //   - 首包前（思考阶段）：给长超时 firstPacketTimeoutSec，避免长思考被误杀（90s 离实测 75.6s 只差 14s，复杂问题必误判）；
                        //   - 首包后（开始蹦字）：流中卡顿 streamTimeoutSeconds 无新数据才算真卡死，及时检测连接/模型僵死。
                        final int firstPacketTimeoutSec = 300;
                        final int streamTimeoutSeconds = 90;
                        final long llmStreamStartNanos = System.nanoTime();
                        AtomicBoolean firstLlmChunkLogged = new AtomicBoolean(false);
                        Flux<ChatResponse> responseFlux = chatModel.stream(prompt)
                                .doOnNext(cr -> {
                                    if (cr != null && firstLlmChunkLogged.compareAndSet(false, true)) {
                                        log.info(
                                                "[耗时] 流式(metadata)-大模型首包: {} ms (自发起 stream) | 自进入链路: {} ms | sessionId={} messageId={}",
                                                msSinceNanos(llmStreamStartNanos),
                                                msSinceNanos(context.getPipelineStartNanos()),
                                                context.getSession().getId(), context.getMessageId());
                                    }
                                })
                                .doOnSubscribe(s -> log.info("[STREAM_DEBUG] 大模型 Flux 被订阅，ID：{}", s.hashCode()))
                                .doOnComplete(() -> log.info("[STREAM_DEBUG] 大模型 Flux onComplete（正常结束）"))
                                .doOnCancel(() -> log.warn("[STREAM_DEBUG] 大模型 Flux onCancel"))
                                .<ChatResponse>handle((cr, sink) -> {
                                    if (cr != null) {
                                        sink.next(cr);
                                        if (hasFinishReason(cr)) {
                                            log.info("[STREAM_DEBUG] 收到 finish reason，结束流并同步前端");
                                            sink.complete();
                                        }
                                    }
                                })
                                // 两段式超时：首包前 firstPacketTimeoutSec（思考阶段），首包后每 chunk 间隔 streamTimeoutSeconds（卡顿检测）
                                .timeout(
                                        Mono.delay(Duration.ofSeconds(firstPacketTimeoutSec)),
                                        t -> Mono.delay(Duration.ofSeconds(streamTimeoutSeconds)))
                                .onErrorResume(e -> {
                                    Throwable t = e;
                                    while (t != null) {
                                        if (t instanceof TimeoutException)
                                            break;
                                        t = t.getCause();
                                    }
                                    boolean isTimeout = (t != null) || (e.getMessage() != null
                                            && e.getMessage().toLowerCase().contains("timeout"));
                                    if (isTimeout) {
                                        // 首包未到 = 思考阶段超时；首包已到 = 流中卡顿。分别提示，便于定位
                                        boolean firstPhase = !firstLlmChunkLogged.get();
                                        String msg = firstPhase
                                                ? "大模型首包超时（" + firstPacketTimeoutSec
                                                        + "s 内无响应，可能正在长时间思考），请稍后重试"
                                                : "大模型响应超时（" + streamTimeoutSeconds + "s 内无新数据）";
                                        log.warn("[STREAM_DEBUG] {} firstPacketLogged={}", msg, firstLlmChunkLogged.get());
                                        return Flux.error(new RuntimeException(msg));
                                    }
                                    // 正常结束后上游可能伴随 cancel/closed 异常，按正常结束处理，避免误报
                                    String em = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
                                    if (em.contains("cancel") || em.contains("closed")
                                            || em.contains("connection reset")) {
                                        log.info("[STREAM_DEBUG] 流结束伴随连接关闭信号，按正常结束处理: {}", e.getMessage());
                                        return Flux.empty();
                                    }
                                    return Flux.error(new RuntimeException("大模型节点异常: "
                                            + (e.getMessage() != null ? e.getMessage() : "未知错误"), e));
                                })
                                // prefetch=1：避免 publish() 默认向上游一次要 256 个 token，在内存里堆完再往 SSE 倒
                                // （浏览器 Network 上就是很规律的「卡一会、喷一会」）。
                                .publish(1)
                                .autoConnect(1);

                        // 关键修复2：使用线程安全的StringBuilder，并且增加更严格的重复检测
                        AtomicReference<StringBuilder> fullTextRef = new AtomicReference<>(new StringBuilder());
                        AtomicBoolean streamSavedRef = new AtomicBoolean(false); // 防止正常结束与取消时重复入库
                        AtomicInteger chunkIndex = new AtomicInteger(0);
                        AtomicReference<String> lastProcessedChunk = new AtomicReference<>(""); // 记录上一个chunk
                        // 2.10 思考链：GLM/DeepSeek/vLLM 等在 delta.reasoning 或 delta.reasoning_content 里返回思考过程，
                        // Spring AI OpenAI 适配放入 AssistantMessage.metadata（key=reasoningContent）。
                        // 前端按  协议解析折叠展示。thinkOpened/ThinkClosed 保证标签在流式增量下只开/闭一次。
                        AtomicBoolean thinkOpened = new AtomicBoolean(false);
                        AtomicBoolean thinkClosed = new AtomicBoolean(false);
                        /** 部分网关（含 GLM）在 SSE 中返回累积式 reasoning_content，需与上一 chunk 做差分。 */
                        AtomicReference<String> lastReasoningFull = new AtomicReference<>("");
                        AtomicInteger reasoningMetaDebugLeft = new AtomicInteger(5);
                        final StreamChatContextWithMetadata finalContext = context;

                        // retrieval_done / generating 已在 contextMono 经 liveProgressFlux 推出；此处仅 start → chunk
                        Flux<Map<String, String>> postRetrievalFlux = Flux.just(startEvent)
                                .delaySubscription(STAGE_SSE_GAP);

                        // 关键修复3：优化chunk处理逻辑；取消/中断时 doOnCancel + doFinally 双路入库，保证前端断开必入库
                        Flux<Map<String, String>> chunkFlux = responseFlux
                                .publishOn(Schedulers.boundedElastic(), 1)
                                .doOnCancel(() -> {
                                    log.info("[STREAM_DEBUG] chunkFlux 被取消（前端断开），入库");
                                    saveStreamReplyToDbIfNeeded(fullTextRef, finalContext, streamSavedRef);
                                })
                                .doFinally(s -> {
                                    if (s == SignalType.CANCEL) {
                                        log.info("[STREAM_DEBUG] chunkFlux doFinally CANCEL，兜底入库");
                                        saveStreamReplyToDbIfNeeded(fullTextRef, finalContext, streamSavedRef);
                                    }
                                })
                                .concatMap(chatResponse -> {
                                    try {
                                        if (chatResponse == null || chatResponse.getResult() == null
                                                || chatResponse.getResult().getOutput() == null) {
                                            return Mono.empty();
                                        }

                                        Message output = chatResponse.getResult().getOutput();
                                        if (!(output instanceof AssistantMessage)) {
                                            return Mono.empty();
                                        }

                                        AssistantMessage assistantMessage = (AssistantMessage) output;
                                        String text = assistantMessage.getText();
                                        // 2.10 思考链：从 metadata 取 reasoning_content 增量，用  包裹 emit。
                                        // 思考阶段正文 text 通常为空，故必须在下面的「空 chunk」短路之前处理，否则会被丢弃。
                                        String rcStr = extractStreamReasoningFromAssistant(assistantMessage, lastReasoningFull);
                                        // 2.10 思考链：同 chunk 可能同时携带 reasoning 增量与正文（推理转正文的衔接处）。
                                        // 必须把思考段 emit 出去但【不要提前 return】，否则该 chunk 的正文 text 会被整段丢弃
                                        // （表现为「只有思考没正文」/「正文开头断层」）。故先缓存 thinkEvent，落回正文分支时再一并上抛。
                                        Map<String, String> thinkEvent = null;
                                        if (rcStr != null) {
                                                    String thinkDelta = rcStr;
                                                    if (thinkOpened.compareAndSet(false, true)) {
                                                        thinkDelta = "<think>" + thinkDelta;
                                                        log.info("[STREAM_DEBUG] 首个思考增量 len={}", thinkDelta.length());
                                                    }
                                                    int tidx = chunkIndex.incrementAndGet();
                                                    // 2.10 思考段同步累加进 fullTextRef，保证入库 content 含思考标签，
                                                    // 流结束后 loadMessages 拉取的内容与流式渲染一致，思考区块不丢。
                                                    StringBuilder rcSb = fullTextRef.get();
                                                    StringBuilder rcNew = new StringBuilder(rcSb).append(thinkDelta);
                                                    while (!fullTextRef.compareAndSet(rcSb, rcNew)) {
                                                        rcSb = fullTextRef.get();
                                                        rcNew = new StringBuilder(rcSb).append(thinkDelta);
                                                    }
                                                    log.debug("[STREAM_DEBUG] think#{} 思考增量 len={} total_after={}", tidx, thinkDelta.length(), rcNew.length());
                                                    // 专用 think 事件：前端立即渲染，避免与普通 chunk 节流/解析路径耦合
                                                    String thinkData = "{\"content\":\"" + escapeJson(thinkDelta) + "\"}";
                                                    thinkEvent = Map.of("eventType", "think", "data", thinkData);
                                        }
                                        // 关键：finish reason 的 chunk 常为空（仅元数据），必须在 return 前检查，否则会漏发 complete
                                        if ((text == null || text.isEmpty()) && hasFinishReason(chatResponse)) {
                                            log.info(
                                                    "[STREAM_DEBUG] 收到空 chunk 且含 finish reason，立即 emit references+complete 给前端");
                                            List<Map<String, String>> tailEvents = buildCompleteEvents(fullTextRef,
                                                    finalContext, streamSavedRef, "chat");
                                            return thinkEvent != null
                                                ? Flux.just(thinkEvent).concatWith(Flux.fromIterable(tailEvents))
                                                : Flux.fromIterable(tailEvents);
                                        }
                                        if (text == null || text.isEmpty()) {
                                            // 空正文但同 chunk 携带思考增量时仍须上抛，避免 thinking 丢失
                                            if (thinkEvent != null) {
                                                return Mono.just(thinkEvent);
                                            }
                                            if (reasoningMetaDebugLeft.getAndDecrement() > 0) {
                                                log.info(
                                                        "[STREAM_DEBUG] 空文本 chunk metadata={} assistant={}",
                                                        assistantMessage.getMetadata(),
                                                        StrUtil.sub(assistantMessage.toString(), 0, 240));
                                            }
                                            return Mono.empty();
                                        }

                                        // 清理metadata（提前处理，避免影响重复检测）
                                        int metaIndex = text.indexOf(", metadata=");
                                        if (metaIndex < 0) {
                                            metaIndex = text.indexOf(",metadata=");
                                        }
                                        if (metaIndex > 0) {
                                            text = text.substring(0, metaIndex).trim();
                                        }

                                        int idx = chunkIndex.incrementAndGet();
                                        StringBuilder sb = fullTextRef.get();
                                        String existingText = sb.toString();

                                        // 关键修复4：更严格的重复检测规则。
                                        // 对带 finish_reason 的终结块豁免——它通常是最后一段真实正文，误丢会造成「回答半截」。
                                        boolean isDuplicate = false;
                                        if (!hasFinishReason(chatResponse)) {
                                            // 规则1：和上一个chunk完全相同
                                            if (text.equals(lastProcessedChunk.get())) {
                                                log.warn("[STREAM_DEBUG] chunk#{} 与上一个chunk完全重复，跳过", idx);
                                                isDuplicate = true;
                                            }
                                            // 规则2：chunk是已有内容的后缀（大模型返回全文导致）
                                            else if (existingText.endsWith(text) && text.length() > 20) {
                                                log.warn("[STREAM_DEBUG] chunk#{} 是已有内容后缀，跳过 chunk_len={} existing_len={}",
                                                    idx, text.length(), existingText.length());
                                                isDuplicate = true;
                                            }
                                            // 规则3：累计全文重发（chunk 以已有内容为前缀且更长）→ 只取新增增量，不整段丢弃。
                                            // 原「80% 前缀 contains 即跳过」过宽：正文首块前缀撞上思考块会被误丢，改为前缀增量。
                                            else if (existingText.length() > 50 && text.length() > existingText.length()
                                                && text.startsWith(existingText)) {
                                                text = text.substring(existingText.length());
                                                log.info("[STREAM_DEBUG] chunk#{} 累计全文重发，仅保留增量 len={}", idx, text.length());
                                            }
                                            // 规则4：整块已存在（>50 字重复段落）→ 丢弃
                                            else if (existingText.length() > 50 && text.length() > 50
                                                && existingText.contains(text)) {
                                                log.warn("[STREAM_DEBUG] chunk#{} 整块内容已存在，跳过 chunk_len={}", idx, text.length());
                                                isDuplicate = true;
                                            }
                                        }
                                        if (isDuplicate) {
                                            log.debug(
                                                    "[STREAM_DEBUG] chunk#{} len={} skip=true total_after={} preview=[{}]",
                                                    idx, text.length(), sb.length(),
                                                    (text.length() > 60
                                                            ? text.substring(0, 60).replace("\n", "↵") + "..."
                                                            : text.replace("\n", "↵")));
                                            // 即使本块正文被判重复，同 chunk 的思考增量仍须上抛，避免 thinking 丢失
                                            return thinkEvent != null ? Mono.just(thinkEvent) : Mono.empty();
                                        }

                                        // 2.10 首个正文 delta 到达：若此前发过思考开标签，先补闭合标签。
                                        // 关键顺序：闭合标签必须「先于正文」写入 fullTextRef。否则 fullTextRef 会变成
                                        // <think>...正文</think>（闭标签在正文之后），complete 事件回传后前端
                                        // parseThinkBlocks 的非贪婪匹配会把正文开头吞进思考块、正文首字丢失。
                                        boolean isFirstAnswerChunk = thinkOpened.get()
                                                && thinkClosed.compareAndSet(false, true);
                                        if (isFirstAnswerChunk) {
                                            StringBuilder cbSb = fullTextRef.get();
                                            StringBuilder cbNew = new StringBuilder(cbSb).append("</think>");
                                            while (!fullTextRef.compareAndSet(cbSb, cbNew)) {
                                                cbSb = fullTextRef.get();
                                                cbNew = new StringBuilder(cbSb).append("</think>");
                                            }
                                            // fullTextRef 已变，重取 sb，避免下方 CAS 用到旧引用
                                            sb = fullTextRef.get();
                                        }

                                        // 安全追加正文（使用compareAndSet确保原子操作）
                                        StringBuilder newSb = new StringBuilder(sb).append(text);
                                        while (!fullTextRef.compareAndSet(sb, newSb)) {
                                            // CAS失败，重新获取最新的sb
                                            sb = fullTextRef.get();
                                            newSb = new StringBuilder(sb).append(text);
                                        }

                                        // 更新上一个chunk记录
                                        lastProcessedChunk.set(text);

                                        log.debug(
                                                "[STREAM_DEBUG] chunk#{} len={} skip=false total_after={} preview=[{}]",
                                                idx, text.length(), newSb.length(),
                                                (text.length() > 60 ? text.substring(0, 60).replace("\n", "↵") + "..."
                                                        : text.replace("\n", "↵")));

                                        String chunkData = "{\"content\":\"" + escapeJson(text) + "\",\"messageId\":\""
                                                + finalContext.getMessageId() + "\"}";
                                        Flux<Map<String, String>> chunkFluxItem = Flux
                                                .just(Map.of("eventType", "chunk", "data", chunkData));

                                        // 首个正文 delta：emit 时先发闭合标签再发正文，与 fullTextRef 写入顺序一致
                                        if (isFirstAnswerChunk) {
                                            Flux<Map<String, String>> closeFlux = Flux.just(Map.of("eventType", "chunk",
                                                    "data", "{\"content\":\"" + escapeJson("</think>") + "\"}"));
                                            chunkFluxItem = closeFlux.concatWith(chunkFluxItem);
                                        }

                                        // 关键修复：收到 finish reason 时立即 emit complete 事件，不依赖 afterChunksFlux（避免
                                        // publish/cancel 导致 completion 未传播）
                                        Flux<Map<String, String>> chunkWithThink = thinkEvent != null
                                                ? Flux.just(thinkEvent).concatWith(chunkFluxItem)
                                                : chunkFluxItem;
                                        if (hasFinishReason(chatResponse)) {
                                            log.info(
                                                    "[STREAM_DEBUG] chunk#{} 收到 finish reason，立即 emit references+complete 给前端",
                                                    idx);
                                            List<Map<String, String>> tailEvents = buildCompleteEvents(fullTextRef,
                                                    finalContext, streamSavedRef, "chat");
                                            return chunkWithThink.concatWith(Flux.fromIterable(tailEvents));
                                        }
                                        return chunkWithThink;
                                    } catch (Exception e) {
                                        log.error("处理流式响应块时出错", e);
                                        return Mono.empty();
                                    }
                                });

                        // 关键修复5：chunkFlux 完成后执行入库并发送 references + complete，保证前端必收 complete；defer
                        // 内异常时仍入库并发最小 complete
                        Flux<Map<String, String>> afterChunksFlux = chunkFlux
                                .thenMany(Flux.defer(() -> {
                                    List<Map<String, String>> events = new ArrayList<>();
                                    String completeReply = "";
                                    try {
                                        if (!thinkOpened.get()) {
                                            log.warn(
                                                    "[STREAM_DEBUG] 本次流式未收到 reasoning/think。请确认：1) 智能体对话默认使用「id 最小」的已启用 chat 模型（不一定是您刚编辑的 glm）；2) 该模型 API 为 GLM 推理网关且 config 未关闭 thinking；3) 已重启后端加载最新代码。sessionId={} aiModelId={}",
                                                    finalContext.getSession().getId(), finalContext.getAiModelId());
                                        }
                                        // 先定稿正文（含句末溯源解析），供 references / complete 事件与落库复用
                                        ensureThinkTagClosed(fullTextRef);
                                        completeReply = fullTextRef.get().toString().trim();
                                        completeReply = completeReply.replaceAll(",\\s*metadata=\\{[^}]*\\}", "");
                                        completeReply = removeExactDuplicateBlocks(completeReply);
                                        finalizeSentenceCitation(completeReply, finalContext);
                                        String finalContent = finalContext.getCleanContent() != null
                                                ? finalContext.getCleanContent() : completeReply;
                                        List<SentenceRef> sentenceRefs = finalContext.getSentenceRefs();
                                        int rawLen = completeReply.length();
                                        log.info("[STREAM_DEBUG] complete 累积总长度={} 前100字=[{}]", rawLen,
                                                rawLen > 100
                                                        ? completeReply.substring(0, 100).replace("\n", "↵") + "..."
                                                        : completeReply.replace("\n", "↵"));

                                        // 处理references事件（知识库 + 联网检索）
                                        List<Map<String, Object>> refsList = new ArrayList<>();
                                        if (CollUtil.isNotEmpty(finalContext.getSearchResults())) {
                                            for (KbDocumentResponse doc : finalContext.getSearchResults()) {
                                                refsList.add(kbReferenceToMap(doc));
                                            }
                                        }
                                        if (CollUtil.isNotEmpty(finalContext.getWebResults())) {
                                            for (WebSearchResult w : finalContext.getWebResults()) {
                                                Map<String, Object> m = new HashMap<>();
                                                m.put("documentId", "");
                                                m.put("documentName", w.getTitle() != null ? w.getTitle() : "");
                                                m.put("snippet", w.getSnippet() != null ? w.getSnippet() : "");
                                                m.put("url", w.getUrl() != null ? w.getUrl() : "");
                                                m.put("sourceType", "web");
                                                refsList.add(m);
                                            }
                                        }
                                        if (!refsList.isEmpty()) {
                                            try {
                                                Map<String, Object> refData = new LinkedHashMap<>();
                                                refData.put("messageId", finalContext.getMessageId());
                                                refData.put("references", refsList);
                                                if (CollUtil.isNotEmpty(sentenceRefs)) {
                                                    refData.put("sentenceRefs", sentenceRefs);
                                                }
                                                events.add(Map.of("eventType", "references", "data",
                                                        JSONUtil.toJsonStr(refData)));
                                            } catch (Exception e) {
                                                log.error("构建references事件失败", e);
                                            }
                                        }

                                        // 附件处理摘要：原始/送入字数、是否切片截断、每文件明细，持久回显前端
                                        Map<String, String> attSummaryEvent = buildAttachmentSummaryEvent(finalContext);
                                        if (attSummaryEvent != null) {
                                            events.add(attSummaryEvent);
                                        }

                                        // 上下文用量进度：本轮 prompt 占模型上下文预算百分比
                                        Map<String, String> ctxUsageEvent = buildContextUsageEvent(finalContext);
                                        if (ctxUsageEvent != null) {
                                            events.add(ctxUsageEvent);
                                        }

                                        // 处理complete事件（触发结束/超时也会走到此处，与页面中止共用入库逻辑）
                                        if (isOnlyThinkingReply(completeReply)) {
                                            log.warn("[STREAM_DEBUG] 本轮回复仅含思考链、无正文，经 error/complete(failed) 上报前端而非正常完成");
                                            events.addAll(buildStreamErrorAndCompleteEvents(finalContext.getMessageId(), EMPTY_BODY_REPLY_MSG));
                                        } else {
                                            saveStreamReplyToDbIfNeeded(fullTextRef, finalContext, streamSavedRef);

                                            Map<String, Object> metadata = Map.of(
                                                    "model", "chat",
                                                    "tokens", Math.max(0, tokenEstimator.estimate(finalContent)),
                                                    "duration", 0);
                                            Map<String, Object> completeData = Map.of(
                                                    "messageId", finalContext.getMessageId(),
                                                    "status", "completed",
                                                    "metadata", metadata,
                                                    "content", finalContent);
                                            events.add(Map.of("eventType", "complete", "data",
                                                    JSONUtil.toJsonStr(completeData)));
                                            log.info("[STREAM_DEBUG] afterChunksFlux 已构建 complete 事件，将发送给前端");
                                        }
                                    } catch (Exception e) {
                                        log.error("afterChunksFlux 构建事件失败，仍入库并发 complete", e);
                                        ensureThinkTagClosed(fullTextRef);
                                        saveStreamReplyToDbIfNeeded(fullTextRef, finalContext, streamSavedRef);
                                        completeReply = fullTextRef.get().toString().trim();
                                        completeReply = completeReply.replaceAll(",\\s*metadata=\\{[^}]*\\}", "");
                                        completeReply = removeExactDuplicateBlocks(completeReply);
                                        String finalContent = finalContext.getCleanContent() != null
                                                ? finalContext.getCleanContent() : completeReply;
                                        Map<String, Object> completeData = Map.of(
                                                "messageId", finalContext.getMessageId(),
                                                "status", "completed",
                                                "metadata", Map.of("model", "chat", "tokens", 0, "duration", 0),
                                                "content", finalContent);
                                        events.add(Map.of("eventType", "complete", "data",
                                                JSONUtil.toJsonStr(completeData)));
                                        log.info("[STREAM_DEBUG] afterChunksFlux 异常兜底已构建 complete 事件");
                                    }
                                    return Flux.fromIterable(events);
                                }));

                        // 合并所有事件流（不用 onBackpressureDrop，避免丢弃 chunk/complete）
                        return postRetrievalFlux
                                .concatWith(chunkFlux)
                                .concatWith(afterChunksFlux);
                    } catch (Exception e) {
                        log.error("流式聊天处理失败", e);
                        String errMsg = e.getMessage() != null ? e.getMessage() : "未知错误";
                        return Flux.fromIterable(buildStreamErrorAndCompleteEvents(context.getMessageId(), errMsg));
                    }
                })
                .onErrorResume(e -> {
                    log.error("流式响应出错", e);
                    String errMsg = e.getMessage() != null ? e.getMessage() : "未知错误";
                    return Flux.fromIterable(buildStreamErrorAndCompleteEvents(null, errMsg));
                })
                .doOnNext(ev -> cachedEvents.add(ev))
                .replay()
                .refCount(1) // 必须 refCount：前端断开时 dispose 会 cancel 到 source，chunkFlux 被 cancel，doOnCancel
                             // 入库；autoConnect 不传播 cancel 导致中断不入库
                .doOnComplete(() -> {
                    // 流完成后缓存事件列表，供 10 秒内第二次请求重放（不重新调大模型）；用 List 副本避免并发修改
                    if (!generalAgent && !cachedEvents.isEmpty()) {
                        Flux<Map<String, String>> replayFlux = Flux.fromIterable(new ArrayList<>(cachedEvents));
                        STREAM_CACHE.put(cacheKey, new StreamCacheEntry(replayFlux, System.currentTimeMillis()));
                        log.info("[STREAM_DEBUG] 流完成，已缓存事件数={} 供 10 秒内重复请求重放 key={}", cachedEvents.size(), cacheKey);
                    }
                })
                .doFinally(s -> {
                    if (!generalAgent) {
                        STREAM_LOCKS.remove(cacheKey);
                    }
                    // 不再在此移除 STREAM_CACHE，由 isExpired() 在下次检查时清理，使 10 秒内第二次请求能命中缓存并正确重放
                }));

        if (!generalAgent) {
            synchronized (lock) {
                StreamCacheEntry entry = new StreamCacheEntry(flux);
                StreamCacheEntry prev = STREAM_CACHE.putIfAbsent(cacheKey, entry);
                if (prev != null) {
                    log.warn("[STREAM_DEBUG] 并发同 key 已由其他线程创建流，复用 key={}", cacheKey);
                    return prev.flux;
                }
            }
        }
        return flux;
    }

    private static Map<String, String> stageEventToSseMap(StageEvent se) {
        JSONObject d = JSONUtil.createObj().set("step", se.getStep());
        if (se.getLabel() != null) {
            d.set("label", se.getLabel());
        }
        if (se.getData() != null && !se.getData().isEmpty()) {
            d.putAll(se.getData());
        }
        return Map.of("eventType", "stage", "data", d.toString());
    }

    /**
     * 检索收尾阶段经 progressSink 推出（与 kb_* / doc_summary_expand 同通道），避免 postRetrievalFlux 同毫秒批量下发。
     */
    private static void emitPostRetrievalProgressStages(
            Sinks.Many<StageEvent> progressSink,
            List<KbDocumentResponse> searchResults,
            List<WebSearchResult> webResults,
            boolean usedWebSearch,
            com.wanji.know.chat.retrieval.RetrievalStageStats rStats,
            java.util.List<com.wanji.know.chat.template.TemplateFieldHit> templateFieldHits) {
        int kbHit = CollUtil.size(searchResults);
        int webHit = CollUtil.size(webResults);
        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("kbCount", kbHit);
        data.put("webCount", webHit);
        if (rStats != null) {
            if (rStats.isShortCircuited()) {
                data.put("shortCircuited", true);
            } else {
                data.put("esHits", rStats.getEsHits());
                if (rStats.isRerankUsed()) {
                    data.put("rerankKept", rStats.getRerankKept());
                    data.put("rerankIn", rStats.getRerankIn());
                }
            }
        }
        if (templateFieldHits != null && !templateFieldHits.isEmpty()) {
            cn.hutool.json.JSONArray arr = new cn.hutool.json.JSONArray();
            for (com.wanji.know.chat.template.TemplateFieldHit h : templateFieldHits) {
                cn.hutool.json.JSONObject o = new cn.hutool.json.JSONObject();
                o.set("label", h.getLabel());
                o.set("hit", h.isHit());
                o.set("sourceDocTitle", h.getSourceDocTitle());
                arr.add(o);
            }
            data.put("templateFields", arr);
        }
        String label = usedWebSearch
                ? String.format("已检索 知识库 %d 条文档、网络 %d 条资源", kbHit, webHit)
                : String.format("已检索 知识库 %d 条文档", kbHit);
        StageProgressEmitter.emitNext(progressSink, StageEvent.of("retrieval_done", label, data));
        StageProgressEmitter.emitNext(progressSink, StageEvent.of("generating", "大模型回答中"));
    }

    /**
     * 构建 attachment_summary SSE 事件：回显附件原始/送入字数、是否切片截断、每文件明细、整个 prompt 字数。
     * 无附件时返回 null（不下发）。
     */
    private static Map<String, String> buildAttachmentSummaryEvent(StreamChatContextWithMetadata context) {
        com.wanji.know.chat.AttachmentProcessingSummary s = context.getAttachmentSummary();
        if (s == null) {
            return null;
        }
        try {
            JSONObject d = JSONUtil.createObj()
                    .set("messageId", context.getMessageId())
                    .set("count", s.getCount())
                    .set("originalTotalChars", s.getOriginalTotalChars())
                    .set("effectiveTotalChars", s.getEffectiveTotalChars())
                    .set("promptChars", s.getPromptChars())
                    .set("snipped", s.isSnipped())
                    .set("truncated", s.isTruncated());
            if (s.getFiles() != null && !s.getFiles().isEmpty()) {
                JSONArray arr = new JSONArray();
                for (com.wanji.know.chat.AttachmentProcessingSummary.FileStat f : s.getFiles()) {
                    arr.add(new JSONObject()
                            .set("name", f.getName() != null ? f.getName() : "")
                            .set("originalChars", f.getOriginalChars())
                            .set("effectiveChars", f.getEffectiveChars())
                            .set("snipped", f.isSnipped()));
                }
                d.set("files", arr);
            }
            return Map.of("eventType", "attachment_summary", "data", d.toString());
        } catch (Exception e) {
            log.error("构建attachment_summary事件失败", e);
            return null;
        }
    }

    /**
     * 构建 references + complete 事件列表（用于 finish reason 时立即发给前端，避免依赖 afterChunksFlux）
     */
    private List<Map<String, String>> buildCompleteEvents(AtomicReference<StringBuilder> fullTextRef,
            StreamChatContextWithMetadata context, AtomicBoolean streamSavedRef, String modelName) {
        List<Map<String, String>> events = new ArrayList<>();
        try {
            // 先定稿正文（含句末溯源解析），供 references / complete 事件与落库复用
            ensureThinkTagClosed(fullTextRef);
            String completeReply = fullTextRef.get().toString().trim();
            completeReply = completeReply.replaceAll(",\\s*metadata=\\{[^}]*\\}", "");
            completeReply = removeExactDuplicateBlocks(completeReply);
            finalizeSentenceCitation(completeReply, context);
            String finalContent = context.getCleanContent() != null ? context.getCleanContent() : completeReply;
            List<SentenceRef> sentenceRefs = context.getSentenceRefs();

            List<Map<String, Object>> refs = new ArrayList<>();
            if (CollUtil.isNotEmpty(context.getSearchResults())) {
                for (KbDocumentResponse doc : context.getSearchResults()) {
                    refs.add(kbReferenceToMap(doc));
                }
            }
            if (CollUtil.isNotEmpty(context.getWebResults())) {
                for (WebSearchResult w : context.getWebResults()) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("documentId", "");
                    m.put("documentName", w.getTitle() != null ? w.getTitle() : "");
                    m.put("snippet", w.getSnippet() != null ? w.getSnippet() : "");
                    m.put("url", w.getUrl() != null ? w.getUrl() : "");
                    m.put("sourceType", "web");
                    refs.add(m);
                }
            }
            if (!refs.isEmpty()) {
                try {
                    Map<String, Object> refData = new LinkedHashMap<>();
                    refData.put("messageId", context.getMessageId());
                    refData.put("references", refs);
                    if (CollUtil.isNotEmpty(sentenceRefs)) {
                        refData.put("sentenceRefs", sentenceRefs);
                    }
                    events.add(Map.of("eventType", "references", "data", JSONUtil.toJsonStr(refData)));
                } catch (Exception e) {
                    log.error("构建references事件失败", e);
                }
            }
            // 附件处理摘要：finish reason 提前 emit 路径也带上，避免与 afterChunksFlux 双发时丢摘要
            Map<String, String> attSummaryEvent = buildAttachmentSummaryEvent(context);
            if (attSummaryEvent != null) {
                events.add(attSummaryEvent);
            }
            // 上下文用量进度：本轮 prompt 占模型上下文预算百分比
            Map<String, String> ctxUsageEvent = buildContextUsageEvent(context);
            if (ctxUsageEvent != null) {
                events.add(ctxUsageEvent);
            }
            if (isOnlyThinkingReply(completeReply)) {
                log.warn("[STREAM_DEBUG] 本轮回复仅含思考链、无正文，经 error/complete(failed) 上报前端而非正常完成");
                events.addAll(buildStreamErrorAndCompleteEvents(context.getMessageId(), EMPTY_BODY_REPLY_MSG));
                return events;
            }
            saveStreamReplyToDbIfNeeded(fullTextRef, context, streamSavedRef);
            Map<String, Object> metadata = Map.of(
                    "model", modelName,
                    "tokens", Math.max(0, tokenEstimator.estimate(finalContent)),
                    "duration", 0);
            Map<String, Object> completeData = Map.of(
                    "messageId", context.getMessageId(),
                    "status", "completed",
                    "metadata", metadata,
                    "content", finalContent);
            events.add(Map.of("eventType", "complete", "data", JSONUtil.toJsonStr(completeData)));
            log.info("[STREAM_DEBUG] buildCompleteEvents 已构建 complete 事件，将发送给前端");
        } catch (Exception e) {
            log.error("buildCompleteEvents 失败，仍入库并发 complete", e);
            ensureThinkTagClosed(fullTextRef);
            saveStreamReplyToDbIfNeeded(fullTextRef, context, streamSavedRef);
            String completeReply = fullTextRef.get().toString().trim();
            completeReply = completeReply.replaceAll(",\\s*metadata=\\{[^}]*\\}", "");
            completeReply = removeExactDuplicateBlocks(completeReply);
            String finalContent = context.getCleanContent() != null ? context.getCleanContent() : completeReply;
            events.add(Map.of("eventType", "complete", "data",
                    JSONUtil.toJsonStr(Map.of(
                            "messageId", context.getMessageId(),
                            "status", "completed",
                            "metadata", Map.of("model", modelName, "tokens", 0, "duration", 0),
                            "content", finalContent))));
        }
        return events;
    }

    /**
     * 缓存命中时准备上下文：保存用户消息、获取 session 和 searchResults（用于后续 complete 事件入库）
     */
    private StreamChatContextWithMetadata prepareStreamContextForCacheHit(ChatRequest request) {
        final long pipelineStartNanos = System.nanoTime();
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, request.getUniqueKey()));
        if (CollUtil.isEmpty(agents)) {
            throw new RuntimeException("智能体不存在！");
        }
        AiAgent agent = agents.get(0);

        // 通用智能体禁止走缓存命中路径，避免旧答案 + 新引用或跨用户重放
        if (AgentType.GENERAL.equals(agent.getAgentType())) {
            throw new ServiceException("通用智能体不允许使用流缓存", HttpStatus.FORBIDDEN);
        }

        AiChatSession session;
        if (request.getSessionId() != null) {
            session = getById(request.getSessionId());
            if (session == null
                    || (session.getDeleted() != null && session.getDeleted() > 0)
                    || !session.getAgentId().equals(agent.getId())) {
                throw new RuntimeException("会话不存在或不属于该智能体！");
            }
        } else {
            String title = StrUtil.isNotBlank(request.getTitle())
                    ? request.getTitle()
                    : request.getMessage().substring(0, Math.min(50, request.getMessage().length()));
            String userKey = StrUtil.isNotBlank(request.getExternalUserKey()) ? request.getExternalUserKey()
                    : "default";
            session = createSession(agent.getId(), title, userKey);
        }

        insertUserMessageAndBindAttachments(session, request);

        ChatPipelineResult pipeline = chatTurnPipelineService.execute(
                agent, session.getId(), request, null, null, null);
        List<KbDocumentResponse> searchResults = pipeline.getSearchResults();
        List<WebSearchResult> webResults = pipeline.getWebResults();

        boolean usedWebSearch = Boolean.TRUE.equals(request.getEnableWebSearch());
        StreamChatContextWithMetadata context = new StreamChatContextWithMetadata(agent, session, Collections.emptyList(), searchResults, webResults,
                usedWebSearch, "msg_" + System.currentTimeMillis() + "_" + session.getId(), null,
                request.getAiModelId(), pipelineStartNanos);
        context.setRequestSource(resolveRequestSource(request));
        context.setUniqueDocuments(pipeline.getUniqueDocuments());
        return context;
    }

    /**
     * 从 complete 事件的 data JSON 解析 content 并入库 AI 回复（用于缓存命中时的第二次请求）
     */
    private void saveAiReplyFromCompleteEvent(StreamChatContextWithMetadata context, String completeEventData) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> data = JSONUtil.toBean(completeEventData, Map.class);
            Object contentObj = data.get("content");
            String content = contentObj != null ? contentObj.toString().trim() : "";
            if (content.isEmpty()) {
                return;
            }
            content = content.replaceAll(",\\s*metadata=\\{[^}]*\\}", "");
            content = removeExactDuplicateBlocks(content);
            if (content.isEmpty()) {
                return;
            }
            AiChatMessage aiMessage = new AiChatMessage();
            aiMessage.setSessionId(context.getSession().getId());
            aiMessage.setRole("assistant");
            aiMessage.setContent(content);
            aiMessage.setRequestSource(context.getRequestSource());
            aiMessage.setMessageOrder(getNextMessageOrder(context.getSession().getId()));
            if (CollUtil.isNotEmpty(context.getSearchResults())) {
                String documentIds = context.getSearchResults().stream()
                        .map(doc -> String.valueOf(doc.getDocumentId()))
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(","));
                aiMessage.setDocumentIds(documentIds);
            }
            aiMessage.setReferencesJson(buildReferencesJsonFromContext(context));
            aiMessage.setAttachmentSummaryJson(buildAttachmentSummaryJson(context));
            aiMessage.setContextUsageJson(buildContextUsageJson(context));
            aiMessage.setUsedWebSearch(context.isUsedWebSearch() ? 1 : 0);
            aiMessage.setCreateTime(DateUtils.getNowDate());
            fillModelSnapshot(aiMessage, context.isUsedWebSearch(), context.getAiModelId());
            aiChatMessageMapper.insert(aiMessage);
            log.info("[STREAM_DEBUG] 缓存命中-已入库 AI 回复 sessionId={} 长度={} usedWebSearch={}",
                    context.getSession().getId(), content.length(), context.isUsedWebSearch());
        } catch (Exception e) {
            log.error("缓存命中-解析 complete 事件入库失败", e);
        }
    }

    /**
     * 句末溯源定稿：若该智能体开启句末溯源且本轮命中知识库，解析 [N] 得到干净正文 + sentenceRefs，
     * 写入 context 供 references 事件与落库复用；不适用或无标注时 cleanContent 保持 null（沿用原正文）、
     * sentenceRefs 为空，前端按现状渲染，零回归。
     */
    private void finalizeSentenceCitation(String completeReply, StreamChatContextWithMetadata context) {
        if (context.isSentenceCiteComputed()) {
            return;
        }
        context.markSentenceCiteComputed();
        if (!Boolean.TRUE.equals(context.getAgent().getSentenceCiteEnabled())) {
            return;
        }
        if (CollUtil.isEmpty(context.getSearchResults())) {
            return;
        }
        if (StrUtil.isBlank(completeReply)) {
            return;
        }
        List<KbDocumentResponse> uniqueDocs = CollUtil.isNotEmpty(context.getUniqueDocuments())
                ? context.getUniqueDocuments() : context.getSearchResults();
        try {
            CitationResult citation = sentenceCitationParser.parse(completeReply, uniqueDocs);
            context.setCleanContent(citation.getCleanContent());
            context.setSentenceRefs(citation.getSentenceRefs());
            context.setSentenceRefsJson(CollUtil.isNotEmpty(citation.getSentenceRefs())
                    ? JSONUtil.toJsonStr(citation.getSentenceRefs()) : null);
        } catch (Exception e) {
            log.warn("句末溯源解析失败，降级为原正文: {}", e.getMessage());
        }
    }

    /**
     * 将当前已累积的流式回复入库（正常结束、超时结束、页面中止均会调用）；通过 savedRef 保证只入库一次。
     */
    private void saveStreamReplyToDbIfNeeded(AtomicReference<StringBuilder> fullTextRef,
            StreamChatContextWithMetadata context,
            AtomicBoolean savedRef) {
        if (!savedRef.compareAndSet(false, true)) {
            return;
        }
        String completeReply = fullTextRef.get().toString().trim();
        completeReply = completeReply.replaceAll(",\\s*metadata=\\{[^}]*\\}", "");
        completeReply = removeExactDuplicateBlocks(completeReply);
        if (completeReply.isEmpty()) {
            return;
        }
        if (isOnlyThinkingReply(completeReply)) {
            log.warn("[STREAM_DEBUG] 本轮回复仅含思考链、无正文，不作为正常回答入库: len={}", completeReply.length());
            return;
        }
        // 句末溯源：解析 [N] 得到干净正文 + sentenceRefs（不适用/无标注时 finalContent=completeReply、sentenceRefs 为空）
        finalizeSentenceCitation(completeReply, context);
        String finalContent = context.getCleanContent() != null ? context.getCleanContent() : completeReply;
        String sentenceRefsJson = context.getSentenceRefsJson();
        try {
            String documentIds = CollUtil.isNotEmpty(context.getSearchResults())
                    ? context.getSearchResults().stream()
                            .map(doc -> String.valueOf(doc.getDocumentId()))
                            .filter(Objects::nonNull)
                            .collect(Collectors.joining(","))
                    : null;
            Long regenId = context.getRegenerateMessageId();
            int usedWebSearchVal = context.isUsedWebSearch() ? 1 : 0;
            String referencesJson = buildReferencesJsonFromContext(context);
            String attachmentSummaryJson = buildAttachmentSummaryJson(context);
            String contextUsageJson = buildContextUsageJson(context);
            String chatSnap = snapshotChatModelLabel(context.getAiModelId());
            String webSnap = usedWebSearchVal == 1 ? snapshotWebSearchEngineLabel() : null;
            if (regenId != null) {
                aiChatMessageMapper.updateContentAndDocumentIdsAndUsedWebSearchById(regenId, finalContent, documentIds,
                        referencesJson, usedWebSearchVal, chatSnap, webSnap, attachmentSummaryJson, contextUsageJson,
                        sentenceRefsJson);
                // versions 仅存历史版本，不包含当前 content；regenerateMessage 已将旧 content 落版，此处只更新主表，不重复插入
                log.info("[STREAM_DEBUG] 已更新 regenerate messageId={} content refs={}（流结束/取消）",
                        regenId, referencesJson != null ? "有" : "无");
            } else {
                AiChatSession ctxSession = context.getSession();
                AiChatMessage aiMessage = new AiChatMessage();
                aiMessage.setSessionId(ctxSession.getId());
                aiMessage.setRole("assistant");
                aiMessage.setContent(finalContent);
                aiMessage.setRequestSource(context.getRequestSource());
                aiMessage.setMessageOrder(getNextMessageOrder(ctxSession.getId()));
                aiMessage.setDocumentIds(documentIds);
                aiMessage.setReferencesJson(referencesJson);
                aiMessage.setAttachmentSummaryJson(attachmentSummaryJson);
                aiMessage.setContextUsageJson(contextUsageJson);
                aiMessage.setSentenceRefsJson(sentenceRefsJson);
                aiMessage.setUsedWebSearch(usedWebSearchVal);
                aiMessage.setCreateTime(DateUtils.getNowDate());
                fillModelSnapshot(aiMessage, usedWebSearchVal == 1, context.getAiModelId());
                aiChatMessageMapper.insert(aiMessage);
                context.setDbMessageId(aiMessage.getId());
                // versions 仅存历史版本，首次回答的 content 存主表即可，不重复插入 version
                log.info("[STREAM_DEBUG] 已入库 最终长度={} messageId={} refs={}（流结束/取消）",
                        finalContent.length(), aiMessage.getId(), referencesJson != null ? "有" : "无");
            }
        } catch (Exception e) {
            log.error("保存AI回复到数据库失败", e);
        }
    }

    // 新增：更彻底的重复块移除方法（仅去除「连续重复」段落）
    private String removeExactDuplicateBlocks(String content) {
        if (content.length() < 100) {
            return content;
        }

        // 将内容按段落分割
        String[] paragraphs = content.split("\\n{2,}");
        List<String> uniqueParagraphs = new ArrayList<>();

        for (String para : paragraphs) {
            String trimmedPara = para.trim();
            // 只去掉「紧邻且完全相同」的段落（多为流式拼接/网关回显造成的重复块），
            // 保留被其它内容隔开的合法复述（如结尾总结复述正文某点），避免把回答尾部误删成「半截」。
            if (!uniqueParagraphs.isEmpty() && trimmedPara.length() > 50) {
                String prev = uniqueParagraphs.get(uniqueParagraphs.size() - 1).trim();
                if (trimmedPara.equals(prev)) {
                    continue;
                }
            }
            uniqueParagraphs.add(para);
        }

        return String.join("\n\n", uniqueParagraphs);
    }

    /** 仅返回思考链（无正文）时上报前端的文案。 */
    private static final String EMPTY_BODY_REPLY_MSG = "模型本轮未给出有效回答（仅返回思考链），请重试或换个问法。";

    /** 判断本轮回复是否「只有思考、没有正文」：剥掉 <thinking>...</thinking> 后正文为空。 */
    private static boolean isOnlyThinkingReply(String content) {
        if (content == null) {
            return false;
        }
        String body = stripThinking(content);
        return body.trim().isEmpty();
    }

    /** 剥掉 <thinking>...</thinking> 思考标注（兼容流被切断的未闭合 <thinking>），返回正文。 */
    private static String stripThinking(String content) {
        if (content == null) {
            return "";
        }
        String s = content.replaceAll("(?s)<thinking>.*?</thinking>", "");
        int idx = s.indexOf("<thinking>");
        if (idx >= 0) {
            s = s.substring(0, idx);
        }
        return s;
    }

    /**
     * 最终生产稳定版：Markdown → 飞书卡片 lark_md 格式化
     * 已修复：Java 正则转义、行锚点、断行过度、字符组错误、空行爆炸
     */
    private String normalizeMarkdownReplyLayout(String text) {
        if (StrUtil.isBlank(text)) {
            return text;
        }

        String s = text;
        final String MULTILINE = "(?m)";

        // ==========================================
        // 1. 标题格式统一：###标题 → ### 标题
        // ==========================================
        s = s.replaceAll(MULTILINE + "^(#{1,3})([^\\s#])", "$1 $2");

        // ==========================================
        // 2.【安全版】仅在 标题行末尾 强制断行，避免全局乱断
        // ==========================================
        s = s.replaceAll(MULTILINE + "^(#{1,3}\\s+.+?)\\s*(?=(?:现象|原因|处理|排查)[:：])", "$1\n");

        // ==========================================
        // 3.【修复Java转义 + 行锚点】标题仅在 无空行时补一行，不爆炸
        // ==========================================
        s = s.replaceAll(MULTILINE + "^(?<!\\n)(#{1,3} .+)$", "\n$1");

        // ==========================================
        // 4. 移除标题 # 符号
        // ==========================================
        s = s.replaceAll(MULTILINE + "^#{1,3} ", "");

        // ==========================================
        // 5. 列表安全转换
        // ==========================================
        s = s.replaceAll(MULTILINE + "^[-*+]\\s+", "• ");
        s = s.replaceAll(MULTILINE + "^\\d+\\.\\s+", "• ");

        // ==========================================
        // 6. 清理飞书不支持的块元素
        // ==========================================
        s = s.replaceAll(MULTILINE + "^>\\s+", "");
        s = s.replaceAll(MULTILINE + "^---\\s*$", "");
        s = s.replaceAll("```mermaid[\\s\\S]*?```", "");
        s = s.replaceAll("```[\\s\\S]*?```", "");
        s = s.replaceAll(MULTILINE + "^\\|.*?\\|\\s*$", "");

        // ==========================================
        // 7.【修复】字符组 → 正确分组：(现象|原因|处理|排查)
        // ==========================================
        s = s.replaceAll("\\*(现象|原因|处理|排查)[:：]", "**$1**：");

        // ==========================================
        // 8. 安全加粗：*文本* → **文本**
        // ==========================================
        s = s.replaceAll("(?<!\\*)\\*([^\\n*]{2,})\\*(?!\\*)", "**$1**");
        s = s.replaceAll("\\*{3}([^\\n*]+)\\*{3}", "**$1**");

        // ==========================================
        // 9. 空行统一压缩，防止爆炸
        // ==========================================
        s = s.replaceAll("\\n{3,}", "\n\n");

        return s.trim();
    }

    private static java.util.Map<String, String> buildStreamErrorEvent(String message) {
        java.util.Map<String, Object> errorData = java.util.Map.of("code", "STREAM_ERROR", "message", message);
        return java.util.Map.of("eventType", "error", "data", cn.hutool.json.JSONUtil.toJsonStr(errorData));
    }

    private static java.util.List<java.util.Map<String, String>> buildStreamErrorAndCompleteEvents(String messageId,
            String message) {
        java.util.List<java.util.Map<String, String>> events = new java.util.ArrayList<>();
        events.add(buildStreamErrorEvent(message));
        java.util.Map<String, Object> completeData = new java.util.LinkedHashMap<>();
        if (messageId != null) {
            completeData.put("messageId", messageId);
        }
        completeData.put("status", "failed");
        completeData.put("metadata", java.util.Map.of("model", "chat", "tokens", 0, "duration", 0));
        completeData.put("content", "");
        completeData.put("errorMessage", message);
        events.add(java.util.Map.of("eventType", "complete", "data", cn.hutool.json.JSONUtil.toJsonStr(completeData)));
        return events;
    }

    /** 从流式 chunk metadata 提取思考增量（兼容累积/增量两种 SSE 形态）。 */
    private static String extractStreamReasoningDelta(java.util.Map<String, Object> md,
            java.util.concurrent.atomic.AtomicReference<String> lastReasoningFull) {
        String raw = extractStreamReasoningRaw(md);
        if (raw == null) {
            return null;
        }
        if (lastReasoningFull == null) {
            return raw;
        }
        String prev = lastReasoningFull.get();
        if (!prev.isEmpty() && raw.length() >= prev.length() && raw.startsWith(prev)) {
            String delta = raw.substring(prev.length());
            lastReasoningFull.set(raw);
            return delta.isEmpty() ? null : delta;
        }
        if (!prev.isEmpty() && raw.equals(prev)) {
            return null;
        }
        if (!prev.isEmpty() && prev.endsWith(raw)) {
            return null;
        }
        lastReasoningFull.updateAndGet(p -> p + raw);
        return raw;
    }

    private static String extractStreamReasoningFromAssistant(AssistantMessage assistantMessage,
            java.util.concurrent.atomic.AtomicReference<String> lastReasoningFull) {
        if (assistantMessage == null) {
            return null;
        }
        String fromMd = extractStreamReasoningDelta(assistantMessage.getMetadata(), lastReasoningFull);
        if (fromMd != null) {
            return fromMd;
        }
        return extractStreamReasoningFromToString(assistantMessage.toString(), lastReasoningFull);
    }

    private static String extractStreamReasoningFromToString(String toString,
            java.util.concurrent.atomic.AtomicReference<String> lastReasoningFull) {
        if (toString == null || !toString.contains("reasoningContent")) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("reasoningContent=([^,\\}\\]]*)")
                .matcher(toString);
        if (!m.find()) {
            return null;
        }
        String raw = m.group(1).trim();
        if (raw.isEmpty() || "null".equals(raw)) {
            return null;
        }
        return extractStreamReasoningDelta(java.util.Map.of("reasoningContent", raw), lastReasoningFull);
    }

    private static String extractStreamReasoningRaw(java.util.Map<String, Object> md) {
        if (md == null || md.isEmpty()) {
            return null;
        }
        Object rc = md.get("reasoningContent");
        if (rc == null) {
            rc = md.get("reasoning_content");
        }
        if (rc == null) {
            rc = md.get("reasoning");
        }
        if (rc == null) {
            rc = md.get("reasoning_text");
        }
        if (rc == null) {
            for (java.util.Map.Entry<String, Object> e : md.entrySet()) {
                if (e.getKey() != null && e.getKey().toLowerCase(java.util.Locale.ROOT).contains("reasoning")) {
                    rc = e.getValue();
                    break;
                }
            }
        }
        if (rc == null) {
            return null;
        }
        String rcStr = rc.toString();
        if (rcStr.isEmpty() || "null".equals(rcStr)) {
            return null;
        }
        return rcStr;
    }

    /** 流结束若仅有思考开标签、无正文闭合，补 </think> 便于前端解析与入库一致。 */
    private static void ensureThinkTagClosed(java.util.concurrent.atomic.AtomicReference<StringBuilder> fullTextRef) {
        if (fullTextRef == null) {
            return;
        }
        String s = fullTextRef.get().toString();
        if (s.contains("<think>") && !s.contains("</think>")) {
            StringBuilder sb = fullTextRef.get();
            StringBuilder patched = new StringBuilder(sb).append("</think>");
            while (!fullTextRef.compareAndSet(sb, patched)) {
                sb = fullTextRef.get();
                patched = new StringBuilder(sb).append("</think>");
            }
        }
    }

    private String escapeJson(String text) {
        if (text == null)
            return "";
        return text.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /**
     * 流式聊天上下文（带元数据）
     */
    private static class StreamChatContextWithMetadata {
        private final AiAgent agent;
        private final AiChatSession session;
        private final List<Message> messages;
        private final List<KbDocumentResponse> searchResults;
        private final List<WebSearchResult> webResults;
        private final boolean usedWebSearch;
        private String messageId;
        private Long dbMessageId;
        /** 本轮实际入口：platform/api，用于消息逐轮审计 */
        private String requestSource;
        private final Long regenerateMessageId;
        private final Long aiModelId;
        private final long pipelineStartNanos;
        private final com.wanji.know.chat.retrieval.RetrievalStageStats retrievalStats;
        private final reactor.core.publisher.Sinks.Many<com.wanji.know.chat.retrieval.StageEvent> progressSink;
        /** 模板填充场景的字段命中结果（非 final：构造后由 Pipeline 结果注入），供 retrieval_done 回传前端。 */
        private java.util.List<com.wanji.know.chat.template.TemplateFieldHit> templateFieldHits;
        /** 附件处理摘要（构造后由 Pipeline 结果注入），供 attachment_summary 回显前端。 */
        private com.wanji.know.chat.AttachmentProcessingSummary attachmentSummary;
        /** 检索去重后文档列表（= prompt 中【文档N】的同一份），供句末溯源 [N] 映射。 */
        private List<KbDocumentResponse> uniqueDocuments;
        /** 句末溯源计算结果（答案定稿后由外层填充）。 */
        private List<SentenceRef> sentenceRefs;
        private String sentenceRefsJson;
        private String cleanContent;
        private boolean sentenceCiteComputed;

        StreamChatContextWithMetadata(AiAgent agent, AiChatSession session, List<Message> messages,
                List<KbDocumentResponse> searchResults, List<WebSearchResult> webResults, boolean usedWebSearch,
                String messageId, Long regenerateMessageId, Long aiModelId, long pipelineStartNanos) {
            this(agent, session, messages, searchResults, webResults, usedWebSearch, messageId, regenerateMessageId,
                    aiModelId, pipelineStartNanos, null, null);
        }

        StreamChatContextWithMetadata(AiAgent agent, AiChatSession session, List<Message> messages,
                List<KbDocumentResponse> searchResults, List<WebSearchResult> webResults, boolean usedWebSearch,
                String messageId, Long regenerateMessageId, Long aiModelId, long pipelineStartNanos,
                com.wanji.know.chat.retrieval.RetrievalStageStats retrievalStats) {
            this(agent, session, messages, searchResults, webResults, usedWebSearch, messageId, regenerateMessageId,
                    aiModelId, pipelineStartNanos, retrievalStats, null);
        }

        StreamChatContextWithMetadata(AiAgent agent, AiChatSession session, List<Message> messages,
                List<KbDocumentResponse> searchResults, List<WebSearchResult> webResults, boolean usedWebSearch,
                String messageId, Long regenerateMessageId, Long aiModelId, long pipelineStartNanos,
                com.wanji.know.chat.retrieval.RetrievalStageStats retrievalStats,
                reactor.core.publisher.Sinks.Many<com.wanji.know.chat.retrieval.StageEvent> progressSink) {
            this.agent = agent;
            this.session = session;
            this.messages = messages;
            this.searchResults = searchResults != null ? searchResults : List.of();
            this.webResults = webResults != null ? webResults : List.of();
            this.usedWebSearch = usedWebSearch;
            this.messageId = messageId;
            this.regenerateMessageId = regenerateMessageId;
            this.aiModelId = aiModelId;
            this.pipelineStartNanos = pipelineStartNanos;
            this.retrievalStats = retrievalStats;
            this.progressSink = progressSink;
        }

        AiAgent getAgent() {
            return agent;
        }

        AiChatSession getSession() {
            return session;
        }

        List<Message> getMessages() {
            return messages;
        }

        List<KbDocumentResponse> getSearchResults() {
            return searchResults;
        }

        List<WebSearchResult> getWebResults() {
            return webResults;
        }

        boolean isUsedWebSearch() {
            return usedWebSearch;
        }

        String getMessageId() {
            if (dbMessageId != null) {
                return String.valueOf(dbMessageId);
            }
            return messageId;
        }

        void setDbMessageId(Long dbMessageId) {
            this.dbMessageId = dbMessageId;
        }

        String getRequestSource() {
            return requestSource;
        }

        void setRequestSource(String requestSource) {
            this.requestSource = requestSource;
        }

        Long getRegenerateMessageId() {
            return regenerateMessageId;
        }

        Long getAiModelId() {
            return aiModelId;
        }

        long getPipelineStartNanos() {
            return pipelineStartNanos;
        }

        com.wanji.know.chat.retrieval.RetrievalStageStats getRetrievalStats() {
            return retrievalStats;
        }

        reactor.core.publisher.Sinks.Many<com.wanji.know.chat.retrieval.StageEvent> getProgressSink() {
            return progressSink;
        }

        void setTemplateFieldHits(java.util.List<com.wanji.know.chat.template.TemplateFieldHit> hits) {
            this.templateFieldHits = hits;
        }

        java.util.List<com.wanji.know.chat.template.TemplateFieldHit> getTemplateFieldHits() {
            return templateFieldHits;
        }

        void setAttachmentSummary(com.wanji.know.chat.AttachmentProcessingSummary summary) {
            this.attachmentSummary = summary;
        }

        com.wanji.know.chat.AttachmentProcessingSummary getAttachmentSummary() {
            return attachmentSummary;
        }

        void setUniqueDocuments(List<KbDocumentResponse> uniqueDocuments) {
            this.uniqueDocuments = uniqueDocuments;
        }

        List<KbDocumentResponse> getUniqueDocuments() {
            return uniqueDocuments;
        }

        List<SentenceRef> getSentenceRefs() {
            return sentenceRefs;
        }

        String getSentenceRefsJson() {
            return sentenceRefsJson;
        }

        String getCleanContent() {
            return cleanContent;
        }

        boolean isSentenceCiteComputed() {
            return sentenceCiteComputed;
        }

        void markSentenceCiteComputed() {
            this.sentenceCiteComputed = true;
        }

        void setSentenceRefs(List<SentenceRef> sentenceRefs) {
            this.sentenceRefs = sentenceRefs;
        }

        void setSentenceRefsJson(String sentenceRefsJson) {
            this.sentenceRefsJson = sentenceRefsJson;
        }

        void setCleanContent(String cleanContent) {
            this.cleanContent = cleanContent;
        }
    }

    @Override
    public List<AiChatMessage> getMessages(Long sessionId) {
        return enrichMessages(aiChatMessageMapper.selectMessagesBySessionId(sessionId));
    }

    @Override
    public com.wanji.know.dto.response.MessagePageResponse getMessagesPage(Long sessionId, Long beforeMessageOrder,
            Integer pageSize) {
        int limit = (pageSize == null || pageSize <= 0) ? 10 : pageSize;
        // 多查 1 条用于判断是否还有更早消息
        List<AiChatMessage> page = aiChatMessageMapper.selectMessagesBySessionIdPage(sessionId, beforeMessageOrder,
                limit + 1);
        boolean hasMore = page != null && page.size() > limit;
        if (hasMore) {
            // 多查的第 1 条是最早的（升序），截掉
            page = new ArrayList<>(page.subList(1, page.size()));
        }
        List<AiChatMessage> enriched = enrichMessages(page);
        return new com.wanji.know.dto.response.MessagePageResponse(enriched, hasMore);
    }

    /** 为当前页消息组装版本/反馈/文档引用，供全量与分页入口共用。 */
    private List<AiChatMessage> enrichMessages(List<AiChatMessage> messages) {
        if (CollUtil.isEmpty(messages)) {
            return messages;
        }

        List<Long> assistantMessageIds = messages.stream()
                .filter(m -> "assistant".equals(m.getRole()))
                .map(AiChatMessage::getId)
                .collect(Collectors.toList());

        List<Long> allMessageIds = messages.stream().map(AiChatMessage::getId).collect(Collectors.toList());

        // 批量查询 ai_chat_message_version（一次 IN，消除逐条 N+1），按 message_id 分组
        Map<Long, List<AiChatMessageVersion>> versionMap = new HashMap<>();
        if (!assistantMessageIds.isEmpty()) {
            List<AiChatMessageVersion> allVers = aiChatMessageVersionMapper.selectByMessageIds(assistantMessageIds);
            for (AiChatMessageVersion v : allVers) {
                versionMap.computeIfAbsent(v.getMessageId(), k -> new ArrayList<>()).add(v);
            }
            for (List<AiChatMessageVersion> vers : versionMap.values()) {
                vers.sort(Comparator.comparing(AiChatMessageVersion::getVersionOrder,
                        Comparator.nullsLast(Comparator.naturalOrder())));
            }
        }

        // 批量查询反馈（含 version_order）
        List<AiChatFeedback> feedbacks = aiChatFeedbackMapper.selectList(
                new LambdaQueryWrapper<AiChatFeedback>()
                        .in(AiChatFeedback::getMessageId, allMessageIds));

        // (messageId, versionOrder) -> feedback，同一 (messageId, versionOrder) 取最新
        Map<String, AiChatFeedback> feedbackKeyMap = new HashMap<>();
        for (AiChatFeedback f : feedbacks) {
            int vo = f.getVersionOrder() == null ? 0 : f.getVersionOrder();
            String key = f.getMessageId() + ":" + vo;
            AiChatFeedback existing = feedbackKeyMap.get(key);
            if (existing == null || (f.getCreateTime() != null && existing.getCreateTime() != null
                    && f.getCreateTime().after(existing.getCreateTime()))) {
                feedbackKeyMap.put(key, f);
            }
        }

        // 为每条 assistant 消息组装 versions 并填充 feedback
        for (AiChatMessage message : messages) {
            if (!"assistant".equals(message.getRole()))
                continue;

            Long mid = message.getId();
            // 附件处理摘要：从 attachment_summary_json 反序列化，供前端回显到对应 user 消息的附件上
            message.setAttachmentSummary(parseAttachmentSummaryJson(message.getAttachmentSummaryJson()));
            // 上下文用量：从 context_usage_json 反序列化，供前端恢复上下文进度指示
            message.setContextUsage(parseContextUsageJson(message.getContextUsageJson()));
            List<AiChatMessageVersion> vers = versionMap.get(mid);

            if (CollUtil.isEmpty(vers)) {
                // 无历史版本：消息级反馈来自 version_order 0；参考文献优先用 references_json
                AiChatFeedback msgFeedback = feedbackKeyMap.get(mid + ":0");
                message.setLiked(msgFeedback != null && "like".equals(msgFeedback.getType()));
                message.setDisliked(msgFeedback != null && "dislike".equals(msgFeedback.getType()));
                if (StrUtil.isNotBlank(message.getReferencesJson())) {
                    message.setReferences(parseReferencesJson(message.getReferencesJson()));
                }
                message.setSentenceRefs(parseSentenceRefsJson(message.getSentenceRefsJson()));
                continue;
            }

            // 有历史版本：主 content 为最新回答，无反馈；feedback(0) 语义属于「最后一个历史版本」
            message.setLiked(false);
            message.setDisliked(false);

            AiChatFeedback feedback0 = feedbackKeyMap.get(mid + ":0");
            List<MessageVersionItem> versionItems = new ArrayList<>();
            AiChatMessageVersion lastVerEntity = vers.get(vers.size() - 1);
            for (AiChatMessageVersion v : vers) {
                MessageVersionItem item = new MessageVersionItem();
                int vo = v.getVersionOrder() != null ? v.getVersionOrder() : 1;
                item.setVersionOrder(vo);
                item.setContent(v.getContent());
                item.setReferences(parseReferencesJson(v.getReferencesJson()));
                item.setSentenceRefs(parseSentenceRefsJson(v.getSentenceRefsJson()));
                item.setUsedWebSearch(v.getUsedWebSearch() != null && v.getUsedWebSearch() == 1);

                AiChatFeedback vFeedback = feedbackKeyMap.get(mid + ":" + vo);
                if (vFeedback == null && v == lastVerEntity && feedback0 != null) {
                    vFeedback = feedback0;
                }
                item.setLiked(vFeedback != null && "like".equals(vFeedback.getType()));
                item.setDisliked(vFeedback != null && "dislike".equals(vFeedback.getType()));
                versionItems.add(item);
            }
            message.setVersions(versionItems);
            // 主 content 的句级溯源来自主表 sentence_refs_json（当前最新回答），而非历史版本
            message.setSentenceRefs(parseSentenceRefsJson(message.getSentenceRefsJson()));
            // 主 content 的参考文献来自主表 references_json（当前最新回答），而非历史版本
            if (StrUtil.isNotBlank(message.getReferencesJson())) {
                message.setReferences(parseReferencesJson(message.getReferencesJson()));
            } else {
                MessageVersionItem lastVer = versionItems.isEmpty() ? null : versionItems.get(versionItems.size() - 1);
                if (lastVer != null && CollUtil.isNotEmpty(lastVer.getReferences()))
                    message.setReferences(lastVer.getReferences());
            }
        }

        // 批量查询文档引用，避免前端 N 次 docDetail 请求
        Set<Long> allDocIds = new HashSet<>();
        for (AiChatMessage m : messages) {
            if (StrUtil.isNotBlank(m.getDocumentIds()) && "assistant".equals(m.getRole())) {
                for (String s : m.getDocumentIds().split(",")) {
                    if (StrUtil.isNotBlank(s)) {
                        try {
                            long id = Long.parseLong(s.trim());
                            if (id > 0)
                                allDocIds.add(id);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
        }
        Map<Long, AiDocuments> docMap = new HashMap<>();
        if (!allDocIds.isEmpty()) {
            List<AiDocuments> docs = aiDocumentsService.listByIds(new ArrayList<>(allDocIds));
            for (AiDocuments d : docs)
                docMap.put(d.getId(), d);
        }
        for (AiChatMessage message : messages) {
            if (StrUtil.isBlank(message.getDocumentIds()) || !"assistant".equals(message.getRole()))
                continue;
            // 若已有 version 的 references（含联网来源），优先保留，不再用 document_ids 覆盖
            if (CollUtil.isNotEmpty(message.getReferences()))
                continue;
            String[] ids = message.getDocumentIds().split(",");
            List<DocumentReference> refs = new ArrayList<>();
            for (String s : ids) {
                if (StrUtil.isBlank(s))
                    continue;
                try {
                    long id = Long.parseLong(s.trim());
                    AiDocuments doc = docMap.get(id);
                    refs.add(new DocumentReference(String.valueOf(id),
                            doc != null ? doc.getTitle() : "未知文档", "", null, null, null));
                } catch (NumberFormatException ignored) {
                }
            }
            if (!refs.isEmpty())
                message.setReferences(refs);
        }

        return messages;
    }

    @Override
    public void updateSession(Long sessionId, String title) {
        AiChatSession session = getById(sessionId);
        if (session == null) {
            throw new RuntimeException("会话不存在！");
        }
        session.setTitle(title);
        session.setUpdateTime(DateUtils.getNowDate());
        session.setUpdateBy(getCurrentUsername());
        updateById(session);
    }

    @Override
    public void deleteMessage(Long messageId) {
        aiChatMessageMapper.deleteById(messageId);
    }

    @Override
    public Flux<Map<String, String>> regenerateMessage(Long messageId, Long sessionId, Boolean enableWebSearch,
            String messageFromRequest, List<Long> selectedKnowledgeIdsFallback, Boolean enableKnowledgeFallback) {
        AiChatMessage aiMessage = aiChatMessageMapper.selectById(messageId);

        if (aiMessage == null || !"assistant".equals(aiMessage.getRole())) {
            throw new RuntimeException("消息不存在或不是AI回复！");
        }

        List<AiChatMessage> messages = aiChatMessageMapper.selectList(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, sessionId)
                        .lt(AiChatMessage::getMessageOrder, aiMessage.getMessageOrder())
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 1"));

        AiChatMessage userMsg = null;
        if (!messages.isEmpty() && "user".equals(messages.get(0).getRole())) {
            userMsg = messages.get(0);
        }
        String userMessage = userMsg != null && StrUtil.isNotBlank(userMsg.getContent())
                ? userMsg.getContent().trim()
                : (StrUtil.isNotBlank(messageFromRequest) ? messageFromRequest.trim() : null);
        if (StrUtil.isBlank(userMessage)) {
            throw new RuntimeException("未找到对应的用户消息！");
        }
        log.info("regenerate 使用原用户提问（长度={}）", userMessage.length());
        String currentContent = aiMessage.getContent();
        String currentDocumentIds = aiMessage.getDocumentIds();

        AiChatSession session = getById(sessionId);
        if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
            throw new RuntimeException("会话不存在！");
        }
        AiAgent sessionAgent = aiAgentMapper.selectById(session.getAgentId());
        ChatModelCapability capability = capabilityResolver.resolveForSession(sessionId, null);
        PreparedTurn prepared = userMsg != null && userMsg.getId() != null
                ? chatImageTurnPreparer.prepareRegenerate(session, userMsg.getId(), capability)
                : PreparedTurn.empty();

        // 任务5：若 content 非空，将当前回答内容+参考文献（知识库+网页）落版到 ai_chat_message_version
        // 同时将原「最新版本」的反馈迁移到该历史版本，避免点赞/拉踩错乱。
        // 图片准备、附件校验全部通过后才进入独立短事务落版并清空原回答。
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            if (StrUtil.isNotBlank(currentContent)) {
                int count = aiChatMessageVersionMapper.countByMessageId(messageId);
                int newVersionOrder = count + 1;
                AiChatMessageVersion version = new AiChatMessageVersion();
                version.setMessageId(messageId);
                version.setVersionOrder(newVersionOrder);
                version.setContent(currentContent);
                // 优先用主表 references_json（含知识库+联网来源），老数据无此字段时用 document_ids 构建
                String refsJson = StrUtil.isNotBlank(aiMessage.getReferencesJson())
                        ? aiMessage.getReferencesJson()
                        : buildReferencesJsonFromDocumentIds(currentDocumentIds);
                version.setReferencesJson(refsJson);
                version.setSentenceRefsJson(aiMessage.getSentenceRefsJson());
                version.setUsedWebSearch(aiMessage.getUsedWebSearch() != null ? aiMessage.getUsedWebSearch() : 0);
                version.setChatModelName(aiMessage.getChatModelName());
                version.setWebSearchEngine(aiMessage.getWebSearchEngine());
                version.setCreateTime(DateUtils.getNowDate());
                aiChatMessageVersionMapper.insert(version);
                log.info("重新生成前落版：messageId={}, version_order={}", messageId, newVersionOrder);

                // 将 version_order 为 NULL/0 的反馈迁移到新落版的历史版本
                List<AiChatFeedback> toMigrate = aiChatFeedbackMapper.selectList(
                        new LambdaQueryWrapper<AiChatFeedback>()
                                .eq(AiChatFeedback::getMessageId, messageId)
                                .and(w -> w.isNull(AiChatFeedback::getVersionOrder).or()
                                        .eq(AiChatFeedback::getVersionOrder, 0)));
                for (AiChatFeedback f : toMigrate) {
                    f.setVersionOrder(newVersionOrder);
                    aiChatFeedbackMapper.updateById(f);
                }
                if (!toMigrate.isEmpty()) {
                    log.info("反馈已迁移到历史版本：messageId={}, version_order={}, count={}",
                            messageId, newVersionOrder, toMigrate.size());
                }
            }

            // 清空 content、document_ids、references_json、sentence_refs_json，开始流式（流式完成时 update 新内容）
            aiChatMessageMapper.updateContentAndDocumentIdsById(messageId, "", null, null, null);
        });

        ChatRequest request = new ChatRequest();
        request.setSessionId(sessionId);
        request.setMessage(userMessage);
        request.setRegenerateMessageId(messageId);
        request.setAiModelId(capability.modelId());
        request.setAttachmentIds(prepared.originalAttachmentIds());
        if (sessionAgent != null) {
            request.setUniqueKey(sessionAgent.getUniqueKey());
        }
        log.info("regenerate 恢复附件: messageId={}, count={}", userMsg == null ? null : userMsg.getId(),
                prepared.originalAttachmentIds().size());

        Map<String, Object> sessionSel = sessionKnowledgeSelectionService.loadSelection(sessionId);
        Boolean enableKnowledge = enableKnowledgeFallback;
        if (enableKnowledge == null && sessionSel.containsKey("enableKnowledge")) {
            enableKnowledge = Boolean.TRUE.equals(sessionSel.get("enableKnowledge"));
        }
        // 优先用「该条用户消息当时」的知识库快照，保证重新生成与首答来源一致；
        // 无快照（老数据）时再退回 Redis 会话选择，最后用前端当前选择兜底
        List<Long> kbIds = null;
        String kbSnapshot = userMsg != null ? userMsg.getSelectedKnowledgeIds() : null;
        boolean usedSnapshot = false;
        if (Boolean.FALSE.equals(enableKnowledge)) {
            kbIds = List.of();
        } else if (userMsg != null && kbSnapshot != null) {
            kbIds = parseKnowledgeIds(kbSnapshot);
            usedSnapshot = true;
            if (enableKnowledge == null) {
                enableKnowledge = StrUtil.isNotBlank(kbSnapshot);
            }
        } else {
            @SuppressWarnings("unchecked")
            List<Long> fromRedis = (List<Long>) sessionSel.getOrDefault("selectedKnowledgeIds", List.of());
            kbIds = fromRedis;
            if (CollUtil.isEmpty(kbIds) && CollUtil.isNotEmpty(selectedKnowledgeIdsFallback)) {
                kbIds = selectedKnowledgeIdsFallback.stream()
                        .filter(id -> id != null && id > 0)
                        .distinct()
                        .collect(Collectors.toList());
            }
        }
        request.setEnableKnowledge(enableKnowledge);
        request.setSelectedKnowledgeIds(kbIds != null ? kbIds : List.of());
        log.info("regenerate 恢复知识库选择: count={}, enableKnowledge={}, 来源={}",
                CollUtil.size(request.getSelectedKnowledgeIds()), enableKnowledge,
                Boolean.FALSE.equals(enableKnowledge) ? "已关闭"
                        : (usedSnapshot ? "消息快照" : "Redis/前端"));

        if (enableWebSearch == null) {
            if (sessionSel.containsKey("enableWebSearch")) {
                enableWebSearch = Boolean.TRUE.equals(sessionSel.get("enableWebSearch"));
            } else if (aiMessage.getUsedWebSearch() != null) {
                enableWebSearch = aiMessage.getUsedWebSearch() == 1;
            } else {
                enableWebSearch = false;
            }
        }
        request.setEnableWebSearch(enableWebSearch);

        // 与首次回答共用 streamChatWithMetadata，保证事件格式、references 一致；Web/公开重新生成允许原图直传
        return streamChatWithMetadata(request, true, prepared);
    }

    /** 从流式上下文（知识库 + 联网检索）构建 references_json，供首条回复与重新生成落版 */
    private String buildReferencesJsonFromContext(StreamChatContextWithMetadata context) {
        List<Map<String, Object>> refsList = new ArrayList<>();
        if (CollUtil.isNotEmpty(context.getSearchResults())) {
            for (KbDocumentResponse doc : context.getSearchResults()) {
                // 与流式 references 事件一致：带 quote/pageNumber 供前端高亮定位，并去掉「标题：…\n」前缀
                String content = stripTitlePrefix(doc.getContent(), doc.getTitle());
                String snippet = content != null ? content.substring(0, Math.min(200, content.length())) : "";
                Map<String, Object> ref = new HashMap<>();
                ref.put("documentId", String.valueOf(doc.getDocumentId() != null ? doc.getDocumentId() : ""));
                ref.put("documentName", doc.getTitle() != null ? doc.getTitle() : "");
                ref.put("snippet", snippet);
                ref.put("quote", content != null ? content.substring(0, Math.min(500, content.length())) : "");
                ref.put("pageNumber", doc.getPageNumber() != null ? doc.getPageNumber() : 0);
                ref.put("sourceType", "kb");
                refsList.add(ref);
            }
        }
        if (CollUtil.isNotEmpty(context.getWebResults())) {
            for (WebSearchResult w : context.getWebResults()) {
                Map<String, Object> m = new HashMap<>();
                m.put("documentId", "");
                m.put("documentName", w.getTitle() != null ? w.getTitle() : "");
                m.put("snippet", w.getSnippet() != null ? w.getSnippet() : "");
                m.put("url", w.getUrl() != null ? w.getUrl() : "");
                m.put("sourceType", "web");
                refsList.add(m);
            }
        }
        return refsList.isEmpty() ? null : JSONUtil.toJsonStr(refsList);
    }

    /** 从 documentIds 构建 references_json */
    private String buildReferencesJsonFromDocumentIds(String documentIds) {
        if (StrUtil.isBlank(documentIds)) {
            return null;
        }
        List<Long> docIds = new ArrayList<>();
        for (String s : documentIds.split(",")) {
            if (StrUtil.isNotBlank(s)) {
                try {
                    long id = Long.parseLong(s.trim());
                    if (id > 0)
                        docIds.add(id);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        if (docIds.isEmpty())
            return null;
        Map<Long, AiDocuments> docMap = new HashMap<>();
        List<AiDocuments> docs = aiDocumentsService.listByIds(docIds);
        for (AiDocuments d : docs)
            docMap.put(d.getId(), d);
        List<Map<String, String>> refs = new ArrayList<>();
        for (Long id : docIds) {
            AiDocuments doc = docMap.get(id);
            Map<String, String> m = new HashMap<>();
            m.put("documentId", String.valueOf(id));
            m.put("documentName", doc != null ? StrUtil.nullToEmpty(doc.getTitle()) : "");
            m.put("snippet", "");
            refs.add(m);
        }
        return JSONUtil.toJsonStr(refs);
    }

    /**
     * 解析 references_json 为 List<DocumentReference>，支持知识库与联网来源（url/title/sourceType）
     */
    private List<DocumentReference> parseReferencesJson(String referencesJson) {

        if (StrUtil.isBlank(referencesJson))
            return Collections.emptyList();
        try {
            List<?> list = JSONUtil.toList(referencesJson, Map.class);
            List<DocumentReference> refs = new ArrayList<>();
            for (Object o : list) {
                if (!(o instanceof Map))
                    continue;
                Map<?, ?> m = (Map<?, ?>) o;
                String docId = getMapString(m, "documentId");
                if (StrUtil.isBlank(docId))
                    docId = getMapString(m, "document_id");
                String docName = getMapString(m, "documentName");
                if (StrUtil.isBlank(docName))
                    docName = getMapString(m, "document_name");
                if (StrUtil.isBlank(docName))
                    docName = getMapString(m, "title");
                String snippet = getMapString(m, "snippet");
                String url = getMapString(m, "url");
                if (StrUtil.isBlank(url))
                    url = getMapString(m, "link");
                String sourceType = getMapString(m, "sourceType");
                if (StrUtil.isBlank(sourceType))
                    sourceType = getMapString(m, "source_type");
                String titleVal = getMapString(m, "title");
                if (StrUtil.isBlank(titleVal))
                    titleVal = docName;
                DocumentReference ref = new DocumentReference(docId, docName, snippet, url, titleVal, sourceType);
                refs.add(ref);
            }
            return refs;
        } catch (Exception e) {
            log.warn("解析 references_json 失败: {}", referencesJson, e);
            return Collections.emptyList();
        }
    }

    /** 解析句级溯源 JSON：返回 [{sentenceText,startOffset,endOffset,citations:[...]}]；空/异常返回空列表。 */
    private List<SentenceRef> parseSentenceRefsJson(String sentenceRefsJson) {
        if (StrUtil.isBlank(sentenceRefsJson)) {
            return null;
        }
        try {
            return JSONUtil.toList(sentenceRefsJson, SentenceRef.class);
        } catch (Exception e) {
            log.warn("解析 sentence_refs_json 失败: {}", sentenceRefsJson, e);
            return null;
        }
    }

    private String getMapString(Map<?, ?> m, String key) {
        Object v = m.get(key);
        return v != null ? v.toString() : "";
    }

    /** 附件处理摘要 → JSON 落库；无附件摘要返回 null（不写库）。 */
    private String buildAttachmentSummaryJson(StreamChatContextWithMetadata context) {
        com.wanji.know.chat.AttachmentProcessingSummary s = context.getAttachmentSummary();
        return s == null ? null : JSONUtil.toJsonStr(s);
    }

    /** 上下文用量摘要 → JSON 落库；无 messages 返回 null。 */
    private String buildContextUsageJson(StreamChatContextWithMetadata context) {
        com.wanji.know.chat.ContextUsage u = computeContextUsage(context);
        return u == null ? null : JSONUtil.toJsonStr(u);
    }

    /** 计算本轮上下文用量：usedChars/maxChars/usedTokens/percent。 */
    private com.wanji.know.chat.ContextUsage computeContextUsage(StreamChatContextWithMetadata context) {
        if (context == null) {
            return null;
        }
        return computeContextUsage(context.getMessages(), context.getAiModelId());
    }

    /**
     * 计算给定消息列表的上下文用量：usedChars/maxChars/usedTokens/percent。
     * 供压缩接口在用摘要替换历史后重算 percent 返回前端。
     */
    public com.wanji.know.chat.ContextUsage computeContextUsage(
            java.util.List<org.springframework.ai.chat.messages.Message> messages, Long aiModelId) {
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        int usedChars = 0;
        for (org.springframework.ai.chat.messages.Message m : messages) {
            String t = m.getText();
            if (t != null) {
                usedChars += t.length();
            }
        }
        int maxChars = modelManager.getChatModelMaxContextChars(aiModelId);
        if (maxChars <= 0) {
            maxChars = 1;
        }
        int usedTokens = Math.max(0, tokenEstimator.estimateMessages(messages));
        int percent = (int) Math.min(100, (long) usedChars * 100 / maxChars);
        return com.wanji.know.chat.ContextUsage.builder()
                .usedChars(usedChars)
                .maxChars(maxChars)
                .usedTokens(usedTokens)
                .percent(percent)
                .build();
    }

    /** 构建 context_usage SSE 事件：回显本轮 prompt 占模型上下文预算的百分比。 */
    private Map<String, String> buildContextUsageEvent(StreamChatContextWithMetadata context) {
        com.wanji.know.chat.ContextUsage u = computeContextUsage(context);
        if (u == null) {
            return null;
        }
        try {
            JSONObject d = JSONUtil.createObj()
                    .set("messageId", context.getMessageId())
                    .set("usedChars", u.getUsedChars())
                    .set("maxChars", u.getMaxChars())
                    .set("usedTokens", u.getUsedTokens())
                    .set("percent", u.getPercent());
            return Map.of("eventType", "context_usage", "data", d.toString());
        } catch (Exception e) {
            log.error("构建context_usage事件失败", e);
            return null;
        }
    }

    /** 解析 context_usage_json 回 ContextUsage；空或异常返回 null（手动 parse，避 toBean 对 @Value 的坑）。 */
    private com.wanji.know.chat.ContextUsage parseContextUsageJson(String json) {
        if (StrUtil.isBlank(json)) {
            return null;
        }
        try {
            cn.hutool.json.JSONObject o = JSONUtil.parseObj(json);
            return com.wanji.know.chat.ContextUsage.builder()
                    .usedChars(o.getInt("usedChars", 0))
                    .maxChars(o.getInt("maxChars", 0))
                    .usedTokens(o.getInt("usedTokens", 0))
                    .maxTokens(o.getInt("maxTokens", 0))
                    .percent(o.getInt("percent", 0))
                    .cumulativeTokens(o.getLong("cumulativeTokens", 0L))
                    .source(o.getStr("source", null))
                    .capacitySource(o.getStr("capacitySource", null))
                    .build();
        } catch (Exception e) {
            log.warn("解析 context_usage_json 失败: {}", json, e);
            return null;
        }
    }

    /** 解析 attachment_summary_json 回 AttachmentProcessingSummary；空或异常返回 null。
     *  手动解析：AttachmentProcessingSummary 是 lombok @Value（全参构造、无 setter），
     *  hutool JSONUtil.toBean 对此类支持不可靠，故用 JSONObject + builder。 */
    private com.wanji.know.chat.AttachmentProcessingSummary parseAttachmentSummaryJson(String json) {
        if (StrUtil.isBlank(json)) {
            return null;
        }
        try {
            cn.hutool.json.JSONObject o = JSONUtil.parseObj(json);
            java.util.List<com.wanji.know.chat.AttachmentProcessingSummary.FileStat> files = new java.util.ArrayList<>();
            cn.hutool.json.JSONArray arr = o.getJSONArray("files");
            if (arr != null) {
                for (Object item : arr) {
                    if (!(item instanceof cn.hutool.json.JSONObject)) continue;
                    cn.hutool.json.JSONObject f = (cn.hutool.json.JSONObject) item;
                    files.add(com.wanji.know.chat.AttachmentProcessingSummary.FileStat.builder()
                            .name(f.getStr("name", ""))
                            .originalChars(f.getInt("originalChars", 0))
                            .effectiveChars(f.getInt("effectiveChars", 0))
                            .snipped(f.getBool("snipped", false))
                            .build());
                }
            }
            return com.wanji.know.chat.AttachmentProcessingSummary.builder()
                    .count(o.getInt("count", 0))
                    .originalTotalChars(o.getInt("originalTotalChars", 0))
                    .effectiveTotalChars(o.getInt("effectiveTotalChars", 0))
                    .promptChars(o.getInt("promptChars", 0))
                    .snipped(o.getBool("snipped", false))
                    .truncated(o.getBool("truncated", false))
                    .files(files)
                    .build();
        } catch (Exception e) {
            log.warn("解析 attachment_summary_json 失败: {}", json, e);
            return null;
        }
    }

    @Override
    public void submitFeedback(Long messageId, String type, String content, Integer versionOrder,
            List<String> reasonTags, Integer score) {
        log.info("收到反馈：messageId={}, type={}, content={}, versionOrder={}, reasonTags={}, score={}", messageId, type,
                content, versionOrder, reasonTags, score);

        AiChatMessage message = aiChatMessageMapper.selectById(messageId);
        if (message == null) {
            throw new RuntimeException("消息不存在！");
        }

        if (!"like".equals(type) && !"dislike".equals(type)) {
            throw new RuntimeException("反馈类型无效！只支持 like 或 dislike");
        }

        // 未传 score 时按类型默认：like=10，dislike=5
        Integer resolvedScore = score;
        if (resolvedScore == null) {
            resolvedScore = "like".equals(type) ? 10 : 5;
        }

        String feedbackSource = ChatSource.PLATFORM.getCode();
        AiChatSession feedbackSession = getById(message.getSessionId());
        if (feedbackSession != null && StrUtil.isNotBlank(feedbackSession.getSource())) {
            feedbackSource = feedbackSession.getSource();
        }

        // versionOrder: null/0=当前版本，1、2、3...=历史版本
        Integer vo = (versionOrder == null || versionOrder == 0) ? 0 : versionOrder;

        // reasonTags 转逗号分隔存储
        String reasonTagsStr = null;
        if (reasonTags != null && !reasonTags.isEmpty()) {
            reasonTagsStr = String.join(",", reasonTags);
            if (reasonTagsStr.length() > 500) {
                reasonTagsStr = reasonTagsStr.substring(0, 500);
            }
        }

        LambdaQueryWrapper<AiChatFeedback> qw = new LambdaQueryWrapper<AiChatFeedback>()
                .eq(AiChatFeedback::getMessageId, messageId)
                .and(w -> w.isNull(AiChatFeedback::getVersionOrder).or().eq(AiChatFeedback::getVersionOrder, 0));
        if (vo != 0) {
            qw = new LambdaQueryWrapper<AiChatFeedback>()
                    .eq(AiChatFeedback::getMessageId, messageId)
                    .eq(AiChatFeedback::getVersionOrder, vo);
        }

        AiChatFeedback existing = aiChatFeedbackMapper.selectOne(qw);

        if (existing != null) {
            existing.setType(type);
            existing.setContent(StrUtil.isNotBlank(content) ? content : null);
            existing.setReasonTags(reasonTagsStr);
            if (resolvedScore >= 1 && resolvedScore <= 10) {
                existing.setScore(resolvedScore.byteValue());
            }
            existing.setSource(feedbackSource);
            existing.setUpdateTime(DateUtils.getNowDate());
            aiChatFeedbackMapper.updateById(existing);
            log.info("反馈已更新：feedbackId={}, versionOrder={}", existing.getId(), vo);
        } else {
            AiChatFeedback feedback = new AiChatFeedback();
            feedback.setMessageId(messageId);
            feedback.setVersionOrder(vo);
            feedback.setType(type);
            feedback.setContent(StrUtil.isNotBlank(content) ? content : null);
            feedback.setReasonTags(reasonTagsStr);
            if (resolvedScore >= 1 && resolvedScore <= 10) {
                feedback.setScore(resolvedScore.byteValue());
            }
            feedback.setSource(feedbackSource);
            feedback.setCreateTime(DateUtils.getNowDate());
            aiChatFeedbackMapper.insert(feedback);
            log.info("反馈已保存：feedbackId={}, versionOrder={}", feedback.getId(), vo);
        }
    }

    @Override
    public void cancelFeedback(Long messageId, Integer versionOrder) {
        Integer vo = (versionOrder == null || versionOrder == 0) ? 0 : versionOrder;
        LambdaQueryWrapper<AiChatFeedback> qw = new LambdaQueryWrapper<AiChatFeedback>()
                .eq(AiChatFeedback::getMessageId, messageId)
                .and(w -> w.isNull(AiChatFeedback::getVersionOrder).or().eq(AiChatFeedback::getVersionOrder, 0));
        if (vo != 0) {
            qw = new LambdaQueryWrapper<AiChatFeedback>()
                    .eq(AiChatFeedback::getMessageId, messageId)
                    .eq(AiChatFeedback::getVersionOrder, vo);
        }
        int deleted = aiChatFeedbackMapper.delete(qw);
        log.info("反馈已取消：messageId={}, versionOrder={}, deleted={}", messageId, vo, deleted);
    }

    @Override
    public void warmupEmbeddingModel() {
        try {
            modelManager.getEmbeddingModel();
            log.debug("Embedding 模型已在当前线程预加载，thread={}", Thread.currentThread().getName());
        } catch (Exception e) {
            log.warn("预加载 Embedding 模型失败（可能未配置 embedding），thread={}: {}", Thread.currentThread().getName(),
                    e.getMessage());
        }
    }

    /**
     * 判断是否为流式响应的“结束 chunk”（Spring AI 在最后一个 chunk 上设置 finish reason，上游可能不发
     * onComplete）
     */
    private static boolean hasFinishReason(ChatResponse cr) {
        if (cr == null)
            return false;
        try {
            return cr.hasFinishReasons(Set.of("stop", "end_turn", "length", "content_filter", "stop_sequence"));
        } catch (Exception e) {
            return false;
        }
    }

    // ==================== 上下文手动压缩 ====================

    @Override
    public com.wanji.know.chat.ContextUsage compactSession(Long sessionId) {
        AiChatSession session = getById(sessionId);
        if (session == null) {
            throw new ServiceException("会话不存在");
        }
        List<AiChatMessage> messages = getMessages(sessionId);
        List<AiChatMessage> history = messages.stream()
                .filter(m -> m != null && StrUtil.isNotBlank(m.getContent()))
                .filter(m -> "user".equals(m.getRole()) || "assistant".equals(m.getRole()))
                .collect(Collectors.toList());
        if (history.isEmpty()) {
            throw new ServiceException("当前会话无历史可压缩");
        }

        boolean alreadyCompacted = StrUtil.isNotBlank(session.getHistorySummary());
        if (!alreadyCompacted) {
            int percent = lastAssistantPercent(messages);
            if (percent < 50) {
                throw new ServiceException("上下文占用未达 50%（当前 " + percent + "%），无需压缩");
            }
        }

        // 并发保护：SETNX 占位，防止重进/多 Pod 下对同一会话并发压缩（两次 updateById 写 historySummary 会后写覆盖先写）。
        // TTL 兜底：Pod 崩溃/kill 后标志不会死锁，10 分钟自动清除。try/finally 确保正常完成或异常都清标志。
        String compactKey = COMPACT_KEY_PREFIX + sessionId;
        Boolean acquired = redisCache.redisTemplate.opsForValue()
                .setIfAbsent(compactKey, "1", COMPACT_KEY_TTL_SEC, TimeUnit.SECONDS);
        if (!Boolean.TRUE.equals(acquired)) {
            throw new ServiceException("该会话正在压缩中，请稍后再试");
        }
        try {
        Long aiModelId = null; // 用平台默认 chat 模型生成摘要（与智能体对话默认模型一致）
        int maxChars = modelManager.getChatModelMaxContextChars(aiModelId);
        if (maxChars <= 0) {
            maxChars = 12000;
        }
        // 摘要字数上限：目标整体占用 <10%，预留给 system/检索块/用户问，取 8%
        int summaryCap = Math.max(200, maxChars * 8 / 100);

        StringBuilder sb = new StringBuilder();
        for (AiChatMessage m : history) {
            if ("user".equals(m.getRole())) {
                sb.append("用户：").append(m.getContent()).append("\n\n");
            } else {
                sb.append("助手：").append(m.getContent()).append("\n\n");
            }
        }
        String instruction = "你是对话摘要助手。请把下面的多轮对话历史浓缩为一段摘要，"
                + "保留：用户的关键意图、已确认的事实、已给出的结论与重要约束；"
                + "省略寒暄、客套与冗余细节。摘要不超过 " + summaryCap + " 字，"
                + "直接输出摘要正文，不要加标题或前后缀。\n\n【对话历史】\n" + sb;

        List<Message> summaryMessages = new ArrayList<>();
        summaryMessages.add(new UserMessage(instruction));

        long t0 = System.currentTimeMillis();
        // 历史摘要与附件摘要相互独立：并发执行，避免串行翻倍耗时。
        // callOpenAIChat 无单次超时历史问题已由 OpenAiChatModelFactory 的 RestClient responseTimeout=60s 兜住；
        // 但 Spring AI RetryTemplate 默认重试3次，最坏 60s×3=180s，故外层超时设 300s（=前端 axios 上限），
        // 确保重试能在前端超时前收尾（成功或明确失败），不再让前端收到 timeout 后服务端还在重试。
        final int historyTimeoutSec = 300;
        CompletableFuture<String> historyFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return callOpenAIChat(summaryMessages, aiModelId);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, ATTACHMENT_SUMMARY_POOL);

        // 附件摘要：把会话内大附件正文压成摘要，后续轮次用摘要替换全文送模型（PURE_ATTACHMENT 意图除外）。
        // 内部各附件摘要并发 + 单次超时；此调用阻塞期间历史摘要已在并发执行。
        String attachmentSummaryCompact = buildAttachmentSummaryCompact(sessionId, aiModelId);

        String summary;
        try {
            summary = historyFuture.get(historyTimeoutSec, TimeUnit.SECONDS);
        } catch (TimeoutException te) {
            historyFuture.cancel(true);
            throw new ServiceException("生成历史摘要超时（" + historyTimeoutSec + "s），请稍后重试");
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            log.error("压缩上下文：生成摘要失败 sessionId={}", sessionId, cause);
            throw new ServiceException("生成摘要失败：" + cause.getMessage());
        }
        if (StrUtil.isBlank(summary)) {
            throw new ServiceException("生成摘要为空，请稍后重试");
        }
        if (summary.length() > summaryCap) {
            summary = summary.substring(0, summaryCap) + "…";
        }

        session.setHistorySummary(summary);
        session.setAttachmentSummaryCompact(attachmentSummaryCompact);
        updateById(session);
        log.info("压缩上下文完成 sessionId={} historyChars={} summaryChars={} maxChars={} attCompacted={} costMs={}",
                sessionId, sb.length(), summary.length(), maxChars, attachmentSummaryCompact != null,
                System.currentTimeMillis() - t0);

        // 重算：用摘要替换历史后的占用（体现压缩效果，<10%）
        List<Message> usageMessages = new ArrayList<>();
        usageMessages.add(new UserMessage("【历史摘要】\n" + summary));
        return computeContextUsage(usageMessages, aiModelId);
        } finally {
            // 无论成功/超时/异常都清压缩中标志，让前端轮询收敛、允许下次压缩
            redisCache.deleteObject(compactKey);
        }
    }

    /**
     * 生成会话附件摘要（JSON）：把已成功解析的大附件正文逐个压成摘要，小附件保留原文。
     * 返回 [{"name":fileName,"summary":摘要或原文}]；无附件或正文总和过小返回 null（不压缩附件）。
     */
    private String buildAttachmentSummaryCompact(Long sessionId, Long aiModelId) {
        List<AiChatAttachment> all = aiChatAttachmentService.getAttachmentsBySessionId(sessionId);
        if (CollUtil.isEmpty(all)) {
            return null;
        }
        // 仅保留成功解析且有正文的；按正文内容去重（同一文件 .doc/.docx 重复上传、内容相同只压一次），
        // 再按 fileName 指纹去重保留 id 最大者。key=正文哈希，避免百万字正文做 map key。
        Map<String, AiChatAttachment> byFp = new LinkedHashMap<>();
        Set<Integer> seenContentHash = new java.util.HashSet<>();
        for (AiChatAttachment a : all) {
            if (!"success".equals(a.getParseStatus()) || StrUtil.isBlank(a.getContentText())) {
                continue;
            }
            int contentHash = a.getContentText().hashCode();
            if (!seenContentHash.add(contentHash)) {
                continue; // 正文完全相同（hashCode 一致），跳过重复
            }
            // 按文件名指纹去重：同一文件被多轮重复上传（.doc/.docx 不同格式、或带不同时间戳），
            // 正文因解析方式有微差走不了 seenContentHash。指纹算法与装载消费端共用，保证一致。
            String fingerprint = com.wanji.know.chat.ChatTurnPipelineService.attachmentFingerprint(
                    StrUtil.blankToDefault(a.getFileName(), "未命名"));
            AiChatAttachment prev = byFp.get(fingerprint);
            if (prev == null || (a.getId() != null && (prev.getId() == null || a.getId() > prev.getId()))) {
                byFp.put(fingerprint, a);
            }
        }
        if (byFp.isEmpty()) {
            return null;
        }
        int totalChars = byFp.values().stream()
                .mapToInt(a -> a.getContentText() == null ? 0 : a.getContentText().length()).sum();
        // 正文总和过小：压缩得不偿失，不生成附件摘要
        if (totalChars < 10000) {
            return null;
        }
        // 单文件摘要字数上限：按正文占比分摊总体 8% 预算，保底 300 字、封顶 2000 字
        int maxChars = modelManager.getChatModelMaxContextChars(aiModelId);
        if (maxChars <= 0) {
            maxChars = 12000;
        }
        int perFileCap = Math.max(300, Math.min(2000, maxChars * 8 / 100 / byFp.size()));
        int keepThreshold = 4000; // 小于该字数的附件直接保留原文，不摘要
        final Long aiModelIdFinal = aiModelId;

        // 增量压缩：读现有摘要，已压过（指纹命中）的附件直接复用旧摘要，不调 GLM。
        // 否则每次压缩都全量重压同一批附件，浪费 GLM 调用且易超时回退原文。
        // 旧格式摘要无 fp 字段时，用 name 补算指纹兼容。
        Map<String, String> existingSummaryByFp = new LinkedHashMap<>();
        AiChatSession existingSession = getById(sessionId);
        String existingJson = existingSession != null ? existingSession.getAttachmentSummaryCompact() : null;
        if (StrUtil.isNotBlank(existingJson)) {
            try {
                JSONArray oldFiles = JSONUtil.parseArray(existingJson);
                for (Object o : oldFiles) {
                    JSONObject f = (JSONObject) o;
                    String fp = f.getStr("fp");
                    if (StrUtil.isBlank(fp)) {
                        fp = com.wanji.know.chat.ChatTurnPipelineService.attachmentFingerprint(f.getStr("name"));
                    }
                    String summary = f.getStr("summary");
                    if (StrUtil.isNotBlank(fp) && StrUtil.isNotBlank(summary) && !existingSummaryByFp.containsKey(fp)) {
                        existingSummaryByFp.put(fp, summary);
                    }
                }
            } catch (Exception e) {
                log.warn("解析现有附件摘要失败，按全量重压 sessionId={} err={}", sessionId, e.getMessage());
            }
        }

        // 并发生成各附件摘要（串行 N 次调用会令压缩等待数十秒），按原顺序收集结果
        List<AiChatAttachment> ordered = new ArrayList<>(byFp.values());
        List<CompletableFuture<String>> futures = new ArrayList<>(ordered.size());
        // 限制对 GLM 的并发摘要请求数：线程池虽 8 线程，但 GLM 端并发处理大正文摘要能力有限，
        // 8 路并发时后段请求会 Read timed out 回退原文（实测 .docx 那批全部超时）。限到 3 路并发，
        // 错峰调用，单文件 30~90s，4 个文件分批跑仍能在 120s 总预算内完成。
        final java.util.concurrent.Semaphore summarySemaphore = new java.util.concurrent.Semaphore(3);
        int reused = 0;
        for (AiChatAttachment a : ordered) {
            String body = a.getContentText();
            String fp = com.wanji.know.chat.ChatTurnPipelineService.attachmentFingerprint(
                    StrUtil.blankToDefault(a.getFileName(), "未命名"));
            String existing = existingSummaryByFp.get(fp);
            if (existing != null) {
                // 增量复用：该附件指纹上次已压过，直接用旧摘要，不调 GLM
                futures.add(CompletableFuture.completedFuture(existing));
                reused++;
                continue;
            }
            if (body.length() < keepThreshold) {
                futures.add(CompletableFuture.completedFuture(body)); // 小附件不调 LLM
            } else {
                final String instruction = "你是文档摘要助手。请把下面的文档正文浓缩为一段摘要，"
                        + "保留：关键事实、数据、结论、结构与重要约束；省略冗余表述与重复内容。"
                        + "摘要不超过 " + perFileCap + " 字，直接输出摘要正文，不要加标题或前后缀。\n\n【文档正文】\n" + body;
                futures.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        summarySemaphore.acquire();
                        try {
                            String s = callOpenAIChat(java.util.List.of(new UserMessage(instruction)), aiModelIdFinal);
                            if (StrUtil.isBlank(s)) {
                                return body;
                            }
                            if (s.length() > perFileCap) {
                                return s.substring(0, perFileCap) + "…";
                            }
                            return s;
                        } finally {
                            summarySemaphore.release();
                        }
                    } catch (Exception e) {
                        log.warn("压缩附件摘要失败，保留原文 file={} err={}", a.getFileName(), e.getMessage());
                        return body;
                    }
                }, ATTACHMENT_SUMMARY_POOL));
            }
        }
        if (reused > 0) {
            log.info("压缩附件摘要增量复用 sessionId={} 复用={}/{}（已压过的不重压）", sessionId, reused, ordered.size());
        }
        JSONArray files = new JSONArray();
        // 附件摘要并发等待（总超时）：所有附件 future 同时跑，一次性 allOf 等待，总耗时≈max(各文件)而非sum。
        // 之前逐个 futures.get(i).get(80s) 是串行等待，4 个附件最坏 4×80=320s，远超前端 300s axios 超时。
        // 现在去重后通常 ≤4 个文件、3 路限流并发，总预算 120s，正常 30~60s/文件两批内完成。
        final int perFileTimeoutSec = 120;
        CompletableFuture<Void> allWait = CompletableFuture.allOf(
                futures.toArray(new CompletableFuture[0]));
        java.util.Set<Integer> timedOut = new java.util.HashSet<>();
        try {
            allWait.get(perFileTimeoutSec, TimeUnit.SECONDS);
        } catch (TimeoutException te) {
            // 总超时：找出尚未完成的 future，逐个 cancel 并标记回退原文
            for (int i = 0; i < futures.size(); i++) {
                if (!futures.get(i).isDone()) {
                    futures.get(i).cancel(true);
                    timedOut.add(i);
                    log.warn("压缩附件摘要总超时({}s)，保留原文 file={}",
                            perFileTimeoutSec, ordered.get(i).getFileName());
                }
            }
        } catch (Exception e) {
            log.warn("压缩附件摘要并发等待失败 err={}", e.getMessage());
        }
        for (int i = 0; i < ordered.size(); i++) {
            AiChatAttachment a = ordered.get(i);
            String summary;
            if (timedOut.contains(i)) {
                summary = a.getContentText();
            } else {
                try {
                    summary = futures.get(i).getNow(a.getContentText());
                } catch (Exception e) {
                    log.warn("压缩附件摘要取值失败，保留原文 file={} err={}", a.getFileName(), e.getMessage());
                    summary = a.getContentText();
                }
            }
            JSONObject f = new JSONObject();
            f.set("name", a.getFileName());
            f.set("summary", summary);
            f.set("fp", com.wanji.know.chat.ChatTurnPipelineService.attachmentFingerprint(
                    StrUtil.blankToDefault(a.getFileName(), "未命名")));
            f.set("aid", a.getId());
            files.add(f);
            log.info("压缩附件摘要 sessionId={} file={} origChars={} summaryChars={}",
                    sessionId, a.getFileName(), a.getContentText().length(), summary.length());
        }
        return files.toString();
    }

    @Override
    public com.wanji.know.chat.ContextUsage undoCompactSession(Long sessionId) {
        AiChatSession session = getById(sessionId);
        if (session == null) {
            throw new ServiceException("会话不存在");
        }
        // MyBatis-Plus updateById 默认忽略 null 字段，这里必须用 lambdaUpdate 显式置空
        lambdaUpdate()
                .set(AiChatSession::getHistorySummary, null)
                .set(AiChatSession::getAttachmentSummaryCompact, null)
                .eq(AiChatSession::getId, sessionId)
                .update();
        log.info("撤销上下文压缩 sessionId={}", sessionId);

        List<AiChatMessage> messages = getMessages(sessionId);
        int percent = lastAssistantPercent(messages);
        // 返回最后一条 assistant 的原始整体占用（若有）
        for (int i = messages.size() - 1; i >= 0; i--) {
            AiChatMessage m = messages.get(i);
            if ("assistant".equals(m.getRole()) && m.getContextUsage() != null) {
                return m.getContextUsage();
            }
        }
        return null;
    }

    /** 取会话最后一条 assistant 消息的上下文占用百分比，无则 0。 */
    private int lastAssistantPercent(List<AiChatMessage> messages) {
        if (CollUtil.isEmpty(messages)) {
            return 0;
        }
        for (int i = messages.size() - 1; i >= 0; i--) {
            AiChatMessage m = messages.get(i);
            if ("assistant".equals(m.getRole()) && m.getContextUsage() != null) {
                return m.getContextUsage().getPercent();
            }
        }
        return 0;
    }
}
