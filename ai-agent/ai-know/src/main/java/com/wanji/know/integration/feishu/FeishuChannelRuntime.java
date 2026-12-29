package com.wanji.know.integration.feishu;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lark.oapi.Client;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.event.EventDispatcher;
import com.lark.oapi.event.cardcallback.P2CardActionTriggerHandler;
import com.lark.oapi.event.cardcallback.model.P2CardActionTrigger;
import com.lark.oapi.event.cardcallback.model.P2CardActionTriggerResponse;
import com.lark.oapi.service.application.ApplicationService;
import com.lark.oapi.service.application.v6.model.P2BotMenuV6;
import com.lark.oapi.service.im.ImService;
import com.lark.oapi.service.im.v1.enums.MsgTypeEnum;
import com.lark.oapi.service.im.v1.enums.ReceiveIdTypeEnum;
import com.lark.oapi.service.im.v1.model.CreateMessageReq;
import com.lark.oapi.service.im.v1.model.CreateMessageReqBody;
import com.lark.oapi.service.im.v1.model.CreateMessageResp;
import com.lark.oapi.service.im.v1.model.P2ChatAccessEventBotP2pChatEnteredV1;
import com.lark.oapi.service.im.v1.model.P2MessageReceiveV1;
import com.lark.oapi.service.im.v1.model.ReplyMessageReq;
import com.lark.oapi.service.im.v1.model.ReplyMessageReqBody;
import com.lark.oapi.service.im.v1.model.ReplyMessageResp;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.AiExternalChannel;
import com.wanji.know.domain.AiExternalChannelSession;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.feishu.FeishuAppConfig;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiExternalChannelMapper;
import com.wanji.know.mapper.AiExternalChannelSessionMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.model.speech.SpeechToTextModel;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IAiDocumentsService;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.scheduler.Schedulers;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 飞书长连接：按渠道 id 启停，事件内回调智能体对话并回复飞书。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FeishuChannelRuntime {

    private static final String CHANNEL_FEISHU = "feishu";

    /** 新建会话时写入 ai_chat_session.title（无 Web 端标题时） */
    private static final String FEISHU_DEFAULT_SESSION_TITLE = "飞书会话";

    /** 生成完成前先发一条占位，缓解长等待无反馈（会单独占一条消息） */
    private static final String FEISHU_PENDING_REPLY_TEXT = "正在生成回复…";

    private final AiExternalChannelMapper externalChannelMapper;
    private final AiExternalChannelSessionMapper sessionMapper;
    private final AiAgentMapper agentMapper;
    private final AiChatSessionMapper chatSessionMapper;
    private final IAiChatService aiChatService;
    private final IAiDocumentsService aiDocumentsService;
    private final FeishuKbSelectionService feishuKbSelectionService;
    private final FeishuEventCallbackService feishuEventCallbackService;
    private final FeishuOperatorProfileCache feishuOperatorProfileCache;
    private final ModelManager modelManager;
    private final FeishuWsLeaseService feishuWsLeaseService;

    private final Map<Long, com.lark.oapi.ws.Client> wsClients = new ConcurrentHashMap<>();

    /** 群聊 @ 校验用：本应用机器人的 open_id（内存缓存） */
    private final Map<Long, String> feishuBotOpenIdByChannel = new ConcurrentHashMap<>();

    /** bot open_id 拉取已失败，避免每条群消息都打 HTTP */
    private final Set<Long> feishuBotOpenIdFetchFailed = Collections.newSetFromMap(new ConcurrentHashMap<>());

    /**
     * 飞书可能对同一条消息重复推送（重试、连接抖动），做幂等去重，避免重复占位+正式回复。
     * <p>
     * 去重键优先使用 message_id + create_time：用户连发两条相同文案也会是两条不同消息，不应被拦截。
     * 若仅有 message_id，则只在短窗口内抑制重复推送，避免长时间占用同一 id 导致「第二次提问不回复」。
     */
    private final ConcurrentHashMap<String, Long> processedFeishuMessageIds = new ConcurrentHashMap<>();

    private static final long FEISHU_MSG_DEDUP_TTL_MS = 20 * 60 * 1000L;
    /** 无 create_time 时，仅在此时间内对同一 message_id 视为重复推送 */
    private static final long FEISHU_MSG_DEDUP_SHORT_MS = 8_000L;
    private static final int FEISHU_MSG_DEDUP_MAX = 40_000;

    /** 知识库文档 Web 编辑器地址前缀（可在渠道 config.editorBaseUrl 覆盖） */
    private static final String FEISHU_DEFAULT_EDITOR_BASE_URL = "http://106.120.223.14:14941/editor?id=";

    /** 飞书「编辑消息」单条上限 20 次，留出余量（仅 streamReplyMode=im_message） */
    private static final int FEISHU_STREAM_MAX_INTERMEDIATE_PATCH = 19;
    private static final long FEISHU_STREAM_PATCH_INTERVAL_MS = 400L;
    private static final int FEISHU_STREAM_PATCH_CHAR_STEP = 400;

    /**
     * CardKit 流式中间帧节流：约 300–500ms 最多更新一次卡片，避免「来一段 token 就刷一次」导致肉眼卡顿。
     * 与 {@link #FEISHU_CARDKIT_PATCH_CHAR_STEP} 同时满足其一才推送（飞书侧约 10 次/秒/卡，勿再压低间隔）。
     */
    private static final long FEISHU_CARDKIT_PATCH_INTERVAL_MS = 400L;
    /** 中间帧至少多累积这么多字再推送，与间隔组合减少请求次数 */
    private static final int FEISHU_CARDKIT_PATCH_CHAR_STEP = 800;
    /** 长回答容易触发 CardKit streaming timeout（200850），达到该长度后提前收尾定稿。 */
    private static final int FEISHU_CARDKIT_EARLY_FINISH_MAX_CHARS = 1200;

    public void startChannel(Long channelId) {
        stopLocalWsClient(channelId);
        AiExternalChannel ch = externalChannelMapper.selectById(channelId);
        if (ch == null || !"1".equals(ch.getStatus())) {
            return;
        }
        if (!CHANNEL_FEISHU.equals(ch.getChannelType())) {
            log.debug("暂不支持的渠道类型: {}", ch.getChannelType());
            return;
        }
        if (!com.wanji.know.constant.FeishuAccessMode.isImBot(ch.getAccessMode())) {
            log.debug("非聊天框渠道，跳过 WS 建连 channelId={} accessMode={}", channelId, ch.getAccessMode());
            return;
        }
        FeishuAppConfig cfg = parseFeishuConfig(ch.getConfig());
        if (cfg == null || StrUtil.isBlank(cfg.getAppId()) || StrUtil.isBlank(cfg.getAppSecret())) {
            log.error("飞书渠道 {} config 缺少 appId/appSecret", channelId);
            return;
        }
        if (!feishuWsLeaseService.tryAcquire(channelId)) {
            log.info("飞书渠道 WS 租约未抢到，本实例不建连 channelId={} instanceId={}",
                    channelId, feishuWsLeaseService.getInstanceId());
            return;
        }
        String appIdMasked = maskAppId(cfg.getAppId());
        String streamMode = StrUtil.blankToDefault(cfg.getStreamReplyMode(), "cardkit");
        log.info("飞书渠道准备启动 channelId={} channelName={} appId={} streamMode={} status={} holder={}",
                channelId, ch.getChannelName(), appIdMasked, streamMode, ch.getStatus(),
                feishuWsLeaseService.getInstanceId());

        final Long cid = channelId;
        // 仅注册业务必需事件：收消息 + 菜单 + 卡片交互；另需注册用户进入机器人单聊，否则长连接会抛 HandlerNotFoundException
        EventDispatcher dispatcher = EventDispatcher.newBuilder("", "")
                .onP2MessageReceiveV1(new ImService.P2MessageReceiveV1Handler() {
                    @Override
                    public void handle(P2MessageReceiveV1 event) throws Exception {
                        handleFeishuMessage(cid, event);
                    }
                })
                .onP2BotMenuV6(new ApplicationService.P2BotMenuV6Handler() {
                    @Override
                    public void handle(P2BotMenuV6 event) throws Exception {
                        handleFeishuBotMenuV6(cid, event);
                    }
                })
                .onP2ChatAccessEventBotP2pChatEnteredV1(new ImService.P2ChatAccessEventBotP2pChatEnteredV1Handler() {
                    @Override
                    public void handle(P2ChatAccessEventBotP2pChatEnteredV1 event) throws Exception {
                        log.debug("飞书用户进入机器人单聊 channelId={} event={}", cid, event != null ? event.getClass().getSimpleName() : "null");
                    }
                })
                // 长连接仍会推送 card.action.trigger；未注册时 SDK 抛 HandlerNotFoundException（与是否配置 HTTP 回调无关）
                .onP2CardActionTrigger(new P2CardActionTriggerHandler() {
                    @Override
                    public P2CardActionTriggerResponse handle(P2CardActionTrigger event) throws Exception {
                        String json = Jsons.DEFAULT.toJson(event);
                        String respJson = feishuEventCallbackService.handleEventBody(json);
                        return parseP2CardActionResponse(respJson);
                    }
                })
                .build();

        // 默认开启 SDK 自动重连，应对网络抖动、飞书侧断连等；管理端「停用渠道」时见 {@link #closeWsClient}，
        // 在 disconnect 前通过反射将 autoReconnect 置为 false，避免「停用了又长连」。
        try {
            com.lark.oapi.ws.Client ws = new com.lark.oapi.ws.Client.Builder(cfg.getAppId(), cfg.getAppSecret())
                    .eventHandler(dispatcher)
                    .autoReconnect(true)
                    .build();
            ws.start();
            wsClients.put(channelId, ws);
            log.info("飞书渠道启动成功 channelId={} channelName={} appId={} streamMode={} holder={}",
                    channelId, ch.getChannelName(), appIdMasked, streamMode, feishuWsLeaseService.getInstanceId());
        } catch (Exception e) {
            feishuWsLeaseService.release(channelId);
            throw e;
        }
    }

    /** 仅关闭本机 WS 客户端，不释放 DB 租约（用于重启前清理本地状态）。 */
    private void stopLocalWsClient(Long channelId) {
        com.lark.oapi.ws.Client old = wsClients.remove(channelId);
        if (old != null) {
            closeWsClient(old, channelId);
        }
        feishuBotOpenIdByChannel.remove(channelId);
        feishuBotOpenIdFetchFailed.remove(channelId);
    }

    public void stopChannel(Long channelId) {
        stopLocalWsClient(channelId);
        feishuWsLeaseService.release(channelId);
    }

    /** 定时续租；续期失败则关闭本地连接并释放，等待其他实例接管。 */
    @Scheduled(fixedDelayString = "${feishu.ws.lease-renew-interval-ms:20000}")
    public void renewWsLeases() {
        if (wsClients.isEmpty()) {
            return;
        }
        for (Long channelId : new ArrayList<>(wsClients.keySet())) {
            if (!feishuWsLeaseService.renew(channelId)) {
                log.warn("飞书 WS 租约丢失，关闭本地连接 channelId={}", channelId);
                stopChannel(channelId);
            }
        }
    }

    @PreDestroy
    public void shutdownAllChannels() {
        for (Long channelId : new ArrayList<>(wsClients.keySet())) {
            try {
                stopChannel(channelId);
            } catch (Exception e) {
                log.warn("关停飞书渠道失败 channelId={}", channelId, e);
            }
        }
    }

    /** 关闭长连前关闭 SDK 自动重连，避免 disconnect 触发 onClosed 再次 connect。 */
    private static void disableWsAutoReconnect(com.lark.oapi.ws.Client client) {
        if (client == null) {
            return;
        }
        Class<?> c = client.getClass();
        while (c != null) {
            try {
                java.lang.reflect.Field ar = c.getDeclaredField("autoReconnect");
                ar.setAccessible(true);
                ar.set(client, Boolean.FALSE);
                return;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            } catch (Exception ignored) {
                return;
            }
        }
    }

    /**
     * oapi-sdk 2.5.x 的 ws.Client 未必提供 public 的 stop；官方常见为 protected 的 disconnect，故用反射兼容。
     * <p>
     * 运行态 {@code autoReconnect=true} 时，须在关停渠道前将字段置为 false，否则 WebSocket onClosed 会再次发起连接，
     * 导致「管理端已停用仍自动长连」。
     */
    private static void closeWsClient(com.lark.oapi.ws.Client client, Long channelId) {
        if (client == null) {
            return;
        }
        disableWsAutoReconnect(client);
        try {
            for (String name : new String[] { "stop", "close", "shutdown", "disconnect" }) {
                try {
                    java.lang.reflect.Method m = client.getClass().getMethod(name);
                    m.invoke(client);
                    return;
                } catch (NoSuchMethodException ignored) {
                }
            }
            java.lang.reflect.Method disconnect = client.getClass().getDeclaredMethod("disconnect");
            disconnect.setAccessible(true);
            disconnect.invoke(client);
        } catch (Exception e) {
            log.debug("停止飞书长连接 channelId={} : {}", channelId, e.getMessage());
        }
    }

    public void restartChannel(Long channelId) {
        stopChannel(channelId);
        externalChannelMapper.forceClearWsLease(channelId);
        startChannel(channelId);
    }

    public void startAllEnabled() {
        externalChannelMapper.selectList(
                        new LambdaQueryWrapper<AiExternalChannel>()
                                .eq(AiExternalChannel::getStatus, "1")
                                .eq(AiExternalChannel::getChannelType, CHANNEL_FEISHU)
                                .eq(AiExternalChannel::getAccessMode, com.wanji.know.constant.FeishuAccessMode.IM_BOT)
                                .eq(AiExternalChannel::getDelFlag, "0"))
                .forEach(c -> {
                    try {
                        startChannel(c.getId());
                    } catch (Exception e) {
                        log.error("启动飞书渠道失败 id={}", c.getId(), e);
                    }
                });
    }

    /**
     * 机器人自定义菜单（application.bot.menu_v6）：缓存 operator_name，供后续对话写入 user_key 与「{姓名}的飞书会话」标题。
     */
    private void handleFeishuBotMenuV6(Long channelId, P2BotMenuV6 event) {
        if (event == null || event.getEvent() == null) {
            return;
        }
        try {
            JSONObject ev = JSONUtil.parseObj(Jsons.DEFAULT.toJson(event.getEvent()));
            feishuOperatorProfileCache.rememberFromMenuEventJson(channelId, ev);
        } catch (Exception e) {
            log.warn("飞书菜单事件解析失败 channelId={} : {}", channelId, e.getMessage());
        }
    }

    private void handleFeishuMessage(Long channelId, P2MessageReceiveV1 event) {
        JSONObject root = null;
        boolean pendingSent = false;
        try {
            root = JSONUtil.parseObj(Jsons.DEFAULT.toJson(event.getEvent()));
            JSONObject message = root.getJSONObject("message");
            if (message == null) {
                log.debug("飞书消息忽略：message 为空 channelId={}", channelId);
                return;
            }
            String dbgMessageId = firstStr(message, "message_id", "messageId");
            String dbgChatType = firstStr(message, "chat_type", "chatType");
            String dbgMsgType = firstStr(message, "message_type", "messageType");
            log.debug("飞书消息接收 channelId={} messageId={} chatType={} msgType={}",
                    channelId, dbgMessageId, dbgChatType, dbgMsgType);
            if (!tryClaimFeishuMessage(channelId, root, message)) {
                log.debug("飞书消息去重拦截 channelId={} messageId={}", channelId, dbgMessageId);
                return;
            }
            JSONObject sender = root.getJSONObject("sender");
            String senderType = firstStr(sender, "sender_type", "senderType");
            // 非用户消息（如应用身份）不处理，避免异常链路下自我触发
            if (StrUtil.isNotBlank(senderType) && !"user".equals(senderType)) {
                log.debug("飞书消息忽略：senderType 非 user channelId={} senderType={}", channelId, senderType);
                return;
            }

            String msgType = firstStr(message, "message_type", "messageType");
            if (!"text".equals(msgType) && !"audio".equals(msgType)) {
                log.debug("飞书消息忽略：仅处理 text/audio channelId={} msgType={}", channelId, msgType);
                sendReplyByJson(channelId, root, "请发送文本或语音消息");
                return;
            }

            boolean inboundText = "text".equals(msgType);
            log.info("飞书客户端上行消息类型 channelId={} messageId={} chatType={} 内容形态={} openApiType={}",
                    channelId, dbgMessageId, dbgChatType, inboundText ? "文字" : "语音", msgType);

            AiExternalChannel ch = externalChannelMapper.selectById(channelId);
            if (ch == null || !"1".equals(ch.getStatus())) {
                return;
            }
            AiAgent agent = agentMapper.selectById(ch.getAgentId());
            if (agent == null || StrUtil.isBlank(agent.getUniqueKey())) {
                sendReplyByJson(channelId, root, "智能体未配置或不存在");
                return;
            }

            FeishuAppConfig feishuCfg = parseFeishuConfig(ch.getConfig());
            if (!shouldHandleMessageForChatScope(channelId, message, feishuCfg)) {
                // 群聊且未 @ 本机器人等：静默忽略（常见于「获取群内所有消息」权限）
                log.debug("飞书消息忽略：聊天范围校验未通过 channelId={} messageId={} chatType={}",
                        channelId, dbgMessageId, dbgChatType);
                return;
            }

            String openId = resolveOpenId(root);
            String chatId = StrUtil.blankToDefault(firstStr(message, "chat_id", "chatId"), "");
            if (StrUtil.isBlank(openId)) {
                log.debug("飞书消息忽略：openId 为空 channelId={} messageId={}", channelId, dbgMessageId);
                sendReplyByJson(channelId, root, "无法识别发送者");
                return;
            }

            String trimmed;
            if ("text".equals(msgType)) {
                String contentJson = firstStr(message, "content");
                String text = JSONUtil.parseObj(contentJson).getStr("text");
                if (StrUtil.isBlank(text)) {
                    sendReplyByJson(channelId, root, "无法解析文本内容");
                    return;
                }
                trimmed = text.trim();
                log.info("飞书文字入参 channelId={} messageId={} 字符数={} 预览={}", channelId, dbgMessageId,
                        trimmed.length(),
                        trimmed.length() > 120 ? StrUtil.subPre(trimmed, 120) + "…" : trimmed);
            } else {
                String contentJson = firstStr(message, "content");
                JSONObject audioObj = JSONUtil.parseObj(contentJson);
                String fileKey = firstStr(audioObj, "file_key", "fileKey");
                if (StrUtil.isBlank(fileKey)) {
                    sendReplyByJson(channelId, root, "无法解析语音附件");
                    return;
                }
                String messageIdForRes = firstStr(message, "message_id", "messageId");
                if (StrUtil.isBlank(messageIdForRes)) {
                    sendReplyByJson(channelId, root, "无法解析消息标识，请重试");
                    return;
                }
                if (feishuCfg == null || StrUtil.isBlank(feishuCfg.getAppId()) || StrUtil.isBlank(feishuCfg.getAppSecret())) {
                    sendReplyByJson(channelId, root, "飞书渠道应用凭据未配置");
                    return;
                }
                SpeechToTextModel stt = modelManager.getSpeechToTextModelIfAvailable();
                if (stt == null) {
                    sendReplyByJson(channelId, root, "未配置语音转文字模型：请在「模型管理」中新增模型类型为语音转文字（speech2text）并开启");
                    return;
                }
                byte[] audioBytes = downloadFeishuMessageAudio(feishuCfg.getAppId(), feishuCfg.getAppSecret(),
                        messageIdForRes, fileKey);
                if (audioBytes == null || audioBytes.length == 0) {
                    sendReplyByJson(channelId, root, "下载语音失败，请检查应用是否具备获取消息与资源权限后重试");
                    return;
                }
                log.info("飞书语音入参 channelId={} messageId={} fileKey={} 音频字节数={}", channelId, messageIdForRes,
                        fileKey, audioBytes.length);
                String filename = "feishu-audio.m4a";
                try {
                    trimmed = stt.transcribe(audioBytes, filename).trim();
                } catch (Exception e) {
                    log.warn("飞书语音转文字失败 channelId={}", channelId, e);
                    sendReplyByJson(channelId, root, "语音转文字失败，请稍后重试或改用文字输入");
                    return;
                }
                if (StrUtil.isBlank(trimmed)) {
                    sendReplyByJson(channelId, root, "未识别到语音内容");
                    return;
                }
                log.info("飞书语音转写为文字 channelId={} messageId={} 字符数={} 预览={}", channelId, messageIdForRes,
                        trimmed.length(),
                        trimmed.length() > 120 ? StrUtil.subPre(trimmed, 120) + "…" : trimmed);
            }

            Long rawMappedSessionId = findSessionId(channelId, openId, chatId);
            Long sessionIdForChat = resolveFeishuMappedSession(rawMappedSessionId, agent.getId(), channelId, openId,
                    chatId);
            AiExternalChannelSession mappingRow = feishuKbSelectionService.findMapping(channelId, openId, chatId);

            List<Long> cmdIds = feishuKbSelectionService.parseKbCommandLine(trimmed);
            if (cmdIds != null) {
                List<Long> ok = feishuKbSelectionService.validateAndSaveSelection(channelId, openId, chatId, agent, cmdIds);
                if (ok == null) {
                    sendReplyByJson(channelId, root, "知识库 ID 无效，请对照卡片或列表中的知识库 ID 发送，例如：kb:123456");
                    return;
                }
                sendReplyByJson(channelId, root, "已选择知识库，请直接输入问题。");
                return;
            }

            FeishuKbSelectionService.KbPickerKeywordIntent pickerIntent = feishuKbSelectionService.resolveKbPickerKeywordIntent(trimmed);
            if (pickerIntent != FeishuKbSelectionService.KbPickerKeywordIntent.NONE) {
                List<AiKnowledge> kbsForKeyword = feishuKbSelectionService.listParentKbBoundToAgent(agent);
                if (CollUtil.isEmpty(kbsForKeyword)) {
                    sendReplyByJson(channelId, root, "当前智能体未绑定知识库。");
                    return;
                }
                if (pickerIntent == FeishuKbSelectionService.KbPickerKeywordIntent.RESET_AND_SHOW) {
                    feishuKbSelectionService.clearSelectedKnowledge(channelId, openId, chatId);
                }
                AiExternalChannelSession rowForPicker = feishuKbSelectionService.findMapping(channelId, openId, chatId);
                List<Long> selForCard = feishuKbSelectionService.readSelectedIds(rowForPicker);
                sendKbPicker(channelId, root, kbsForKeyword, selForCard);
                return;
            }

            List<AiKnowledge> agentKbs = feishuKbSelectionService.listParentKbBoundToAgent(agent);
            if (CollUtil.isNotEmpty(agentKbs)) {
                List<Long> sel = feishuKbSelectionService.readSelectedIds(mappingRow);
                if (CollUtil.isEmpty(sel)) {
                    sendKbPicker(channelId, root, agentKbs, null);
                    return;
                }
            }

            ChatRequest req = new ChatRequest();
            req.setUniqueKey(agent.getUniqueKey());
            req.setMessage(trimmed);
            Optional<String> menuOperator = feishuOperatorProfileCache.findMenuOperatorName(channelId, openId);
            String operatorName = menuOperator.orElse(null);
            if (StrUtil.isBlank(operatorName)) {
                operatorName = tryPickSenderDisplayName(root);
            }
            if (StrUtil.isBlank(operatorName)) {
                operatorName = resolveOperatorNameByOpenId(channelId, feishuCfg, openId);
            }
            if (StrUtil.isBlank(operatorName)) {
                String unionId = resolveUnionId(root);
                if (StrUtil.isNotBlank(unionId)) {
                    operatorName = resolveOperatorNameByUnionId(channelId, feishuCfg, unionId, openId);
                }
            }
            String externalUserKey = StrUtil.isNotBlank(operatorName) ? operatorName : openId;
            req.setTitle(StrUtil.isNotBlank(operatorName) ? operatorName + "的飞书会话" : FEISHU_DEFAULT_SESSION_TITLE);
            req.setEnableWebSearch("1".equals(ch.getWebSearchEnabled()));
            req.setExternalUserKey(externalUserKey);
            req.setExternalChannelType("feishu");
            if (sessionIdForChat == null) {
                sessionIdForChat = resolveLatestSessionIdForFeishuUser(agent.getId(), externalUserKey, openId);
            }
            req.setSessionId(sessionIdForChat);
            List<Long> selIds = feishuKbSelectionService.readSelectedIds(mappingRow);
            if (CollUtil.isNotEmpty(selIds)) {
                req.setSelectedKnowledgeIds(selIds);
            } else if (StrUtil.isNotBlank(agent.getKnowIds())) {
                List<Long> fallbackKb = feishuKbSelectionService.listRawAgentKnowledgeIds(agent);
                if (CollUtil.isNotEmpty(fallbackKb)) {
                    req.setSelectedKnowledgeIds(fallbackKb);
                }
            }

            boolean streamEnabled = feishuCfg == null || feishuCfg.getStreamReplyEnabled() == null
                    || Boolean.TRUE.equals(feishuCfg.getStreamReplyEnabled());
            if (streamEnabled && feishuCfg != null) {
                runStreamFeishuReplyWithStaleRetry(channelId, root, feishuCfg, req, agent.getId(), openId, chatId,
                        rawMappedSessionId);
            } else {
                try {
                    sendReplyByJson(channelId, root, FEISHU_PENDING_REPLY_TEXT);
                    pendingSent = true;
                } catch (Exception e) {
                    log.debug("飞书发送占位消息失败（忽略，继续生成）channelId={} : {}", channelId, e.getMessage());
                }

                String reply;
                try {
                    reply = collectStreamChat(req);
                } catch (RuntimeException ex) {
                    if (rawMappedSessionId != null && isStaleSessionError(ex)) {
                        log.debug("飞书会话映射失效，已清除 session_id 并重试 channelId={} oldSessionId={}", channelId,
                                rawMappedSessionId);
                        clearSessionIdInFeishuMapping(channelId, openId, chatId);
                        req.setSessionId(null);
                        reply = collectStreamChat(req);
                    } else if (req.getSessionId() != null && isContextOverflowError(ex)) {
                        log.info("飞书会话上下文超限，已切换为新会话重试 channelId={} oldSessionId={}", channelId,
                                req.getSessionId());
                        clearSessionIdInFeishuMapping(channelId, openId, chatId);
                        req.setSessionId(null);
                        reply = collectStreamChat(req);
                    } else {
                        throw ex;
                    }
                }
                if (StrUtil.isBlank(reply)) {
                    sendReplyByJson(channelId, root, "暂无回复");
                    return;
                }
                Long sid = resolveLatestSessionIdForFeishuUser(agent.getId(), req.getExternalUserKey(), openId);
                upsertSessionMapping(channelId, openId, chatId, sid);
                sendReplyByJson(channelId, root, reply, req);
            }
        } catch (Exception e) {
            log.error("飞书消息处理失败 channelId={}", channelId, e);
            if (pendingSent && root != null) {
                try {
                    sendReplyByJson(channelId, root, "抱歉，处理失败，请稍后重试。");
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static boolean isStaleSessionError(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String m = t.getMessage();
            if (m != null && m.contains("会话不存在或不属于该智能体")) {
                return true;
            }
        }
        return false;
    }

    /** 上下文过长导致模型拒绝时，切换为新会话重试。 */
    private static boolean isContextOverflowError(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String m = t.getMessage();
            if (StrUtil.isBlank(m)) {
                continue;
            }
            String s = m.toLowerCase();
            if (s.contains("maximum context length")
                    || s.contains("context length exceeded")
                    || s.contains("prompt is too long")
                    || s.contains("too many tokens")
                    || s.contains("token limit")
                    || s.contains("上下文")
                    || s.contains("超出")
                    || s.contains("长度限制")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCardKitEarlyFinishError(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof FeishuCardKitEarlyFinishException) {
                return true;
            }
        }
        return false;
    }

    /** 仅用于中断流式并进入同卡定稿收尾（非业务错误）。 */
    private static final class FeishuCardKitEarlyFinishException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private FeishuCardKitEarlyFinishException() {
            super("feishu-cardkit-early-finish");
        }
    }

    /**
     * @return true 表示本条消息首次进入处理；false 表示重复推送（同一条事件）
     */
    private boolean tryClaimFeishuMessage(Long channelId, JSONObject root, JSONObject message) {
        String messageId = firstStr(message, "message_id", "messageId");
        if (StrUtil.isBlank(messageId)) {
            messageId = firstStr(root, "message_id", "messageId");
        }
        if (StrUtil.isBlank(messageId)) {
            return true;
        }
        String createTime = firstStr(message, "create_time", "createTime");
        if (StrUtil.isBlank(createTime)) {
            Object ct = message.get("create_time");
            if (ct == null) {
                ct = message.get("createTime");
            }
            if (ct != null) {
                createTime = String.valueOf(ct);
            }
        }
        long now = System.currentTimeMillis();

        if (StrUtil.isNotBlank(createTime)) {
            String key = channelId + ":" + messageId + ":" + createTime;
            Long prev = processedFeishuMessageIds.putIfAbsent(key, now);
            if (prev != null) {
                log.debug("忽略重复飞书消息推送 channelId={} messageId={} createTime={}", channelId, messageId, createTime);
                return false;
            }
        } else {
            String key = channelId + ":" + messageId;
            Long prev = processedFeishuMessageIds.get(key);
            if (prev != null && now - prev < FEISHU_MSG_DEDUP_SHORT_MS) {
                log.debug("忽略重复飞书消息推送 channelId={} messageId={} (短窗口)", channelId, messageId);
                return false;
            }
            processedFeishuMessageIds.put(key, now);
        }

        if (processedFeishuMessageIds.size() > FEISHU_MSG_DEDUP_MAX) {
            pruneProcessedFeishuMessageIds(now);
        }
        return true;
    }

    private void pruneProcessedFeishuMessageIds(long now) {
        processedFeishuMessageIds.entrySet().removeIf(e -> now - e.getValue() > FEISHU_MSG_DEDUP_TTL_MS);
    }

    /**
     * 单聊：处理用户消息。群聊：仅在 @ 到本机器人时处理，避免开通「获取群内所有消息」后对每条消息都自动回复。
     */
    private boolean shouldHandleMessageForChatScope(Long channelId, JSONObject message, FeishuAppConfig cfg) {
        String chatType = firstStr(message, "chat_type", "chatType");
        if (StrUtil.isBlank(chatType) || "p2p".equals(chatType)) {
            return true;
        }
        String botOpenId = getOrResolveBotOpenId(channelId, cfg);
        if (StrUtil.isBlank(botOpenId)) {
            log.debug("飞书群聊忽略：botOpenId 为空 channelId={}", channelId);
            return false;
        }
        JSONArray mentions = message.getJSONArray("mentions");
        if (mentions == null || mentions.isEmpty()) {
            log.debug("飞书群聊忽略：mentions 为空 channelId={} chatType={}", channelId, chatType);
            return false;
        }
        log.debug("飞书群聊 @ 校验 channelId={} botOpenId={} mentionCount={}", channelId, botOpenId, mentions.size());
        for (int i = 0; i < mentions.size(); i++) {
            JSONObject m = mentions.getJSONObject(i);
            if (m == null) {
                continue;
            }
            String oid = firstStr(m, "open_id", "openId");
            if (StrUtil.isBlank(oid)) {
                oid = m.getStr("id");
            }
            if (botOpenId.equals(oid)) {
                log.debug("飞书群聊 @ 校验通过 channelId={} mentionOpenId={}", channelId, oid);
                return true;
            }
        }
        log.debug("飞书群聊忽略：未 @ 当前机器人 channelId={} botOpenId={}", channelId, botOpenId);
        return false;
    }

    private String getOrResolveBotOpenId(Long channelId, FeishuAppConfig cfg) {
        if (cfg == null) {
            return null;
        }
        if (StrUtil.isNotBlank(cfg.getBotOpenId())) {
            return cfg.getBotOpenId().trim();
        }
        String cached = feishuBotOpenIdByChannel.get(channelId);
        if (cached != null) {
            return cached;
        }
        if (feishuBotOpenIdFetchFailed.contains(channelId)) {
            return null;
        }
        synchronized (("feishu-bot-" + channelId).intern()) {
            cached = feishuBotOpenIdByChannel.get(channelId);
            if (cached != null) {
                return cached;
            }
            if (feishuBotOpenIdFetchFailed.contains(channelId)) {
                return null;
            }
            String oid = fetchBotOpenIdFromFeishuApi(cfg.getAppId(), cfg.getAppSecret());
            if (StrUtil.isNotBlank(oid)) {
                feishuBotOpenIdByChannel.put(channelId, oid);
                return oid;
            }
            feishuBotOpenIdFetchFailed.add(channelId);
                log.debug("飞书群聊 @ 校验需要机器人 open_id：自动拉取失败，请在渠道 config 中增加 botOpenId 或检查应用权限 channelId={}", channelId);
            return null;
        }
    }

    private static String fetchBotOpenIdFromFeishuApi(String appId, String appSecret) {
        if (StrUtil.isBlank(appId) || StrUtil.isBlank(appSecret)) {
            return null;
        }
        try {
            String tenantToken = fetchTenantAccessToken(appId, appSecret);
            if (StrUtil.isBlank(tenantToken)) {
                return null;
            }
            String botResp = HttpRequest.get("https://open.feishu.cn/open-apis/bot/v3/info")
                    .header("Authorization", "Bearer " + tenantToken)
                    .execute()
                    .body();
            JSONObject br = JSONUtil.parseObj(botResp);
            Integer bc = br.getInt("code");
            if (bc == null || bc != 0) {
                log.warn("飞书 bot/v3/info 失败: {}", botResp);
                return null;
            }
            JSONObject bot = br.getJSONObject("bot");
            if (bot == null) {
                return null;
            }
            return bot.getStr("open_id");
        } catch (Exception e) {
            log.warn("飞书拉取 bot open_id 异常: {}", e.getMessage());
            return null;
        }
    }

    private String resolveOpenId(JSONObject root) {
        JSONObject sender = root.getJSONObject("sender");
        if (sender == null) {
            return "";
        }
        JSONObject senderId = sender.getJSONObject("sender_id");
        if (senderId == null) {
            senderId = sender.getJSONObject("senderId");
        }
        if (senderId == null) {
            return "";
        }
        return StrUtil.blankToDefault(firstStr(senderId, "open_id", "openId"), "");
    }

    private String resolveUnionId(JSONObject root) {
        JSONObject sender = root != null ? root.getJSONObject("sender") : null;
        if (sender == null) {
            return "";
        }
        JSONObject senderId = sender.getJSONObject("sender_id");
        if (senderId == null) {
            senderId = sender.getJSONObject("senderId");
        }
        if (senderId == null) {
            return "";
        }
        return StrUtil.blankToDefault(firstStr(senderId, "union_id", "unionId"), "");
    }

    /**
     * 部分租户/版本在消息体 sender 上带展示名，可免调通讯录（仍以菜单缓存、通讯录为准顺序在后）。
     */
    private static String tryPickSenderDisplayName(JSONObject root) {
        JSONObject sender = root != null ? root.getJSONObject("sender") : null;
        if (sender == null) {
            return null;
        }
        String n = firstStr(sender, "name", "nickname", "nick_name", "display_name", "displayName", "user_name",
                "userName");
        return StrUtil.isNotBlank(n) ? n.trim() : null;
    }

    private Long findSessionId(Long channelId, String openId, String chatId) {
        AiExternalChannelSession row = sessionMapper.selectOne(
                new LambdaQueryWrapper<AiExternalChannelSession>()
                        .eq(AiExternalChannelSession::getChannelId, channelId)
                        .eq(AiExternalChannelSession::getFeishuOpenId, openId)
                        .eq(AiExternalChannelSession::getChatId, chatId)
                        .last("LIMIT 1"));
        return row != null ? row.getSessionId() : null;
    }

    /**
     * 外部渠道映射的会话若已在管理端删除（软删）、不存在或非当前智能体，则清空映射中的 session_id，
     * 本次问答走「新建会话」，保留同一映射行上的飞书侧知识库选择等数据。
     */
    private Long resolveFeishuMappedSession(Long mappedSessionId, Long agentId, Long channelId, String openId,
            String chatId) {
        if (mappedSessionId == null) {
            return null;
        }
        AiChatSession s = chatSessionMapper.selectById(mappedSessionId);
        if (s == null || (s.getDeleted() != null && s.getDeleted() > 0) || agentId == null
                || !agentId.equals(s.getAgentId())) {
            log.info("飞书：映射 session 已删除或无效，将新建会话 channelId={} mappedSessionId={} agentId={}", channelId,
                    mappedSessionId, agentId);
            clearSessionIdInFeishuMapping(channelId, openId, chatId);
            return null;
        }
        return mappedSessionId;
    }

    private void clearSessionIdInFeishuMapping(Long channelId, String openId, String chatId) {
        AiExternalChannelSession row = sessionMapper.selectOne(
                new LambdaQueryWrapper<AiExternalChannelSession>()
                        .eq(AiExternalChannelSession::getChannelId, channelId)
                        .eq(AiExternalChannelSession::getFeishuOpenId, openId)
                        .eq(AiExternalChannelSession::getChatId, chatId)
                        .last("LIMIT 1"));
        if (row == null) {
            return;
        }
        if (row.getSessionId() == null) {
            return;
        }
        row.setSessionId(null);
        sessionMapper.updateById(row);
    }

    private void upsertSessionMapping(Long channelId, String openId, String chatId, Long sessionId) {
        if (sessionId == null) {
            return;
        }
        AiExternalChannelSession row = sessionMapper.selectOne(
                new LambdaQueryWrapper<AiExternalChannelSession>()
                        .eq(AiExternalChannelSession::getChannelId, channelId)
                        .eq(AiExternalChannelSession::getFeishuOpenId, openId)
                        .eq(AiExternalChannelSession::getChatId, chatId)
                        .last("LIMIT 1"));
        if (row == null) {
            AiExternalChannelSession ins = new AiExternalChannelSession();
            ins.setChannelId(channelId);
            ins.setFeishuOpenId(openId);
            ins.setChatId(chatId);
            ins.setSessionId(sessionId);
            sessionMapper.insert(ins);
        } else {
            Long old = row.getSessionId();
            if (old == null || !sessionId.equals(old)) {
                row.setSessionId(sessionId);
                sessionMapper.updateById(row);
            }
        }
    }

    private String collectStreamChat(ChatRequest req) {
        List<String> parts = aiChatService.streamChat(req)
                .collectList()
                .block(Duration.ofMinutes(10));
        if (parts == null || parts.isEmpty()) {
            return "";
        }
        return String.join("", parts);
    }

    /**
     * 通过「编辑消息」模拟流式：先发 text，再按节流 PUT 更新（单条消息最多编辑 20 次）。
     */
    private void runStreamFeishuReplyWithStaleRetry(Long channelId, JSONObject root, FeishuAppConfig cfg, ChatRequest req,
            Long agentId, String openId, String chatId, Long mappedSessionId) {
        try {
            runStreamFeishuReply(channelId, root, cfg, req, agentId, openId, chatId);
        } catch (RuntimeException ex) {
            if (mappedSessionId != null && isStaleSessionError(ex)) {
                log.debug("飞书流式：会话映射失效，已清除 session_id 并重试 channelId={} oldSessionId={}", channelId,
                        mappedSessionId);
                clearSessionIdInFeishuMapping(channelId, openId, chatId);
                req.setSessionId(null);
                runStreamFeishuReply(channelId, root, cfg, req, agentId, openId, chatId);
            } else if (req.getSessionId() != null && isContextOverflowError(ex)) {
                log.info("飞书流式：检测到会话上下文超限，已切换为新会话重试 channelId={} oldSessionId={}",
                        channelId, req.getSessionId());
                clearSessionIdInFeishuMapping(channelId, openId, chatId);
                req.setSessionId(null);
                runStreamFeishuReply(channelId, root, cfg, req, agentId, openId, chatId);
            } else {
                throw ex;
            }
        }
    }

    private void runStreamFeishuReply(Long channelId, JSONObject root, FeishuAppConfig cfg, ChatRequest req,
            Long agentId, String openId, String chatId) {
        String mode = cfg != null ? cfg.getStreamReplyMode() : null;
        String modeNorm = mode == null ? "" : mode.trim();
        if (modeNorm.isEmpty() || FeishuStreamFormatUtil.MODE_CARD_KIT.equalsIgnoreCase(modeNorm)) {
            runStreamFeishuCardKitReply(channelId, root, cfg, req, agentId, openId, chatId);
            return;
        }
        if (FeishuStreamFormatUtil.MODE_IM_MESSAGE.equalsIgnoreCase(modeNorm)) {
            runStreamFeishuImMessagePatchReply(channelId, root, cfg, req, agentId, openId, chatId);
            return;
        }
        log.debug("飞书 streamReplyMode 未知值 [{}]，已回退为 cardkit", modeNorm);
        runStreamFeishuCardKitReply(channelId, root, cfg, req, agentId, openId, chatId);
    }

    /**
     * CardKit 流式卡片：创建卡片实体 → 发 interactive 引用 → 递增 sequence 更新 markdown 元素 → PATCH 关闭 streaming_mode。
     */
    private void runStreamFeishuCardKitReply(Long channelId, JSONObject root, FeishuAppConfig cfg, ChatRequest req,
            Long agentId, String openId, String chatId) {
        String token = fetchTenantAccessToken(cfg.getAppId(), cfg.getAppSecret());
        if (StrUtil.isBlank(token)) {
            log.debug("飞书 CardKit 流式：tenant_access_token 为空，降级为一次性回复");
            fallbackOneShotFeishuReply(channelId, root, cfg, req, agentId, openId, chatId);
            return;
        }
        String cardId = FeishuCardKitApi.createStreamingCardEntity(token);
        if (StrUtil.isBlank(cardId)) {
            log.debug("飞书 CardKit 流式：创建卡片失败，降级为一次性回复");
            fallbackOneShotFeishuReply(channelId, root, cfg, req, agentId, openId, chatId);
            return;
        }
        FeishuMessagePayload cardPayload = buildInteractiveCardPayload(cardId);
        String messageId = sendMessagePayloadReturnMessageId(channelId, root, cardPayload, cfg);
        if (StrUtil.isBlank(messageId)) {
            log.debug("飞书 CardKit 流式：发送卡片消息失败，降级为一次性回复");
            fallbackOneShotFeishuReply(channelId, root, cfg, req, agentId, openId, chatId);
            return;
        }
        String elementId = FeishuCardKitApi.STREAM_MARKDOWN_ELEMENT_ID;
        AtomicInteger sequence = new AtomicInteger(0);
        StringBuilder acc = new StringBuilder();
        long[] lastPatchAt = { System.currentTimeMillis() };
        int[] lastLen = { 0 };
        FeishuStreamProgressMarkdown progress = new FeishuStreamProgressMarkdown(
                Boolean.TRUE.equals(req.getEnableWebSearch()));
        try {
            aiChatService.streamChatWithMetadata(req)
                    .publishOn(Schedulers.boundedElastic())
                    .doOnNext(ev -> {
                        if (ev == null) {
                            return;
                        }
                        String type = ev.get("eventType");
                        String data = ev.get("data");
                        if ("stage".equals(type)) {
                            progress.applyStageDataJson(data);
                            patchCardKitStreamingMarkdown(token, cardId, elementId, sequence, lastPatchAt, lastLen, acc,
                                    progress, true);
                            return;
                        }
                        if (!"chunk".equals(type)) {
                            return;
                        }
                        String piece = FeishuStreamChunkParser.extractChunkText(data);
                        if (StrUtil.isNotBlank(piece)) {
                            progress.hideAfterFirstLlmChunk();
                        }
                        if (piece != null && !piece.isEmpty()) {
                            acc.append(piece);
                            if (acc.length() >= FEISHU_CARDKIT_EARLY_FINISH_MAX_CHARS) {
                                throw new FeishuCardKitEarlyFinishException();
                            }
                        }
                        patchCardKitStreamingMarkdown(token, cardId, elementId, sequence, lastPatchAt, lastLen, acc,
                                progress, false);
                    })
                    .doOnComplete(() -> {
                        // 单卡定稿：脚注与正文同卡；put 内超长时用 truncateUtf8BytesForCardKitMarkdown 保留「参考文献」后缀。
                        String rawAnswer = acc.toString();
                        String finalText = formatCardMarkdownForFeishu(acc.toString(), req, cfg, true).trim();
                        if (StrUtil.isBlank(finalText)) {
                            finalText = "暂无回复";
                        }
                        boolean putOk = putCardFinalSingleCard(token, cardId, elementId, sequence, finalText,
                                rawAnswer, req, cfg);
                        if (!putOk) {
                            log.warn("飞书 CardKit 定稿更新失败（同卡重试后仍失败） cardId={}", cardId);
                        }
                        FeishuCardKitApi.patchStreamingFinished(token, cardId, sequence.incrementAndGet());
                        Long sid = resolveLatestSessionIdForFeishuUser(agentId, req.getExternalUserKey(), openId);
                        upsertSessionMapping(channelId, openId, chatId, sid);
                    })
                    .doOnError(e -> {
                        if (isCardKitEarlyFinishError(e)) {
                            log.info("飞书 CardKit 流式：达到正文上限，提前收尾定稿 cardId={} chars={}", cardId, acc.length());
                        } else {
                            log.error("飞书 CardKit 流式：模型流异常", e);
                        }
                    })
                    .blockLast(Duration.ofMinutes(10));
        } catch (Exception e) {
            String err = acc.length() > 0 ? formatCardMarkdownForFeishu(acc.toString(), req, cfg, true)
                    : "抱歉，处理失败，请稍后重试。";
            String rawAnswer = acc.toString();
            boolean putErrOk = putCardFinalSingleCard(token, cardId, elementId, sequence, err, rawAnswer, req, cfg);
            if (!putErrOk) {
                log.warn("飞书 CardKit 异常收尾更新失败（同卡重试后仍失败） cardId={}", cardId);
            }
            FeishuCardKitApi.patchStreamingFinished(token, cardId, sequence.incrementAndGet());
            if (isCardKitEarlyFinishError(e)) {
                return;
            }
            if (e instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(e);
        }
    }

    private static boolean hasFeishuServerReferencePayload(ChatRequest req) {
        if (req == null) {
            return false;
        }
        return CollUtil.isNotEmpty(req.getKbRefDocumentIds())
                || FeishuReferenceLinkFormatter.hasValidWebRefs(req.getWebSearchRefs());
    }

    /**
     * 参考文献兜底：CardKit 定稿 {@code put} 失败时单独发一条 post（可点击链接）；正常流式结束不再发第二条。
     *
     * @param afterCardFailure true：卡片未展示完整参考来源时的补充说明
     */
    private void sendFeishuReferencePostMessage(Long channelId, JSONObject root, FeishuAppConfig cfg, ChatRequest req,
            boolean afterCardFailure) {
        if (req == null || cfg == null || root == null) {
            return;
        }
        if (!hasFeishuServerReferencePayload(req)) {
            return;
        }
        String editorBase = resolveEditorBaseUrl(cfg);
        List<String> titles = resolveKbRefTitles(req.getKbRefDocumentIds());
        String footer = FeishuReferenceLinkFormatter.replaceOrAppendLinkedReferences("", req.getKbRefDocumentIds(),
                titles, editorBase, req.getWebSearchRefs());
        if (StrUtil.isBlank(footer)) {
            return;
        }
        String intro = afterCardFailure ? "**（卡片未展示完整参考来源，以下为补充）**\n\n" : "**参考来源**（与网页端一致）\n\n";
        String combined = intro + footer.trim();
        log.info("飞书推送参考文献独立消息 channelId={} afterCardFailure={} kbRefCount={} hasWeb={}", channelId,
                afterCardFailure, CollUtil.size(req.getKbRefDocumentIds()),
                FeishuReferenceLinkFormatter.hasValidWebRefs(req.getWebSearchRefs()));
        try {
            FeishuMessagePayload payload = buildPostPayloadPreferForReferenceMarkdown(combined, cfg);
            sendMessagePayload(channelId, root, payload, cfg);
        } catch (Exception ex) {
            log.warn("飞书参考文献独立消息发送失败 channelId={} : {}", channelId, ex.getMessage());
        }
    }

    /**
     * 参考文献兜底：强制优先 post（可点击超链），不受渠道 {@code richTextEnabled} 关闭影响；
     * 仅当 post 构建失败或超长截断仍超上限时，才降级 {@link #buildFeishuOutgoingPayload}（text 下为标题+裸 URL）。
     */
    private FeishuMessagePayload buildPostPayloadPreferForReferenceMarkdown(String markdown, FeishuAppConfig cfg) {
        final int maxJson = FeishuContentLimits.IM_POST_MESSAGE_CONTENT_JSON_MAX_BYTES;
        String md = markdown == null ? "" : markdown;
        for (int i = 0; i < 6; i++) {
            try {
                String postJson = FeishuMarkdownToPost.toPostContentJson(md);
                int bytes = postJson.getBytes(StandardCharsets.UTF_8).length;
                if (bytes <= maxJson) {
                    return new FeishuMessagePayload("post", postJson);
                }
                int mb = md.getBytes(StandardCharsets.UTF_8).length;
                if (mb <= 400) {
                    break;
                }
                int target = Math.max(400, (int) (mb * (long) maxJson * 8L / 10L / Math.max(bytes, 1)));
                md = FeishuContentLimits.truncateUtf8Bytes(md, target);
            } catch (Exception e) {
                log.debug("参考文献 post 构建失败，降级 text: {}", e.getMessage());
                break;
            }
        }
        return buildFeishuOutgoingPayload(markdown, cfg, null);
    }

    /**
     * CardKit 流式：拼顶部进度条 + 正文，按频率或 force 更新元素。
     */
    private void patchCardKitStreamingMarkdown(String token, String cardId, String elementId, AtomicInteger sequence,
            long[] lastPatchAt, int[] lastLen, StringBuilder acc, FeishuStreamProgressMarkdown progress, boolean force) {
        String banner = progress.toBannerMarkdown().trim();
        String body = FeishuStreamFormatUtil.forCardKitStreamingIntermediate(acc.toString());
        String md = StrUtil.isBlank(banner) ? body : banner + "\n\n" + body;
        md = FeishuContentLimits.truncateUtf8Bytes(md, FeishuContentLimits.CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES);
        long now = System.currentTimeMillis();
        boolean timeOk = (now - lastPatchAt[0] >= FEISHU_CARDKIT_PATCH_INTERVAL_MS);
        boolean sizeOk = (acc.length() - lastLen[0] >= FEISHU_CARDKIT_PATCH_CHAR_STEP);
        if (force || timeOk || sizeOk) {
            FeishuCardKitApi.putMarkdownElementContent(token, cardId, elementId, md, sequence.incrementAndGet());
            lastPatchAt[0] = now;
            lastLen[0] = acc.length();
        }
    }

    private void fallbackOneShotFeishuReply(Long channelId, JSONObject root, FeishuAppConfig cfg, ChatRequest req,
            Long agentId, String openId, String chatId) {
        String reply = collectStreamChat(req);
        if (StrUtil.isNotBlank(reply)) {
            sendReplyByJson(channelId, root, reply, req);
            Long sid = resolveLatestSessionIdForFeishuUser(agentId, req.getExternalUserKey(), openId);
            upsertSessionMapping(channelId, openId, chatId, sid);
        } else {
            sendReplyByJson(channelId, root, "暂无回复");
        }
    }

    private static FeishuMessagePayload buildInteractiveCardPayload(String cardId) {
        String content = JSONUtil.createObj()
                .set("type", "card")
                .set("data", JSONUtil.createObj().set("card_id", cardId))
                .toString();
        return new FeishuMessagePayload("interactive", content);
    }

    /**
     * 通过「编辑 text 消息」模拟流式（单条消息最多编辑约 20 次）。
     */
    private void runStreamFeishuImMessagePatchReply(Long channelId, JSONObject root, FeishuAppConfig cfg,
            ChatRequest req, Long agentId, String openId, String chatId) {
        FeishuMessagePayload initial = new FeishuMessagePayload(MsgTypeEnum.MSG_TYPE_TEXT.getValue(),
                buildFeishuTextMessageContent(FEISHU_PENDING_REPLY_TEXT));
        String messageId = sendMessagePayloadReturnMessageId(channelId, root, initial, cfg);
        if (StrUtil.isBlank(messageId)) {
            log.debug("飞书流式：未拿到 message_id，降级为一次性回复");
            String reply = collectStreamChat(req);
            if (StrUtil.isNotBlank(reply)) {
                sendReplyByJson(channelId, root, reply, req);
                Long sid = resolveLatestSessionIdForFeishuUser(agentId, req.getExternalUserKey(), openId);
                upsertSessionMapping(channelId, openId, chatId, sid);
            } else {
                sendReplyByJson(channelId, root, "暂无回复");
            }
            return;
        }
        StringBuilder acc = new StringBuilder();
        AtomicInteger patchCount = new AtomicInteger(0);
        long[] lastPatchAt = { System.currentTimeMillis() };
        int[] lastLen = { 0 };
        FeishuStreamProgressMarkdown progress = new FeishuStreamProgressMarkdown(
                Boolean.TRUE.equals(req.getEnableWebSearch()));
        try {
            aiChatService.streamChatWithMetadata(req)
                    .publishOn(Schedulers.boundedElastic())
                    .doOnNext(ev -> {
                        if (ev == null) {
                            return;
                        }
                        String type = ev.get("eventType");
                        String data = ev.get("data");
                        if ("stage".equals(type)) {
                            progress.applyStageDataJson(data);
                            int n = patchCount.get();
                            if (n < FEISHU_STREAM_MAX_INTERMEDIATE_PATCH) {
                                patchFeishuMessageText(messageId, mergeProgressAndAnswer(progress, acc.toString()), cfg,
                                        req, false);
                                patchCount.incrementAndGet();
                                lastPatchAt[0] = System.currentTimeMillis();
                                lastLen[0] = acc.length();
                            }
                            return;
                        }
                        if (!"chunk".equals(type)) {
                            return;
                        }
                        String piece = FeishuStreamChunkParser.extractChunkText(data);
                        if (StrUtil.isNotBlank(piece)) {
                            progress.hideAfterFirstLlmChunk();
                        }
                        if (piece != null && !piece.isEmpty()) {
                            acc.append(piece);
                        }
                        long now = System.currentTimeMillis();
                        int n = patchCount.get();
                        if (n >= FEISHU_STREAM_MAX_INTERMEDIATE_PATCH) {
                            return;
                        }
                        boolean timeOk = (now - lastPatchAt[0] >= FEISHU_STREAM_PATCH_INTERVAL_MS);
                        boolean sizeOk = (acc.length() - lastLen[0] >= FEISHU_STREAM_PATCH_CHAR_STEP);
                        if (timeOk || sizeOk) {
                            patchFeishuMessageText(messageId, mergeProgressAndAnswer(progress, acc.toString()), cfg, req,
                                    false);
                            patchCount.incrementAndGet();
                            lastPatchAt[0] = now;
                            lastLen[0] = acc.length();
                        }
                    })
                    .doOnComplete(() -> {
                        String finalText = acc.toString().trim();
                        if (StrUtil.isBlank(finalText)) {
                            finalText = "暂无回复";
                        }
                        patchFeishuMessageText(messageId, finalText, cfg, req, true);
                        Long sid = resolveLatestSessionIdForFeishuUser(agentId, req.getExternalUserKey(), openId);
                        upsertSessionMapping(channelId, openId, chatId, sid);
                    })
                    .doOnError(e -> log.error("飞书流式：模型流异常", e))
                    .blockLast(Duration.ofMinutes(10));
        } catch (Exception e) {
            patchFeishuMessageText(messageId,
                    acc.length() > 0 ? acc.toString() : "抱歉，处理失败，请稍后重试。", cfg, req, true);
            if (e instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(e);
        }
    }

    private String sendMessagePayloadReturnMessageId(Long channelId, JSONObject eventRoot, FeishuMessagePayload payload,
            FeishuAppConfig cfg) {
        JSONObject message = eventRoot.getJSONObject("message");
        if (message == null) {
            return null;
        }
        Client client = new Client.Builder(cfg.getAppId(), cfg.getAppSecret()).build();
        try {
            String chatType = firstStr(message, "chat_type", "chatType");
            if ("p2p".equals(chatType)) {
                CreateMessageReq req = CreateMessageReq.newBuilder()
                        .receiveIdType(ReceiveIdTypeEnum.CHAT_ID.getValue())
                        .createMessageReqBody(CreateMessageReqBody.newBuilder()
                                .receiveId(firstStr(message, "chat_id", "chatId"))
                                .msgType(payload.msgType())
                                .content(payload.content())
                                .build())
                        .build();
                CreateMessageResp resp = client.im().message().create(req);
                if (resp.getCode() != 0) {
                    log.warn("飞书单聊发送失败: {}", Jsons.DEFAULT.toJson(resp));
                    return null;
                }
                return extractMessageIdFromSdkData(resp.getData());
            }
            ReplyMessageReq req = ReplyMessageReq.newBuilder()
                    .messageId(firstStr(message, "message_id", "messageId"))
                    .replyMessageReqBody(ReplyMessageReqBody.newBuilder()
                            .content(payload.content())
                            .msgType(payload.msgType())
                            .build())
                    .build();
            ReplyMessageResp resp = client.im().message().reply(req);
            if (resp.getCode() != 0) {
                log.warn("飞书群聊回复失败: {}", Jsons.DEFAULT.toJson(resp));
                return null;
            }
            return extractMessageIdFromSdkData(resp.getData());
        } catch (Exception e) {
            log.error("飞书发消息异常", e);
            return null;
        }
    }

    private static String extractMessageIdFromSdkData(Object data) {
        if (data == null) {
            return null;
        }
        try {
            String json = Jsons.DEFAULT.toJson(data);
            JSONObject o = JSONUtil.parseObj(json);
            String id = o.getStr("message_id");
            if (StrUtil.isBlank(id)) {
                id = o.getStr("messageId");
            }
            return StrUtil.blankToDefault(id, null);
        } catch (Exception e) {
            return null;
        }
    }

    private static String mergeProgressAndAnswer(FeishuStreamProgressMarkdown progress, String accText) {
        if (progress == null) {
            return accText != null ? accText : "";
        }
        String banner = progress.toBannerMarkdown().trim();
        String body = accText != null ? accText : "";
        if (StrUtil.isBlank(banner)) {
            return body;
        }
        if (StrUtil.isBlank(body)) {
            return banner;
        }
        return banner + "\n\n" + body;
    }

    /**
     * 单卡定稿写入：优先完整正文+脚注；失败时在同卡重试「压缩正文保脚注」，再失败则「仅参考文献」。
     */
    private boolean putCardFinalSingleCard(String token, String cardId, String elementId, AtomicInteger sequence,
            String preferredFinalText, String rawAnswer, ChatRequest req, FeishuAppConfig cfg) {
        int seq1 = sequence.incrementAndGet();
        if (FeishuCardKitApi.putMarkdownElementContent(token, cardId, elementId, preferredFinalText, seq1)) {
            return true;
        }
        String compact = buildCompactCardFinalMarkdown(rawAnswer, req, cfg);
        if (StrUtil.isNotBlank(compact)) {
            int seq2 = sequence.incrementAndGet();
            if (FeishuCardKitApi.putMarkdownElementContent(token, cardId, elementId, compact, seq2)) {
                log.info("飞书 CardKit 定稿同卡重试成功（压缩正文并保留参考文献） cardId={} seq={}", cardId, seq2);
                return true;
            }
        }
        String refsOnly = buildReferenceOnlyFooter(req, cfg);
        if (StrUtil.isNotBlank(refsOnly)) {
            int seq3 = sequence.incrementAndGet();
            if (FeishuCardKitApi.putMarkdownElementContent(token, cardId, elementId, refsOnly, seq3)) {
                log.info("飞书 CardKit 定稿同卡重试成功（仅参考文献） cardId={} seq={}", cardId, seq3);
                return true;
            }
        }
        return false;
    }

    /** 为脚注留更多空间：正文按目标上限截断，再拼服务端参考文献后缀。 */
    private String buildCompactCardFinalMarkdown(String rawAnswer, ChatRequest req, FeishuAppConfig cfg) {
        String footer = buildReferenceOnlyFooter(req, cfg);
        if (StrUtil.isBlank(footer)) {
            return StrUtil.isBlank(rawAnswer) ? null
                    : FeishuContentLimits.truncateUtf8Bytes(rawAnswer,
                            FeishuContentLimits.cardMarkdownModelBodyTargetMaxUtf8Bytes());
        }
        String body = FeishuReplyReferenceStripper.strip(StrUtil.nullToEmpty(rawAnswer)).trim();
        return FeishuContentLimits.truncateUtf8BytesKeepingSuffix(
                body,
                footer,
                FeishuContentLimits.CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES);
    }

    /** 仅构造服务端参考文献后缀（无正文），用于同卡兜底。 */
    private String buildReferenceOnlyFooter(ChatRequest req, FeishuAppConfig cfg) {
        if (req == null) {
            return null;
        }
        if (CollUtil.isEmpty(req.getKbRefDocumentIds()) && !FeishuReferenceLinkFormatter.hasValidWebRefs(req.getWebSearchRefs())) {
            return null;
        }
        String editorBase = resolveEditorBaseUrl(cfg);
        List<String> titles = resolveKbRefTitles(req.getKbRefDocumentIds());
        return FeishuReferenceLinkFormatter.replaceOrAppendLinkedReferences("",
                req.getKbRefDocumentIds(), titles, editorBase, req.getWebSearchRefs());
    }

    private void patchFeishuMessageText(String messageId, String plain, FeishuAppConfig cfg, ChatRequest chatReq) {
        patchFeishuMessageText(messageId, plain, cfg, chatReq, true);
    }

    private void patchFeishuMessageText(String messageId, String plain, FeishuAppConfig cfg, ChatRequest chatReq,
            boolean appendRefFooter) {
        if (StrUtil.isBlank(messageId) || cfg == null) {
            return;
        }
        String token = fetchTenantAccessToken(cfg.getAppId(), cfg.getAppSecret());
        if (StrUtil.isBlank(token)) {
            log.debug("飞书流式：tenant_access_token 为空，跳过编辑消息");
            return;
        }
        List<String> titles = null;
        if (chatReq != null && CollUtil.isNotEmpty(chatReq.getKbRefDocumentIds())) {
            titles = resolveKbRefTitles(chatReq.getKbRefDocumentIds());
        }
        String editorBase = resolveEditorBaseUrl(cfg);
        String md = FeishuStreamFormatUtil.prepareFeishuMarkdown(plain,
                chatReq != null ? chatReq.getKbRefDocumentIds() : null, editorBase, titles, appendRefFooter,
                chatReq != null ? chatReq.getWebSearchRefs() : null);
        int cardMax = FeishuContentLimits.CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES;
        if (md.getBytes(StandardCharsets.UTF_8).length > cardMax) {
            if (appendRefFooter && chatReq != null) {
                String footer = FeishuReferenceLinkFormatter.replaceOrAppendLinkedReferences("",
                        chatReq.getKbRefDocumentIds(), titles, editorBase, chatReq.getWebSearchRefs());
                if (StrUtil.isNotBlank(footer)) {
                    String bodyOnly = FeishuStreamFormatUtil.prepareFeishuMarkdown(plain,
                            chatReq.getKbRefDocumentIds(), editorBase, titles, false, null);
                    md = FeishuContentLimits.truncateUtf8BytesKeepingSuffix(bodyOnly, footer, cardMax);
                } else {
                    md = FeishuContentLimits.truncateUtf8Bytes(md, cardMax);
                }
            } else {
                md = FeishuContentLimits.truncateUtf8Bytes(md, cardMax);
            }
        }
        md = FeishuStreamFormatUtil.toCardContent(md, FeishuStreamFormatUtil.MODE_IM_MESSAGE);
        String content = buildFeishuTextMessageContent(md);
        String body = JSONUtil.createObj()
                .set("msg_type", "text")
                .set("content", content)
                .toString();
        try {
            String resp = HttpRequest.put("https://open.feishu.cn/open-apis/im/v1/messages/" + messageId)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body(body)
                    .execute()
                    .body();
            JSONObject r = JSONUtil.parseObj(resp);
            Integer c = r.getInt("code");
            if (c == null || c != 0) {
                log.warn("飞书编辑消息失败 messageId={} body={}", messageId, resp);
            }
        } catch (Exception e) {
            log.warn("飞书编辑消息异常 messageId={} : {}", messageId, e.getMessage());
        }
    }

    /**
     * 下载飞书消息中的语音等资源（参见开放平台「获取消息中的资源文件」，语音使用 type=file）。
     */
    private static byte[] downloadFeishuMessageAudio(String appId, String appSecret, String messageId, String fileKey) {
        String token = fetchTenantAccessToken(appId, appSecret);
        if (StrUtil.isBlank(token)) {
            return null;
        }
        try {
            String url = "https://open.feishu.cn/open-apis/im/v1/messages/" + messageId + "/resources/" + fileKey
                    + "?type=file";
            HttpResponse resp = HttpRequest.get(url)
                    .header("Authorization", "Bearer " + token)
                    .timeout(120_000)
                    .execute();
            if (!resp.isOk()) {
                log.warn("飞书下载语音资源失败 HTTP {} : {}", resp.getStatus(), StrUtil.subPre(resp.body(), 500));
                return null;
            }
            return resp.bodyBytes();
        } catch (Exception e) {
            log.warn("飞书下载语音资源异常: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 兜底：菜单缓存未命中时，按 open_id 调通讯录「获取用户」接口解析展示名。
     * 路径中的 user_id 需 URL 编码；失败打 WARN（常见 41050：用户不在应用通讯录可见范围，需在开放平台配置权限范围）。
     *
     * @see <a href="https://open.feishu.cn/document/server-docs/contact-v3/user/get">获取单个用户信息</a>
     */
    private String resolveOperatorNameByOpenId(Long channelId, FeishuAppConfig cfg, String openId) {
        return fetchFeishuContactUserDisplayName(channelId, cfg, openId, "open_id", openId);
    }

    /** open_id 拉取失败时，用消息体中的 union_id 再试一次（同一用户、部分权限场景下可能更易命中）。 */
    private String resolveOperatorNameByUnionId(Long channelId, FeishuAppConfig cfg, String unionId, String openIdForCache) {
        return fetchFeishuContactUserDisplayName(channelId, cfg, unionId, "union_id", openIdForCache);
    }

    private static String encodeFeishuContactUserIdPath(String userIdRaw) {
        if (StrUtil.isBlank(userIdRaw)) {
            return "";
        }
        return URLEncoder.encode(userIdRaw.trim(), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String pickContactUserDisplayName(JSONObject user) {
        if (user == null) {
            return null;
        }
        String n = firstStr(user, "name", "nickname", "en_name", "enName");
        return StrUtil.isNotBlank(n) ? n.trim() : null;
    }

    /**
     * @param openIdForCache 写入 {@link FeishuOperatorProfileCache} 的 key（与后续消息中的 open_id 一致）
     */
    private String fetchFeishuContactUserDisplayName(Long channelId, FeishuAppConfig cfg, String userIdRaw,
            String userIdType, String openIdForCache) {
        if (cfg == null || StrUtil.isBlank(cfg.getAppId()) || StrUtil.isBlank(cfg.getAppSecret())
                || StrUtil.isBlank(userIdRaw) || StrUtil.isBlank(userIdType)) {
            return null;
        }
        String token = fetchTenantAccessToken(cfg.getAppId(), cfg.getAppSecret());
        if (StrUtil.isBlank(token)) {
            return null;
        }
        String encoded = encodeFeishuContactUserIdPath(userIdRaw);
        if (StrUtil.isBlank(encoded)) {
            return null;
        }
        try {
            // 显式声明姓名相关字段；未传 fields 时，飞书常仅返回 open_id/union_id 等最小字段集。
            String fields = URLEncoder.encode("name,en_name,nickname", StandardCharsets.UTF_8);
            String url = "https://open.feishu.cn/open-apis/contact/v3/users/" + encoded
                    + "?user_id_type=" + userIdType + "&fields=" + fields;
            String resp = HttpRequest.get(url)
                    .header("Authorization", "Bearer " + token)
                    .timeout(6_000)
                    .execute()
                    .body();
            JSONObject body = JSONUtil.parseObj(resp);
            Integer code = body.getInt("code");
            if (code == null || code != 0) {
                log.warn("飞书通讯录查询用户姓名失败 channelId={} userIdType={} code={} msg={} bodyPrefix={}",
                        channelId, userIdType, code, body.getStr("msg"), StrUtil.subPre(resp, 480));
                return null;
            }
            JSONObject data = body.getJSONObject("data");
            JSONObject user = data != null ? data.getJSONObject("user") : null;
            String resolved = pickContactUserDisplayName(user);
            if (StrUtil.isBlank(resolved)) {
                log.warn("飞书通讯录返回用户但无可用姓名 channelId={} userIdType={} hint={} bodyPrefix={}", channelId, userIdType,
                        "请确认应用具备 contact:user.base:readonly 且可用范围覆盖该用户", StrUtil.subPre(resp, 400));
                return null;
            }
            if (StrUtil.isNotBlank(openIdForCache)) {
                feishuOperatorProfileCache.rememberOperatorName(channelId, openIdForCache.trim(), resolved);
            }
            return resolved;
        } catch (Exception e) {
            log.warn("飞书通讯录查询用户姓名异常 channelId={} userIdType={} : {}", channelId, userIdType, e.getMessage());
            return null;
        }
    }

    private static String fetchTenantAccessToken(String appId, String appSecret) {
        if (StrUtil.isBlank(appId) || StrUtil.isBlank(appSecret)) {
            return null;
        }
        try {
            String tokenBody = JSONUtil.createObj()
                    .set("app_id", appId)
                    .set("app_secret", appSecret)
                    .toString();
            String tokenResp = HttpRequest.post("https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal")
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body(tokenBody)
                    .execute()
                    .body();
            JSONObject tr = JSONUtil.parseObj(tokenResp);
            Integer tc = tr.getInt("code");
            if (tc == null || tc != 0) {
                log.warn("飞书 tenant_access_token 失败: {}", tokenResp);
                return null;
            }
            return tr.getStr("tenant_access_token");
        } catch (Exception e) {
            log.warn("飞书 tenant_access_token 异常: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 取该用户在智能体下最近一条会话：优先按当前入库用的 user_key（飞书菜单缓存的 operator_name 或 open_id），
     * 再回退 open_id，避免改名后与历史 open_id 会话脱节。
     */
    private Long resolveLatestSessionIdForFeishuUser(Long agentId, String sessionUserKey, String feishuOpenId) {
        if (agentId == null) {
            return null;
        }
        Long id = selectLatestSessionIdByUserKey(agentId, sessionUserKey);
        if (id != null) {
            return id;
        }
        if (StrUtil.isNotBlank(feishuOpenId) && !feishuOpenId.equals(sessionUserKey)) {
            return selectLatestSessionIdByUserKey(agentId, feishuOpenId);
        }
        return null;
    }

    private Long selectLatestSessionIdByUserKey(Long agentId, String userKey) {
        if (StrUtil.isBlank(userKey)) {
            return null;
        }
        AiChatSession s = chatSessionMapper.selectOne(
                new LambdaQueryWrapper<AiChatSession>()
                        .eq(AiChatSession::getAgentId, agentId)
                        .eq(AiChatSession::getUserKey, userKey)
                        .and(w -> w.isNull(AiChatSession::getDeleted).or().eq(AiChatSession::getDeleted, 0L))
                        .orderByDesc(AiChatSession::getId)
                        .last("LIMIT 1"));
        return s != null ? s.getId() : null;
    }

    /**
     * @param selectedKbIds 当前会话已选知识库（一级父节点 ID），用于卡片多选回显；可为 null。
     */
    private void sendKbPicker(Long channelId, JSONObject root, List<AiKnowledge> kbs, List<Long> selectedKbIds) {
        FeishuAppConfig cfg = parseFeishuConfig(externalChannelMapper.selectById(channelId).getConfig());
        if (cfg == null) {
            return;
        }
        if (kbs.size() <= 5) {
            String interactive = FeishuInteractiveKbCard.buildContentJson(channelId, kbs, selectedKbIds);
            sendMessagePayload(channelId, root, new FeishuMessagePayload("interactive", interactive), cfg);
        } else {
            String hint = feishuKbSelectionService.buildKbPickerHint(kbs, selectedKbIds);
            sendMessagePayload(channelId, root, buildFeishuOutgoingPayload(hint, cfg, null), cfg);
        }
    }

    private void sendReplyByJson(Long channelId, JSONObject eventRoot, String replyText) {
        sendReplyByJson(channelId, eventRoot, replyText, null);
    }

    private void sendReplyByJson(Long channelId, JSONObject eventRoot, String replyText, ChatRequest chatReq) {
        FeishuAppConfig cfg = parseFeishuConfig(externalChannelMapper.selectById(channelId).getConfig());
        if (cfg == null) {
            return;
        }
        sendMessagePayload(channelId, eventRoot, buildFeishuOutgoingPayload(replyText, cfg, chatReq), cfg);
    }

    private void sendMessagePayload(Long channelId, JSONObject eventRoot, FeishuMessagePayload payload, FeishuAppConfig cfg) {
        JSONObject message = eventRoot.getJSONObject("message");
        if (message == null) {
            return;
        }
        Client client = new Client.Builder(cfg.getAppId(), cfg.getAppSecret()).build();
        try {
            String chatType = firstStr(message, "chat_type", "chatType");
            if ("p2p".equals(chatType)) {
                CreateMessageReq req = CreateMessageReq.newBuilder()
                        .receiveIdType(ReceiveIdTypeEnum.CHAT_ID.getValue())
                        .createMessageReqBody(CreateMessageReqBody.newBuilder()
                                .receiveId(firstStr(message, "chat_id", "chatId"))
                                .msgType(payload.msgType())
                                .content(payload.content())
                                .build())
                        .build();
                CreateMessageResp resp = client.im().message().create(req);
                if (resp.getCode() != 0) {
                    log.warn("飞书单聊发送失败: {}", Jsons.DEFAULT.toJson(resp));
                }
            } else {
                ReplyMessageReq req = ReplyMessageReq.newBuilder()
                        .messageId(firstStr(message, "message_id", "messageId"))
                        .replyMessageReqBody(ReplyMessageReqBody.newBuilder()
                                .content(payload.content())
                                .msgType(payload.msgType())
                                .build())
                        .build();
                ReplyMessageResp resp = client.im().message().reply(req);
                if (resp.getCode() != 0) {
                    log.warn("飞书群聊回复失败: {}", Jsons.DEFAULT.toJson(resp));
                }
            }
        } catch (Exception e) {
            log.error("飞书发消息异常", e);
        }
    }

    private static String resolveEditorBaseUrl(FeishuAppConfig cfg) {
        if (cfg != null && StrUtil.isNotBlank(cfg.getEditorBaseUrl())) {
            return cfg.getEditorBaseUrl().trim();
        }
        return FEISHU_DEFAULT_EDITOR_BASE_URL;
    }

    /**
     * CardKit：流式中间帧 appendFooter=false，结束时 true（补全可点击参考来源）。
     */
    private String formatCardMarkdownForFeishu(String raw, ChatRequest req, FeishuAppConfig cfg,
            boolean appendRefFooterWhenMissing) {
        String editorBase = resolveEditorBaseUrl(cfg);
        int maxBytes = FeishuContentLimits.CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES;
        if (req == null) {
            String out = FeishuStreamFormatUtil.formatForCardMarkdown(raw, null, editorBase, null,
                    appendRefFooterWhenMissing, null);
            return truncateFeishuCardContent(out, raw, null, null, editorBase, appendRefFooterWhenMissing, null,
                    maxBytes);
        }
        List<String> titles = resolveKbRefTitles(req.getKbRefDocumentIds());
        String out = FeishuStreamFormatUtil.formatForCardMarkdown(raw, req.getKbRefDocumentIds(), editorBase, titles,
                appendRefFooterWhenMissing, req.getWebSearchRefs());
        if (appendRefFooterWhenMissing) {
            out = ensureReferenceFooterPresent(out, req, titles, editorBase);
        }
        return truncateFeishuCardContent(out, raw, req.getKbRefDocumentIds(), titles, editorBase,
                appendRefFooterWhenMissing, req, maxBytes);
    }

    /**
     * 仅知识库场景（无联网）也应稳定输出服务端参考脚注；若主格式化链路未附加，则在定稿前兜底补齐。
     */
    private String ensureReferenceFooterPresent(String formatted, ChatRequest req, List<String> kbTitles, String editorBase) {
        String current = formatted == null ? "" : formatted;
        if (req == null || !hasFeishuServerReferencePayload(req)) {
            return current;
        }
        if (current.contains(FeishuContentLimits.CARDKIT_REFERENCE_FOOTER_START)) {
            return current;
        }
        String footer = FeishuReferenceLinkFormatter.replaceOrAppendLinkedReferences("", req.getKbRefDocumentIds(),
                kbTitles, editorBase, req.getWebSearchRefs());
        if (StrUtil.isBlank(footer)) {
            return current;
        }
        String body = FeishuReplyReferenceStripper.strip(current);
        if (StrUtil.isBlank(body)) {
            return footer;
        }
        return body.trim() + "\n" + footer;
    }

    /**
     * 超长时优先保留服务端拼接的参考文献后缀，避免整段被截断在 28KB 策略里。
     */
    private String truncateFeishuCardContent(String formattedFull, String rawForBodyOnly, List<Long> kbDocIds,
            List<String> kbTitles, String editorBaseUrl, boolean appendRefs, ChatRequest chatReqForWeb, int maxBytes) {
        if (formattedFull == null) {
            formattedFull = "";
        }
        if (formattedFull.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= maxBytes) {
            return formattedFull;
        }
        if (!appendRefs) {
            return FeishuContentLimits.truncateUtf8Bytes(formattedFull, maxBytes);
        }
        String footer = FeishuReferenceLinkFormatter.replaceOrAppendLinkedReferences("", kbDocIds, kbTitles,
                editorBaseUrl, chatReqForWeb != null ? chatReqForWeb.getWebSearchRefs() : null);
        if (StrUtil.isBlank(footer)) {
            return FeishuContentLimits.truncateUtf8Bytes(formattedFull, maxBytes);
        }
        String bodyOnly = FeishuStreamFormatUtil.prepareFeishuMarkdown(rawForBodyOnly != null ? rawForBodyOnly : "",
                kbDocIds, editorBaseUrl, kbTitles, false, null);
        return FeishuContentLimits.truncateUtf8BytesKeepingSuffix(bodyOnly, footer, maxBytes);
    }

    private List<String> resolveKbRefTitles(List<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return Collections.emptyList();
        }
        List<AiDocuments> docs = aiDocumentsService.listByIds(ids);
        Map<Long, String> titleById = new HashMap<>();
        for (AiDocuments d : docs) {
            if (d != null && d.getId() != null) {
                titleById.put(d.getId(), StrUtil.nullToEmpty(d.getTitle()));
            }
        }
        List<String> out = new ArrayList<>();
        for (Long id : ids) {
            out.add(titleById.getOrDefault(id, "文档" + id));
        }
        return out;
    }

    /**
     * 优先使用 post 富文本（与模型 Markdown 对齐）；过大或配置关闭时降级为 text。
     */
    private FeishuMessagePayload buildFeishuOutgoingPayload(String replyText, FeishuAppConfig cfg) {
        return buildFeishuOutgoingPayload(replyText, cfg, null);
    }

    private FeishuMessagePayload buildFeishuOutgoingPayload(String replyText, FeishuAppConfig cfg, ChatRequest chatReq) {
        List<String> titles = null;
        if (chatReq != null && CollUtil.isNotEmpty(chatReq.getKbRefDocumentIds())) {
            titles = resolveKbRefTitles(chatReq.getKbRefDocumentIds());
        }
        String editorBase = resolveEditorBaseUrl(cfg);
        String rawModelReply = replyText;
        replyText = FeishuStreamFormatUtil.prepareFeishuMarkdown(rawModelReply,
                chatReq != null ? chatReq.getKbRefDocumentIds() : null, editorBase, titles, true,
                chatReq != null ? chatReq.getWebSearchRefs() : null);
        int cardMax = FeishuContentLimits.CARD_MARKDOWN_ELEMENT_CONTENT_MAX_UTF8_BYTES;
        if (replyText.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > cardMax && chatReq != null) {
            String footer = FeishuReferenceLinkFormatter.replaceOrAppendLinkedReferences("",
                    chatReq.getKbRefDocumentIds(), titles, editorBase, chatReq.getWebSearchRefs());
            if (StrUtil.isNotBlank(footer)) {
                String bodyOnly = FeishuStreamFormatUtil.prepareFeishuMarkdown(rawModelReply,
                        chatReq.getKbRefDocumentIds(), editorBase, titles, false, null);
                replyText = FeishuContentLimits.truncateUtf8BytesKeepingSuffix(bodyOnly, footer, cardMax);
            } else {
                replyText = FeishuContentLimits.truncateUtf8Bytes(replyText, cardMax);
            }
        } else if (replyText.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > cardMax) {
            replyText = FeishuContentLimits.truncateUtf8Bytes(replyText, cardMax);
        }
        boolean wantPost = cfg == null || cfg.getRichTextEnabled() == null || Boolean.TRUE.equals(cfg.getRichTextEnabled());
        if (wantPost) {
            try {
                String postJson = FeishuMarkdownToPost.toPostContentJson(replyText);
                int bytes = postJson.getBytes(StandardCharsets.UTF_8).length;
                if (bytes <= FeishuContentLimits.IM_POST_MESSAGE_CONTENT_JSON_MAX_BYTES) {
                    return new FeishuMessagePayload("post", postJson);
                }
                log.debug("飞书 post 内容超过上限（{} bytes），降级为 text", bytes);
            } catch (Exception e) {
                log.debug("飞书 post 内容构建失败，降级 text: {}", e.getMessage());
            }
        }
        return new FeishuMessagePayload(MsgTypeEnum.MSG_TYPE_TEXT.getValue(), buildFeishuTextMessageContent(replyText));
    }

    private record FeishuMessagePayload(String msgType, String content) {}

    /**
     * 飞书 text 消息的 content 必须是合法 JSON 字符串（如 {"text":"..."}）。
     * AI 回复中可能含英文双引号、反斜杠等，SDK 的 MessageText.Builder 可能无法正确转义导致 230001。
     */
    private static String buildFeishuTextMessageContent(String replyText) {
        if (replyText == null) {
            replyText = "";
        }
        // 飞书 text 消息不渲染 Markdown，转为易读纯文本
        replyText = FeishuImPlainText.fromMarkdown(replyText);
        // 去掉除换行、制表外的控制字符，避免网关解析异常
        replyText = replyText.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "");
        if (replyText.length() > FeishuContentLimits.IM_TEXT_MESSAGE_MAX_CHARS) {
            replyText = replyText.substring(0, FeishuContentLimits.IM_TEXT_MESSAGE_MAX_CHARS) + "\n\n...(内容过长已截断)";
        }
        return JSONUtil.createObj().set("text", replyText).toString();
    }

    private static String firstStr(JSONObject o, String... keys) {
        if (o == null) {
            return null;
        }
        for (String k : keys) {
            String v = o.getStr(k);
            if (StrUtil.isNotBlank(v)) {
                return v;
            }
        }
        return null;
    }

    /**
     * 将 HTTP 卡片回调同逻辑的 JSON 字符串解析为 SDK 要求的响应体。
     */
    private static P2CardActionTriggerResponse parseP2CardActionResponse(String respJson) {
        if (respJson == null || respJson.isBlank() || "{}".equals(respJson.trim())) {
            return new P2CardActionTriggerResponse();
        }
        try {
            return Jsons.DEFAULT.fromJson(respJson, P2CardActionTriggerResponse.class);
        } catch (Exception e) {
            log.warn("解析飞书卡片回调响应失败: {}", e.getMessage());
            return new P2CardActionTriggerResponse();
        }
    }

    public static FeishuAppConfig parseFeishuConfig(String configJson) {
        if (StrUtil.isBlank(configJson)) {
            return null;
        }
        try {
            JSONObject o = JSONUtil.parseObj(configJson);
            FeishuAppConfig c = new FeishuAppConfig();
            c.setAppId(o.getStr("appId"));
            c.setAppSecret(o.getStr("appSecret"));
            c.setBotOpenId(o.getStr("botOpenId"));
            if (o.containsKey("richTextEnabled")) {
                c.setRichTextEnabled(o.getBool("richTextEnabled"));
            }
            if (o.containsKey("streamReplyEnabled")) {
                c.setStreamReplyEnabled(o.getBool("streamReplyEnabled"));
            }
            c.setStreamReplyMode(o.getStr("streamReplyMode"));
            c.setEditorBaseUrl(o.getStr("editorBaseUrl"));
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    private static String maskAppId(String appId) {
        if (StrUtil.isBlank(appId)) {
            return "";
        }
        String s = appId.trim();
        if (s.length() <= 10) {
            return s.substring(0, Math.min(4, s.length())) + "****";
        }
        return s.substring(0, 6) + "****" + s.substring(s.length() - 4);
    }
}
