package com.wanji.know.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocumentAudit;
import com.wanji.know.dto.response.AiDocumentResponse;
import com.wanji.know.mapper.AiDocumentAuditMapper;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.system.mapper.SysUserMapper;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IAiDocumentFlowService;
import com.wanji.know.service.IDocumentAuditService;
import com.wanji.know.service.IDocumentAuditNotifyService;
import com.wanji.know.service.support.DeptAccessGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 文档审核服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentAuditServiceImpl implements IDocumentAuditService {


    private final AiDocumentAuditMapper auditMapper;
    private final ObjectMapper objectMapper;
    private final AiDocumentsMapper documentsMapper;
    private final IAiDocumentsService documentsService;
    private final IAiDocumentFlowService flowService;
    private final IDocumentAuditNotifyService notifyService;
    private final SysUserMapper sysUserMapper;
    private final DeptAccessGuard deptAccessGuard;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void recordWithdraw(AiDocuments doc) {
        int updated = auditMapper.updatePendingToWithdrawn(doc.getId());
        if (updated == 0) {
            throw new ServiceException("未找到待审核记录，无法撤回");
        }
        String operatorId = SecurityUtils.getUsername();
        String operatorName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                ? SecurityUtils.getLoginUser().getUser().getNickName() : operatorId;
        if (operatorName == null) {
            operatorName = operatorId;
        }
        flowService.recordNode(doc.getId(), "withdraw", "withdrawn", operatorId, operatorName, "撤回");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void withdrawPendingAuditByApplicant(Long documentId) {
        AiDocumentAudit pending = auditMapper.selectLatestPendingByDocumentId(documentId);
        if (pending == null) {
            throw new ServiceException("未找到待审核记录，无法撤回");
        }
        String currentUser = SecurityUtils.getUsername();
        if (currentUser == null || !currentUser.equals(pending.getApplicantId())) {
            throw new ServiceException("仅提交该审核申请的人员可撤回");
        }
        int updated = auditMapper.updatePendingToWithdrawn(documentId);
        if (updated == 0) {
            throw new ServiceException("未找到待审核记录，无法撤回");
        }
        String operatorName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                ? SecurityUtils.getLoginUser().getUser().getNickName() : currentUser;
        if (operatorName == null) {
            operatorName = currentUser;
        }
        flowService.recordNode(documentId, "withdraw", "withdrawn", currentUser, operatorName, "撤回");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void recordEdit(Long documentId) {
        Map<String, Object> doc = documentsMapper.selectDocById(documentId);
        if (doc == null) {
            return;
        }
        String applicantId = SecurityUtils.getUsername();
        String applicantName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                ? SecurityUtils.getLoginUser().getUser().getNickName() : null;
        if (applicantName == null) {
            applicantName = applicantId;
        }
        // 编辑仅记录到 flow 表，不新增审核记录（审核表只有 submit/approve/resubmit/withdraw）
        flowService.recordNode(documentId, "edit", "edited", applicantId, applicantName, "编辑文章");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void audit(Long documentId, String result, String comment, Integer score) {
        if (!"pass".equals(result) && !"reject".equals(result)) {
            throw new ServiceException("审核结果只能为 pass 或 reject");
        }
        Map<String, Object> doc = documentsMapper.selectDocById(documentId);
        if (doc == null) {
            throw new ServiceException("文档不存在或已删除");
        }
        String status = (String) doc.get("status");
        // 编辑/删除审核：文档可保持 enabled，仅审核记录为 pending；新文档审核：文档为 pending
        if (!"pending".equals(status) && !"enabled".equals(status) && !"disabled".equals(status)) {
            throw new ServiceException("只能审核有待审核记录的文档，当前状态：" + status);
        }
        if ("reject".equals(result) && StringUtils.isEmpty(comment)) {
            throw new ServiceException("驳回时必须填写反馈原因");
        }
        if (comment != null && comment.length() > 200) {
            throw new ServiceException("反馈原因不能超过200字");
        }
        Integer persistScore;
        if ("pass".equals(result)) {
            if (score == null || !isValidKnowledgeScore(score)) {
                throw new ServiceException("审核通过时须选择知识分数（1-5分）");
            }
            persistScore = score;
        } else {
            persistScore = 0;
        }

        // 查询待审核记录以区分 submit/edit/delete
        AiDocumentAudit pendingAudit = auditMapper.selectLatestPendingByDocumentId(documentId);
        if (pendingAudit == null) {
            throw new ServiceException("未找到待审核记录，无法审核");
        }
        String operation = pendingAudit.getOperation();

        // 按操作类型分支处理
        if ("delete".equals(operation)) {
            if ("pass".equals(result)) {
                documentsService.performSoftDelete(documentId);
            } else {
                // 驳回：文档若为 enabled/disabled 则不变，若为 pending 则恢复为 enabled
                if ("pending".equals(status)) {
                    documentsMapper.updateStatusById(documentId, "enabled");
                }
            }
        } else {
            // submit / resubmit / edit
            if ("pass".equals(result)) {
                if ("edit".equals(operation) && StringUtils.isNotEmpty(pendingAudit.getContentSnapshot())) {
                    documentsService.applySnapshotToDocument(documentId, pendingAudit.getContentSnapshot());
                }
                documentsService.updateStatus(documentId, "enabled");
            } else {
                int updated = documentsMapper.updateStatusById(documentId, "rejected");
                if (updated == 0) {
                    throw new ServiceException("文档状态更新失败");
                }
            }
        }

        String auditorId = SecurityUtils.getUsername();
        String auditorName = SecurityUtils.getLoginUser().getUser().getNickName();
        if (auditorName == null) {
            auditorName = auditorId;
        }

        // 更新最新一条 pending 审核记录
        int affected = auditMapper.updatePendingToResult(documentId, result, comment, persistScore, auditorId, auditorName);
        if (affected == 0) {
            throw new ServiceException("未找到待审核记录，无法审核");
        }
        flowService.recordNode(documentId, "approve", result, auditorId, auditorName, comment);

        // 异步通知文档创建人审核结果
        Object createByObj = doc.get("create_by");
        String applicantId = createByObj != null ? createByObj.toString() : null;
        String title = (String) doc.get("title");
        if (title != null) {
            notifyService.notifyCreatorOfResult(title, applicantId, result, comment);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void batchAudit(List<Long> documentIds, String result, String comment, Integer score) {
        if (!isCurrentUserDeptLeader()) {
            throw new ServiceException("无权限执行批量审核");
        }
        if (documentIds == null || documentIds.isEmpty()) {
            throw new ServiceException("请选择至少一条待审核记录");
        }
        if (!"pass".equals(result) && !"reject".equals(result)) {
            throw new ServiceException("审核结果只能为 pass 或 reject");
        }
        if ("reject".equals(result) && StringUtils.isEmpty(comment)) {
            throw new ServiceException("驳回时必须填写反馈原因");
        }
        if (comment != null && comment.length() > 200) {
            throw new ServiceException("反馈原因不能超过200字");
        }
        if ("pass".equals(result) && (score == null || !isValidKnowledgeScore(score))) {
            throw new ServiceException("批量通过时须选择知识分数（1-5分）");
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long id : documentIds) {
            if (id != null) {
                unique.add(id);
            }
        }
        if (unique.isEmpty()) {
            throw new ServiceException("请选择至少一条待审核记录");
        }
        for (Long documentId : unique) {
            audit(documentId, result, comment == null ? "" : comment, score);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resubmit(Long documentId) {
        Map<String, Object> doc = documentsMapper.selectDocById(documentId);
        if (doc == null) {
            throw new ServiceException("文档不存在或已删除");
        }
        Object knowledgeIdObj = doc.get("knowledgeId");
        Long knowledgeId = knowledgeIdObj instanceof Number ? ((Number) knowledgeIdObj).longValue()
                : (knowledgeIdObj != null ? Long.valueOf(knowledgeIdObj.toString()) : null);
        if (knowledgeId != null) {
            deptAccessGuard.assertKnowledgeWritable(knowledgeId);
        }
        String status = (String) doc.get("status");
        if (!"rejected".equals(status) && !"withdrawn".equals(status)) {
            throw new ServiceException("只能重新提交已驳回或已撤回状态的文档");
        }
        String currentUser = SecurityUtils.getUsername();
        Object createByObj = doc.get("create_by");
        String createBy = createByObj != null ? createByObj.toString() : null;
        if (createBy != null && !createBy.equals(currentUser)) {
            throw new ServiceException("仅文档创建人可重新提交");
        }
        String applicantName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                ? SecurityUtils.getLoginUser().getUser().getNickName() : currentUser;
        if (applicantName == null) {
            applicantName = currentUser;
        }
        // 将文档状态更新为 pending，知识库文档列表才能正确显示「待审核」
        documentsService.updateDocumentStatus(documentId, DocumentStatus.PENDING, null);

        // 直接更新审核状态为待审核，不新增记录；快照由 flow 表记录
        int auditUpdated = auditMapper.updateRejectedOrWithdrawnToPending(documentId, currentUser, applicantName, "重新提交审核");
        if (auditUpdated == 0) {
            throw new ServiceException("未找到可重新提交的审核记录");
        }
        flowService.recordNode(documentId, "resubmit", "pending", currentUser, applicantName, "重新提交审核");

        // 重新提交后通知部门经理
        Object titleObj = doc.get("title");
        Object deptIdObj = doc.get("deptId");
        if (titleObj != null && deptIdObj != null) {
            Long deptId = deptIdObj instanceof Long ? (Long) deptIdObj : (deptIdObj instanceof Number ? ((Number) deptIdObj).longValue() : null);
            if (deptId != null) {
                notifyService.notifyLeadersOfPendingDoc(documentId, titleObj.toString(), deptId);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void onDocumentEnteredPending(Long documentId) {
        Map<String, Object> doc = documentsMapper.selectDocById(documentId);
        if (doc == null) {
            return;
        }
        if (!"pending".equals(doc.get("status"))) {
            return;
        }
        Object createByObj = doc.get("create_by");
        String applicantId = createByObj != null ? createByObj.toString() : null;
        // 初次进入待审核时设置 update_by=create_by，使创建人拥有撤回权限
        if (applicantId != null) {
            documentsMapper.updateStatusAndUpdateBy(documentId, "pending", applicantId);
        }
        // 新增审核记录：文档进入待审核
        AiDocumentAudit audit = AiDocumentAudit.builder()
                .documentId(documentId)
                .operation("submit")
                .applicantId(applicantId)
                .applicantName(applicantId)
                .auditorId(null)
                .auditorName(null)
                .result("pending")
                .comment("提交审核")
                .auditTime(new Date())
                .createTime(new Date())
                .contentSnapshot(buildContentSnapshot(documentId))
                .build();
        auditMapper.insert(audit);
        flowService.recordNode(documentId, "submit", "pending", applicantId, applicantId, "提交审核");

        Object titleObj = doc.get("title");
        Object deptIdObj = doc.get("deptId");
        if (titleObj != null && deptIdObj != null) {
            Long deptId = deptIdObj instanceof Long ? (Long) deptIdObj : (deptIdObj instanceof Number ? ((Number) deptIdObj).longValue() : null);
            if (deptId != null) {
                notifyService.notifyLeadersOfPendingDoc(documentId, titleObj.toString(), deptId);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submitEditAudit(Long documentId) {
        submitEditAudit(documentId, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submitEditAudit(Long documentId, String contentSnapshot) {
        Map<String, Object> doc = documentsMapper.selectDocById(documentId);
        if (doc == null) {
            return;
        }
        // 支持：文档为 pending（新文档）或 enabled/disabled/rejected/withdrawn（编辑/重新上传申请，文档保持原状）
        String status = (String) doc.get("status");
        if (!"pending".equals(status) && !"enabled".equals(status) && !"disabled".equals(status)
                && !"rejected".equals(status) && !"withdrawn".equals(status)) {
            return;
        }
        String applicantId = SecurityUtils.getUsername();
        String applicantName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                ? SecurityUtils.getLoginUser().getUser().getNickName() : applicantId;
        if (applicantName == null) {
            applicantName = applicantId;
        }
        String snapshot = StringUtils.isNotEmpty(contentSnapshot) ? contentSnapshot : buildContentSnapshot(documentId);
        // 有 reject/withdrawn 记录则 UPDATE，否则 INSERT
        AiDocumentAudit existing = auditMapper.selectLatestRejectedOrWithdrawnByDocumentId(documentId);
        if (existing != null) {
            int updated = auditMapper.updateRejectedOrWithdrawnToOperation(
                    documentId, "edit", applicantId, applicantName, "编辑后提交审核", snapshot);
            if (updated == 0) {
                throw new ServiceException("更新审核记录失败");
            }
        } else {
            AiDocumentAudit audit = AiDocumentAudit.builder()
                    .documentId(documentId)
                    .operation("edit")
                    .applicantId(applicantId)
                    .applicantName(applicantName)
                    .auditorId(null)
                    .auditorName(null)
                    .result("pending")
                    .comment("编辑后提交审核")
                    .auditTime(new Date())
                    .createTime(new Date())
                    .contentSnapshot(snapshot)
                    .build();
            auditMapper.insert(audit);
        }
        flowService.recordNode(documentId, "edit", "pending", applicantId, applicantName, "编辑后提交审核", snapshot);

        Object titleObj = doc.get("title");
        Object deptIdObj = doc.get("deptId");
        if (titleObj != null && deptIdObj != null) {
            Long deptId = deptIdObj instanceof Long ? (Long) deptIdObj : (deptIdObj instanceof Number ? ((Number) deptIdObj).longValue() : null);
            if (deptId != null) {
                notifyService.notifyLeadersOfPendingDoc(documentId, titleObj.toString(), deptId);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submitDeleteAudit(Long documentId) {
        Map<String, Object> doc = documentsMapper.selectDocById(documentId);
        if (doc == null) {
            return;
        }
        // 支持：文档为 pending（新文档）或 enabled/disabled（删除申请，文档保持可用）
        String status = (String) doc.get("status");
        if (!"pending".equals(status) && !"enabled".equals(status) && !"disabled".equals(status)) {
            return;
        }
        String applicantId = SecurityUtils.getUsername();
        String applicantName = SecurityUtils.getLoginUser() != null && SecurityUtils.getLoginUser().getUser() != null
                ? SecurityUtils.getLoginUser().getUser().getNickName() : applicantId;
        if (applicantName == null) {
            applicantName = applicantId;
        }
        // 有 reject/withdrawn 记录则 UPDATE，否则 INSERT
        AiDocumentAudit existing = auditMapper.selectLatestRejectedOrWithdrawnByDocumentId(documentId);
        if (existing != null) {
            int updated = auditMapper.updateRejectedOrWithdrawnToOperation(
                    documentId, "delete", applicantId, applicantName, "删除申请", null);
            if (updated == 0) {
                throw new ServiceException("更新审核记录失败");
            }
        } else {
            AiDocumentAudit audit = AiDocumentAudit.builder()
                    .documentId(documentId)
                    .operation("delete")
                    .applicantId(applicantId)
                    .applicantName(applicantName)
                    .auditorId(null)
                    .auditorName(null)
                    .result("pending")
                    .comment("删除申请")
                    .auditTime(new Date())
                    .createTime(new Date())
                    .contentSnapshot(buildContentSnapshot(documentId))
                    .build();
            auditMapper.insert(audit);
        }
        flowService.recordNode(documentId, "delete", "pending", applicantId, applicantName, "删除申请");

        Object titleObj = doc.get("title");
        Object deptIdObj = doc.get("deptId");
        if (titleObj != null && deptIdObj != null) {
            Long deptId = deptIdObj instanceof Long ? (Long) deptIdObj : (deptIdObj instanceof Number ? ((Number) deptIdObj).longValue() : null);
            if (deptId != null) {
                notifyService.notifyLeadersOfPendingDoc(documentId, titleObj.toString(), deptId);
            }
        }
    }

    @Override
    public List<Map<String, Object>> listAuditRecords(String documentTitle, String applicant, String auditor,
                                                      String result, String startDate, String endDate,
                                                      String applicantId, List<Long> deptIds) {
        return auditMapper.selectAuditList(
                documentTitle, applicant, auditor, result, startDate, endDate, applicantId, deptIds);
    }

    @Override
    public boolean isCurrentUserDeptLeader() {
        // 管理员具备审核权限
        if (SecurityUtils.isAdmin()) {
            return true;
        }
        Long userId = SecurityUtils.getUserId();
        Long deptId = SecurityUtils.getDeptId();
        if (userId == null || deptId == null) {
            return false;
        }
        return sysUserMapper.selectIsDeptLeader(userId, deptId) > 0;
    }

    @Override
    public Map<String, Object> getAuditSnapshot(Long auditId) {
        if (auditId == null) {
            return null;
        }
        AiDocumentAudit audit = auditMapper.selectById(auditId);
        if (audit == null || StringUtils.isEmpty(audit.getContentSnapshot())) {
            return null;
        }
        try {
            return objectMapper.readValue(audit.getContentSnapshot(), new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("解析审核快照失败, auditId={}", auditId, e);
            return null;
        }
    }

    @Override
    public Map<Long, String> getMyPendingAuditOperations(List<Long> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            return new HashMap<>();
        }
        String currentUser = SecurityUtils.getUsername();
        if (currentUser == null) {
            return new HashMap<>();
        }
        List<Map<String, Object>> rows = auditMapper.selectPendingAuditByDocumentIdsAndApplicant(documentIds, currentUser);
        Map<Long, String> result = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object docIdObj = row.get("documentId");
            Object opObj = row.get("operation");
            if (docIdObj != null && opObj != null) {
                Long docId = docIdObj instanceof Number ? ((Number) docIdObj).longValue() : Long.parseLong(docIdObj.toString());
                result.put(docId, opObj.toString());
            }
        }
        return result;
    }

    @Override
    public List<Long> getDocumentIdsWithPendingAudit(List<Long> documentIds) {
        if (documentIds == null || documentIds.isEmpty()) {
            return new ArrayList<>();
        }
        return auditMapper.selectDocumentIdsWithPendingAudit(documentIds);
    }

    private boolean isValidKnowledgeScore(Integer score) {
        return score != null && score >= 1 && score <= 5;
    }

    /**
     * 构建文档内容快照 JSON，用于审核时保存当时文档内容
     */
    private String buildContentSnapshot(Long documentId) {
        try {
            AiDocumentResponse doc = documentsService.getAiDocument(documentId, false);
            if (doc == null) {
                return null;
            }
            Map<String, Object> snapshot = new HashMap<>();
            snapshot.put("title", doc.getTitle());
            snapshot.put("docType", doc.getDocType());
            snapshot.put("tags", doc.getTags());
            snapshot.put("attachments", doc.getAttachments());
            snapshot.put("filePath", doc.getFilePath());
            snapshot.put("htmlPath", doc.getHtmlPath());
            snapshot.put("previewStatus", doc.getPreviewStatus());
            snapshot.put("previewError", doc.getPreviewError());
            if (doc.getChunks() != null && !doc.getChunks().isEmpty()) {
                List<Map<String, Object>> chunksList = new ArrayList<>();
                for (AiChunks c : doc.getChunks()) {
                    Map<String, Object> chunk = new HashMap<>();
                    chunk.put("contentFormatted", c.getContentFormatted());
                    chunk.put("contentPlain", c.getContentPlain());
                    chunksList.add(chunk);
                }
                snapshot.put("chunks", chunksList);
            }
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            log.warn("构建审核快照失败, documentId={}", documentId, e);
            return null;
        }
    }
}