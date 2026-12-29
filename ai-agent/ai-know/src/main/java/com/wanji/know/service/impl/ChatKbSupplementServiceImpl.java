package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.domain.AiChatKbSupplement;
import com.wanji.know.domain.AiDocumentAudit;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.dto.request.ChatKbSupplementSubmitRequest;
import com.wanji.know.dto.response.AiDocumentResponse;
import com.wanji.know.dto.response.ChatKbSupplementResponse;
import com.wanji.know.dto.response.ChatKbSupplementStatsGroupedResponse;
import com.wanji.know.dto.response.ChatKbSupplementStatsResponse;
import com.wanji.know.mapper.AiChatKbSupplementMapper;
import com.wanji.know.mapper.AiDocumentAuditMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IChatKbSupplementService;
import com.wanji.know.service.IDocumentAuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatKbSupplementServiceImpl implements IChatKbSupplementService {

    private final AiChatKbSupplementMapper supplementMapper;
    private final IAiDocumentsService aiDocumentsService;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final AiDocumentAuditMapper documentAuditMapper;
    private final IDocumentAuditService documentAuditService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatKbSupplementResponse submit(ChatKbSupplementSubmitRequest req, String userKey) {
        if (StrUtil.isBlank(userKey)) {
            throw new ServiceException("未登录");
        }
        int versionOrder = req.getVersionOrder() != null ? req.getVersionOrder() : 0;
        AiChatKbSupplement existing = findActive(userKey, req.getMessageId(), req.getSessionId(), versionOrder);
        if (existing != null) {
            return resubmitExisting(existing, req, userKey);
        }

        AiDocuments doc = new AiDocuments();
        doc.setKnowledgeId(req.getKnowledgeId());
        doc.setTitle(req.getTitle().trim());
        doc.setDocType(StrUtil.blankToDefault(req.getDocType(), "text"));
        doc.setContentFormatted(req.getContentFormatted());
        doc.setContentPlain(req.getContentPlain());
        doc.setAttachments(req.getAttachments());
        doc.setTags(resolveSubmitTags(req));

        aiDocumentsService.createAndProcessSingleDocument(doc);
        Long documentId = doc.getId();
        if (documentId == null) {
            throw new ServiceException("创建文档失败");
        }

        AiChatKbSupplement row = new AiChatKbSupplement();
        row.setAgentId(req.getAgentId());
        row.setSessionId(req.getSessionId());
        row.setMessageId(req.getMessageId());
        row.setVersionOrder(versionOrder);
        row.setUserKey(userKey);
        row.setDocumentId(documentId);
        row.setKnowledgeId(req.getKnowledgeId());
        String q = StrUtil.nullToEmpty(req.getQuestionText()).trim();
        row.setQuestionText(q.length() > 500 ? q.substring(0, 500) : q);
        row.setTitle(req.getTitle().trim());
        supplementMapper.insert(row);

        return toResponse(row, userKey, true);
    }

    @Override
    public ChatKbSupplementResponse getForMessage(Long messageId, Integer versionOrder, String userKey) {
        return getForMessage(messageId, versionOrder, null, userKey);
    }

    @Override
    public ChatKbSupplementResponse getForMessage(Long messageId, Integer versionOrder, Long sessionId, String userKey) {
        if (messageId == null || StrUtil.isBlank(userKey)) {
            return null;
        }
        int vo = versionOrder != null ? versionOrder : 0;
        AiChatKbSupplement row = findActive(userKey, messageId, sessionId, vo);
        if (row == null) {
            ChatKbSupplementResponse empty = new ChatKbSupplementResponse();
            empty.setSubmitted(false);
            return empty;
        }
        return toResponse(row, userKey, true);
    }

    @Override
    public Map<String, ChatKbSupplementResponse> mapByMessageIds(List<Long> messageIds, String userKey) {
        Map<String, ChatKbSupplementResponse> out = new LinkedHashMap<>();
        if (messageIds == null || messageIds.isEmpty() || StrUtil.isBlank(userKey)) {
            return out;
        }
        List<AiChatKbSupplement> list = supplementMapper.selectList(
                new LambdaQueryWrapper<AiChatKbSupplement>()
                        .eq(AiChatKbSupplement::getUserKey, userKey)
                        .in(AiChatKbSupplement::getMessageId, messageIds)
                        .orderByDesc(AiChatKbSupplement::getCreateTime));
        for (AiChatKbSupplement row : list) {
            String key = supplementMapKey(row);
            if (!out.containsKey(key)) {
                out.put(key, toResponse(row, userKey, false));
            }
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatKbSupplementResponse withdraw(Long supplementId, String userKey) {
        AiChatKbSupplement row = supplementMapper.selectById(supplementId);
        if (row == null || !userKey.equals(row.getUserKey())) {
            throw new ServiceException("补充记录不存在或无权操作");
        }
        aiDocumentsService.withdrawAiDocument(row.getDocumentId());
        return toResponse(row, userKey, true);
    }

    @Override
    public ChatKbSupplementStatsResponse getStats(Long agentId, Long sessionId, String userKey) {
        if (agentId == null || StrUtil.isBlank(userKey)) {
            return new ChatKbSupplementStatsResponse();
        }
        LambdaQueryWrapper<AiChatKbSupplement> w = new LambdaQueryWrapper<AiChatKbSupplement>()
                .eq(AiChatKbSupplement::getAgentId, agentId)
                .eq(AiChatKbSupplement::getUserKey, userKey);
        if (sessionId != null) {
            w.eq(AiChatKbSupplement::getSessionId, sessionId);
        }
        return computeStatsFromRows(supplementMapper.selectList(w));
    }

    @Override
    public ChatKbSupplementStatsGroupedResponse getStatsGrouped(Long agentId, String userKey) {
        ChatKbSupplementStatsGroupedResponse grouped = new ChatKbSupplementStatsGroupedResponse();
        if (agentId == null || StrUtil.isBlank(userKey)) {
            return grouped;
        }
        List<AiChatKbSupplement> list = supplementMapper.selectList(
                new LambdaQueryWrapper<AiChatKbSupplement>()
                        .eq(AiChatKbSupplement::getAgentId, agentId)
                        .eq(AiChatKbSupplement::getUserKey, userKey)
                        .orderByDesc(AiChatKbSupplement::getCreateTime));
        grouped.setAgent(computeStatsFromRows(list));
        Map<Long, List<AiChatKbSupplement>> bySession = new LinkedHashMap<>();
        for (AiChatKbSupplement row : list) {
            if (row.getSessionId() == null) {
                continue;
            }
            bySession.computeIfAbsent(row.getSessionId(), k -> new ArrayList<>()).add(row);
        }
        Map<Long, ChatKbSupplementStatsResponse> sessionStats = new LinkedHashMap<>();
        for (Map.Entry<Long, List<AiChatKbSupplement>> e : bySession.entrySet()) {
            sessionStats.put(e.getKey(), computeStatsFromRows(e.getValue()));
        }
        grouped.setBySessionId(sessionStats);
        return grouped;
    }

    private ChatKbSupplementStatsResponse computeStatsFromRows(List<AiChatKbSupplement> list) {
        ChatKbSupplementStatsResponse stats = new ChatKbSupplementStatsResponse();
        if (list == null || list.isEmpty()) {
            return stats;
        }
        stats.setTotalSubmitted(list.size());
        List<Long> docIds = list.stream()
                .map(AiChatKbSupplement::getDocumentId)
                .filter(id -> id != null)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, String> statusByDocId = new HashMap<>();
        if (!docIds.isEmpty()) {
            List<AiDocuments> docs = aiDocumentsService.listByIds(new ArrayList<>(docIds));
            if (docs != null) {
                for (AiDocuments d : docs) {
                    if (d != null && d.getId() != null) {
                        statusByDocId.put(d.getId(), d.getStatus());
                    }
                }
            }
        }
        int pending = 0;
        int enabled = 0;
        int rejected = 0;
        int withdrawn = 0;
        int failed = 0;
        for (AiChatKbSupplement row : list) {
            String status = statusByDocId.get(row.getDocumentId());
            if (status == null) {
                continue;
            }
            if (DocumentStatus.PENDING.getStatus().equals(status)
                    || DocumentStatus.PROCESSING.getStatus().equals(status)) {
                pending++;
            } else if (DocumentStatus.ENABLED.getStatus().equals(status)) {
                enabled++;
            } else if (DocumentStatus.REJECTED.getStatus().equals(status)) {
                rejected++;
            } else if (DocumentStatus.WITHDRAWN.getStatus().equals(status)) {
                withdrawn++;
            } else if (DocumentStatus.FAILED.getStatus().equals(status)) {
                failed++;
            }
        }
        stats.setPendingCount(pending);
        stats.setEnabledCount(enabled);
        stats.setRejectedCount(rejected);
        stats.setWithdrawnCount(withdrawn);
        stats.setFailedCount(failed);
        return stats;
    }

    /** 补充录入不要求前端填关键词，默认带一个（标题）供检索绑定 */
    private static List<String> resolveSubmitTags(ChatKbSupplementSubmitRequest req) {
        if (req.getTags() != null && !req.getTags().isEmpty()) {
            return req.getTags();
        }
        String title = StrUtil.nullToEmpty(req.getTitle()).trim();
        if (StrUtil.isNotBlank(title)) {
            return List.of(title.length() > 100 ? title.substring(0, 100) : title);
        }
        String q = StrUtil.nullToEmpty(req.getQuestionText()).trim();
        if (StrUtil.isNotBlank(q)) {
            return List.of(q.length() > 100 ? q.substring(0, 100) : q);
        }
        return List.of("补充录入");
    }

    private ChatKbSupplementResponse resubmitExisting(AiChatKbSupplement row, ChatKbSupplementSubmitRequest req, String userKey) {
        if (row.getDocumentId() == null) {
            throw new ServiceException("关联文档不存在");
        }
        AiDocuments doc = aiDocumentsService.getById(row.getDocumentId());
        if (doc == null) {
            throw new ServiceException("关联文档不存在");
        }
        String status = doc.getStatus();
        if (!DocumentStatus.REJECTED.getStatus().equals(status)
                && !DocumentStatus.WITHDRAWN.getStatus().equals(status)) {
            throw new ServiceException("您已对本条回复提交过知识库补充，可在原记录中查看或撤回");
        }

        AiDocuments update = new AiDocuments();
        update.setId(row.getDocumentId());
        update.setKnowledgeId(req.getKnowledgeId());
        update.setTitle(req.getTitle().trim());
        update.setDocType(StrUtil.blankToDefault(req.getDocType(), "text"));
        update.setContentFormatted(req.getContentFormatted());
        update.setContentPlain(req.getContentPlain());
        update.setAttachments(req.getAttachments());
        update.setTags(resolveSubmitTags(req));
        aiDocumentsService.updateAiDocument(update, true);

        row.setKnowledgeId(req.getKnowledgeId());
        row.setTitle(req.getTitle().trim());
        String q = StrUtil.nullToEmpty(req.getQuestionText()).trim();
        row.setQuestionText(q.length() > 500 ? q.substring(0, 500) : q);
        supplementMapper.updateById(row);

        return toResponse(row, userKey, true);
    }

  /** 与前端 kbSupplementMapKey 一致；手动录入 messageId=0 时含 sessionId */
    private static String supplementMapKey(AiChatKbSupplement row) {
        int vo = row.getVersionOrder() != null ? row.getVersionOrder() : 0;
        if (row.getMessageId() != null && row.getMessageId() == 0L && row.getSessionId() != null) {
            return "0_" + row.getSessionId() + "_" + vo;
        }
        return row.getMessageId() + "_" + vo;
    }

    /**
     * 查找当前用户在某条回复（或某会话的手动录入）上的补充记录。
     *
     * <p>手动录入固定 {@code messageId=0}（与前端、PublicChatController 约定一致），若只按
     * {@code messageId + versionOrder} 匹配，同一用户在任何会话的手动补充都会命中同一条旧记录：
     * 文档 enabled 时报"已提交过"、rejected/withdrawn 时会把旧会话的文档内容覆盖掉。
     * 因此手动录入且 sessionId 非空时追加会话条件；真实消息仍按 messageId 唯一匹配。</p>
     *
     * <p>历史数据可能存在重复行，按 id 倒序取最新一条，避免 {@code LIMIT 1} 结果不确定。</p>
     */
    private AiChatKbSupplement findActive(String userKey, Long messageId, Long sessionId, int versionOrder) {
        LambdaQueryWrapper<AiChatKbSupplement> wrapper = new LambdaQueryWrapper<AiChatKbSupplement>()
                .eq(AiChatKbSupplement::getUserKey, userKey)
                .eq(AiChatKbSupplement::getMessageId, messageId)
                .eq(AiChatKbSupplement::getVersionOrder, versionOrder);
        if (isManualEntryMessageId(messageId) && sessionId != null) {
            wrapper.eq(AiChatKbSupplement::getSessionId, sessionId);
        }
        wrapper.orderByDesc(AiChatKbSupplement::getId).last("LIMIT 1");
        return supplementMapper.selectOne(wrapper);
    }

    /** 手动录入的 messageId 约定为 0（与 PublicChatController#isManualKbSupplementMessageId 一致）。 */
    private static boolean isManualEntryMessageId(Long messageId) {
        return messageId != null && messageId == 0L;
    }

    private ChatKbSupplementResponse toResponse(AiChatKbSupplement row, String userKey, boolean withContent) {
        ChatKbSupplementResponse r = new ChatKbSupplementResponse();
        r.setId(row.getId());
        r.setSessionId(row.getSessionId());
        r.setMessageId(row.getMessageId());
        r.setVersionOrder(row.getVersionOrder());
        r.setDocumentId(row.getDocumentId());
        r.setKnowledgeId(row.getKnowledgeId());
        r.setTitle(row.getTitle());
        r.setQuestionText(row.getQuestionText());
        r.setCreateTime(row.getCreateTime());
        r.setSubmitted(true);

        AiKnowledge kb = aiKnowledgeMapper.selectById(row.getKnowledgeId());
        if (kb != null) {
            r.setKnowledgeName(kb.getName());
            if (kb.getParentId() != null) {
                AiKnowledge parent = aiKnowledgeMapper.selectById(kb.getParentId());
                if (parent != null) {
                    r.setParentKnowledgeName(parent.getName());
                }
            }
        }

        AiDocuments doc = aiDocumentsService.getById(row.getDocumentId());
        if (doc != null) {
            String status = doc.getStatus();
            r.setDocumentStatus(status);
            r.setDocumentStatusLabel(statusLabel(status));
            r.setCanWithdraw(canWithdraw(doc, userKey));
            r.setCanResubmit(canResubmit(status));
            fillRejectReason(r, row.getDocumentId(), status);
            if (withContent) {
                try {
                    AiDocumentResponse detail = aiDocumentsService.getAiDocument(row.getDocumentId(), false);
                    if (detail != null) {
                        if (detail.getChunks() != null && !detail.getChunks().isEmpty()) {
                            r.setContentFormatted(detail.getChunks().get(0).getContentFormatted());
                            r.setContentPlain(detail.getChunks().get(0).getContentPlain());
                        }
                        r.setTags(detail.getTags());
                    }
                } catch (Exception ignored) {
                    /* 处理中可能尚无 chunk */
                }
            }
        } else {
            r.setDocumentStatusLabel("未知");
            r.setCanWithdraw(false);
            r.setCanResubmit(false);
        }
        return r;
    }

    private static boolean canResubmit(String status) {
        return DocumentStatus.REJECTED.getStatus().equals(status)
                || DocumentStatus.WITHDRAWN.getStatus().equals(status);
    }

    private void fillRejectReason(ChatKbSupplementResponse r, Long documentId, String status) {
        if (!DocumentStatus.REJECTED.getStatus().equals(status) || documentId == null) {
            return;
        }
        AiDocumentAudit audit = documentAuditMapper.selectLatestRejectByDocumentId(documentId);
        if (audit == null) {
            return;
        }
        String comment = StrUtil.trimToNull(audit.getComment());
        if (comment != null) {
            r.setRejectReason(comment);
        }
    }

    private static String statusLabel(String status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case "pending" -> "待审核";
            case "enabled" -> "已生效";
            case "processing" -> "处理中";
            case "withdrawn" -> "已撤回";
            case "rejected" -> "已驳回";
            case "failed" -> "处理失败";
            case "disabled" -> "已禁用";
            default -> status;
        };
    }

    private boolean canWithdraw(AiDocuments doc, String userKey) {
        if (doc == null || userKey == null) {
            return false;
        }
        String status = doc.getStatus();
        if (DocumentStatus.PENDING.getStatus().equals(status)) {
            String withdrawer = doc.getUpdateBy() != null ? doc.getUpdateBy() : doc.getCreateBy();
            return userKey.equals(withdrawer);
        }
        if (DocumentStatus.ENABLED.getStatus().equals(status) || DocumentStatus.DISABLED.getStatus().equals(status)) {
            return documentAuditService.getDocumentIdsWithPendingAudit(List.of(doc.getId())).contains(doc.getId())
                    && userKey.equals(doc.getCreateBy());
        }
        return false;
    }
}
