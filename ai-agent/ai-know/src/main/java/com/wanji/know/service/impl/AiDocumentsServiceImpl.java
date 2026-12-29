package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.common.utils.TransactionHandler;
import com.wanji.common.utils.TransmittableSecurityContext;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.file.FileUploadUtils;
import com.wanji.know.config.DocumentProcessConfig;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.constant.DocumentType;
import com.wanji.know.constant.PreviewDocumentStatus;
import com.wanji.know.document.DocumentHandleBase;
import com.wanji.know.document.factory.DocumentHandleFactory;
import com.wanji.know.document.helper.OfficeHelper;
import com.wanji.know.document.helper.PdfHelper;
import com.wanji.know.domain.AiChunks;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.KnowledgeDocumentListContext;
import com.wanji.know.dto.response.AiDocumentResponse;
import com.wanji.know.mapper.AiChunksMapper;
import com.wanji.know.mapper.AiDocumentsMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.mapper.AiKnowledgeShareDeptMapper;
import com.wanji.know.service.IDocumentAuditRequirementService;
import com.wanji.know.service.IDocumentAuditService;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IKbDocumentService;
import com.wanji.know.service.support.DeptAccessGuard;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.redis.RedisCache;
import com.wanji.system.mapper.SysUserMapper;
import com.wanji.know.util.DocumentStateMachine;
import com.wanji.know.util.KnowledgeShareAccessHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Service
@Slf4j
public class AiDocumentsServiceImpl extends ServiceImpl<AiDocumentsMapper, AiDocuments> implements IAiDocumentsService {

    private final AiChunksMapper aiChunksMapper;

    private final AiKnowledgeMapper aiKnowledgeMapper;


    private final DocumentHandleFactory documentHandleFactory;

    private final ExecutorService ioThreadPool;

    private final TransactionHandler transactionHandler;

    private final IKbDocumentService kbDocumentService;

    private final IDocumentAuditService documentAuditService;

    private final IDocumentAuditRequirementService auditRequirementService;

    private final ObjectMapper objectMapper;

    private final PdfHelper pdfHelper;

    private final OfficeHelper officeHelper;

    private final ExecutorService previewTaskExecutor;

    private final SysUserMapper sysUserMapper;
    private final AiKnowledgeShareDeptMapper knowledgeShareDeptMapper;
    private final DeptAccessGuard deptAccessGuard;

    private final DocumentProcessConfig docProcessConfig;

    private final RedisCache redisCache;


    public AiDocumentsServiceImpl(@Qualifier("ioIntensiveThreadPool") ExecutorService ioThreadPool, AiKnowledgeMapper aiKnowledgeMapper, AiChunksMapper aiChunksMapper,
                                  DocumentHandleFactory documentHandleFactory, TransactionHandler transactionHandler, IKbDocumentService kbDocumentService,
                                  @Lazy IDocumentAuditService documentAuditService, IDocumentAuditRequirementService auditRequirementService, ObjectMapper objectMapper,
                                  PdfHelper pdfHelper, OfficeHelper officeHelper,
                                  @Qualifier("previewTaskExecutor") ExecutorService previewTaskExecutor,
                                  SysUserMapper sysUserMapper,
                                  AiKnowledgeShareDeptMapper knowledgeShareDeptMapper,
                                  DeptAccessGuard deptAccessGuard,
                                  DocumentProcessConfig docProcessConfig,
                                  RedisCache redisCache) {
        this.ioThreadPool = ioThreadPool;
        this.aiKnowledgeMapper = aiKnowledgeMapper;
        this.aiChunksMapper = aiChunksMapper;
        this.documentHandleFactory = documentHandleFactory;
        this.transactionHandler = transactionHandler;
        this.kbDocumentService = kbDocumentService;
        this.documentAuditService = documentAuditService;
        this.auditRequirementService = auditRequirementService;
        this.objectMapper = objectMapper;
        this.pdfHelper = pdfHelper;
        this.officeHelper = officeHelper;
        this.previewTaskExecutor = previewTaskExecutor;
        this.sysUserMapper = sysUserMapper;
        this.knowledgeShareDeptMapper = knowledgeShareDeptMapper;
        this.deptAccessGuard = deptAccessGuard;
        this.docProcessConfig = docProcessConfig;
        this.redisCache = redisCache;
    }


    @Override
    public List<AiDocuments> selectAiDocumentsList(AiDocuments documents, boolean restrictToOwnAndEnabled, boolean excludePendingAudit) {
        if (documents == null || documents.getKnowledgeId() == null) {
            throw new IllegalArgumentException("知识库id不能为空");
        }
        LambdaQueryWrapper<AiDocuments> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.orderByDesc(AiDocuments::getUpdateTime);

        // 文档仅挂在 2 级知识库下；若传入 1 级父级，展开为其下所有 2 级子知识库，使选中父级时能列出全部文件。
        // 注意：调用方应在外层 startPage() 之前先调 resolveQueryKnowledgeIds 填好 knowledgeIds，
        //       否则此处展开查询会吃掉 PageHelper 的一次性分页（见 controller）。
        List<Long> knowledgeIds = documents.getKnowledgeIds();
        if (knowledgeIds == null || knowledgeIds.isEmpty()) {
            knowledgeIds = resolveQueryKnowledgeIds(documents.getKnowledgeId());
        }
        if (knowledgeIds.isEmpty()) {
            return new ArrayList<>();
        }
        queryWrapper.in(AiDocuments::getKnowledgeId, knowledgeIds);
        queryWrapper.like(StrUtil.isNotBlank(documents.getTitle()), AiDocuments::getTitle, documents.getTitle());
        if (StrUtil.isNotBlank(documents.getDocType())) {
            DocumentType documentType = DocumentType.fromType(documents.getDocType());
            queryWrapper.eq(AiDocuments::getDocType, documentType.getType());
        }
        if (StrUtil.isNotBlank(documents.getStatus())) {
            DocumentStatus documentStatus = DocumentStatus.fromStatus(documents.getStatus());
            queryWrapper.eq(AiDocuments::getStatus, documentStatus.getStatus());
        }
        if (restrictToOwnAndEnabled) {
            String currentUser = SecurityUtils.getUsername();
            queryWrapper.and(w -> w.eq(AiDocuments::getStatus, DocumentStatus.ENABLED.getStatus())
                    .or().eq(AiDocuments::getCreateBy, currentUser));
        }
        if (excludePendingAudit) {
            queryWrapper.apply(
                    "NOT EXISTS (SELECT 1 FROM ai_document_audit a WHERE a.document_id = ai_documents.id AND a.result = 'pending')");
        }
        List<AiDocuments> list = this.list(queryWrapper);
        fillCreateByName(list);
        return list;
    }

    /**
     * 按 createBy（user_name）批量回填 createByName（nick_name）。
     * 列表已带 createBy；查不到昵称时回退为 createBy 本身，确保前端 @创建人 始终有值。
     */
    private void fillCreateByName(List<AiDocuments> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<String> userNames = list.stream()
                .map(AiDocuments::getCreateBy)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .collect(Collectors.toList());
        if (userNames.isEmpty()) {
            return;
        }
        Map<String, String> nameMap = new HashMap<>();
        try {
            for (SysUser u : sysUserMapper.selectNickNameByUserNames(userNames)) {
                if (u != null && StrUtil.isNotBlank(u.getUserName())) {
                    nameMap.put(u.getUserName(), u.getNickName());
                }
            }
        } catch (Exception e) {
            log.warn("回填文档创建人昵称失败，回退为 user_name: {}", e.getMessage());
        }
        for (AiDocuments doc : list) {
            String uname = doc.getCreateBy();
            doc.setCreateByName(StrUtil.isNotBlank(uname) ? nameMap.getOrDefault(uname, uname) : null);
        }
    }

    /**
     * 文档仅挂在 2 级知识库下；若传入 1 级父级，展开为其下所有未删除的 2 级子知识库 id。
     * 返回空列表表示该父级下没有可用子级（列表应为空）。
     */
    @Override
    public List<Long> resolveQueryKnowledgeIds(Long knowledgeId) {
        if (knowledgeId == null) {
            return List.of();
        }
        AiKnowledge kb = aiKnowledgeMapper.selectById(knowledgeId);
        if (kb == null) {
            return List.of();
        }
        if (kb.getLevel() == null || kb.getLevel() == 2) {
            return List.of(knowledgeId);
        }
        List<AiKnowledge> children = aiKnowledgeMapper.selectList(
                Wrappers.lambdaQuery(AiKnowledge.class)
                        .eq(AiKnowledge::getParentId, knowledgeId)
                        .eq(AiKnowledge::getLevel, 2)
                        .eq(AiKnowledge::getDeleted, 0));
        return children.stream().map(AiKnowledge::getId).collect(Collectors.toList());
    }

    @Override
    public KnowledgeDocumentListContext resolveKnowledgeDocumentListContext(Long knowledgeId) {
        return resolveKnowledgeDocumentListContext(knowledgeId, false);
    }

    @Override
    public KnowledgeDocumentListContext resolveKnowledgeDocumentListContext(Long knowledgeId, boolean sharedView) {
        if (knowledgeId == null) {
            throw new IllegalArgumentException("知识库id不能为空");
        }
        AiKnowledge knowledge = aiKnowledgeMapper.selectById(knowledgeId);
        if (knowledge == null) {
            throw new IllegalArgumentException("知识库不存在或已被删除");
        }
        if (sharedView) {
            if (!SecurityUtils.isAdmin()
                    && !KnowledgeShareAccessHelper.isReadableByDept(
                    knowledge, SecurityUtils.getDeptId(),
                    knowledgeShareDeptMapper.selectDeptIdsByKnowledgeId(knowledgeId))) {
                throw new ServiceException("无权限访问该知识库");
            }
            return new KnowledgeDocumentListContext(true, false);
        }
        if (SecurityUtils.isAdmin()) {
            return new KnowledgeDocumentListContext(false, false);
        }
        if (!KnowledgeShareAccessHelper.isReadableByDept(
                knowledge, SecurityUtils.getDeptId(),
                knowledgeShareDeptMapper.selectDeptIdsByKnowledgeId(knowledgeId))) {
            throw new ServiceException("无权限访问该知识库");
        }
        boolean sharedReadonly = SecurityUtils.getDeptId() != null && knowledge.getDeptId() != null
                && !SecurityUtils.getDeptId().equals(knowledge.getDeptId());
        if (sharedReadonly) {
            return new KnowledgeDocumentListContext(true, false);
        }
        if (documentAuditService.isCurrentUserDeptLeader()) {
            return new KnowledgeDocumentListContext(false, false);
        }
        return new KnowledgeDocumentListContext(false, true);
    }

    @Override
    public List<AiDocuments> selectAiDocumentsListForKnowledge(AiDocuments documents, KnowledgeDocumentListContext context) {
        if (documents == null || documents.getKnowledgeId() == null) {
            throw new IllegalArgumentException("知识库id不能为空");
        }
        if (context == null) {
            context = resolveKnowledgeDocumentListContext(documents.getKnowledgeId());
        }
        AiDocuments query = new AiDocuments();
        query.setKnowledgeId(documents.getKnowledgeId());
        // 透传 controller 在 startPage 前展开好的 knowledgeIds，避免 selectAiDocumentsList 内部再查子库吃掉分页
        query.setKnowledgeIds(documents.getKnowledgeIds());
        query.setTitle(documents.getTitle());
        query.setDocType(documents.getDocType());
        if (context.isSharedReadonly()) {
            query.setStatus(DocumentStatus.ENABLED.getStatus());
        } else {
            query.setStatus(documents.getStatus());
        }
        List<AiDocuments> list = selectAiDocumentsList(
                query, context.isRestrictToOwnAndEnabled(), context.isSharedReadonly());
        if (list.isEmpty()) {
            return list;
        }
        List<Long> docIds = list.stream().map(AiDocuments::getId).toList();
        java.util.List<Long> idsWithPending = documentAuditService.getDocumentIdsWithPendingAudit(docIds);
        java.util.Map<Long, String> auditOps = documentAuditService.getMyPendingAuditOperations(docIds);
        for (AiDocuments doc : list) {
            if (idsWithPending.contains(doc.getId())) {
                doc.setHasPendingAudit(true);
                String op = auditOps.get(doc.getId());
                if (op != null) {
                    doc.setMyPendingAuditOperation(op);
                }
            }
        }
        return list;
    }

    /**
     * 查询文档详情。知识库文档列表点击文档名称时调用。
     * <p>始终返回「上一次审核通过」的内容，即文档绑定的可用内容：仅从 ai_documents + ai_chunks 读取，
     * 不涉及任何审核快照。编辑/删除申请提交时不会更新 chunks，审核通过后才写入，因此 chunks 中即为已通过内容。</p>
     */
    @Override
    public AiDocumentResponse getAiDocument(Long id, boolean enforceViewPermission) {
        AiDocuments documents = this.getById(id);
        if (documents == null) {
            throw new IllegalArgumentException("文档不存在");
        }
        if (enforceViewPermission) {
            String currentUser = SecurityUtils.getUsername();
            boolean canView = DocumentStatus.ENABLED.getStatus().equals(documents.getStatus())
                    || (currentUser != null && currentUser.equals(documents.getCreateBy()));
            if (!canView) {
                throw new com.wanji.common.exception.ServiceException("无权限查看该文档");
            }
        }
        AiDocumentResponse response = new AiDocumentResponse(documents);
        LambdaQueryWrapper<AiChunks> queryWrapper = Wrappers.lambdaQuery();
        queryWrapper.eq(AiChunks::getDocumentId, id);
        queryWrapper.orderByAsc(AiChunks::getPageNumber);
        List<AiChunks> chunks = this.aiChunksMapper.selectList(queryWrapper);
        response.setChunks(chunks);
        return response;
    }

    @Override
    public Map<String, Object> getDocumentStatusQuery(Long id) {
        AiDocuments doc = this.getById(id);
        if (doc == null) {
            throw new IllegalArgumentException("文档不存在");
        }
        // 与 getAiDocument 同口径的视图权限：管理员/部门负责人全量；否则仅「已启用」或「本人创建」可见
        if (!SecurityUtils.isAdmin()
                && !documentAuditService.isCurrentUserDeptLeader()
                && !DocumentStatus.ENABLED.getStatus().equals(doc.getStatus())
                && (SecurityUtils.getUsername() == null || !SecurityUtils.getUsername().equals(doc.getCreateBy()))) {
            throw new ServiceException("无权限查看该文档");
        }
        Map<String, Object> m = new HashMap<>();
        m.put("id", doc.getId());
        m.put("knowledgeId", doc.getKnowledgeId());
        m.put("title", doc.getTitle());
        m.put("docType", doc.getDocType());
        m.put("status", doc.getStatus());
        m.put("processError", doc.getProcessError());
        m.put("needAudit", doc.getNeedAudit());
        return m;
    }

    @Override
    public void createAiDocument(AiDocuments document) {
        createAiDocument(document, SecurityUtils.getUsername());
    }

    /**
     * 解析文档并落 chunk + ES 索引。HTTP 同步路径用 {@link SecurityUtils} 取操作人；
     * 调度器跨 Pod 执行（无安全上下文），显式传入操作人（文档创建者）用于 chunk.create_by。
     */
    private void createAiDocument(AiDocuments document, String operatorName) {
        // 处理文档
        DocumentType documentType = DocumentType.fromType(document.getDocType());
        DocumentHandleBase<AiDocuments, List<AiChunks>> documentHandle = documentHandleFactory.getDocumentHandle(documentType);
        List<AiChunks> chunks = documentHandle.doCallback(document);

        // 保存文档
        this.updateById(document);
        String createBy = StrUtil.isNotBlank(operatorName) ? operatorName : document.getCreateBy();
        chunks.forEach(chunk -> {
            chunk.setDocumentId(document.getId());
            chunk.setCreateBy(createBy);
        });
        this.aiChunksMapper.insert(chunks);
    }

    @Override
    public List<Long> batchCreateAiDocument(List<AiDocuments> documents) {
        if (documents == null || documents.isEmpty()) {
            return List.of();
        }
        // 请求线程：全量预校验（不落库），任一不合法则整体拒绝，避免半批登记后由调度器空跑。
        for (AiDocuments doc : documents) {
            checkKnowledgeLevel(doc);
            normalizeDocumentType(doc);
            assertKnowledgeWritable(doc.getKnowledgeId());
        }
        // 登记全部：只保存元数据（status=PROCESSING 等），不再异步 submit；
        // 真正的解析由文档处理调度器按全局并发上限领取执行（请求秒级返回，池满不阻塞）。
        boolean needAudit = auditRequirementService.needAuditForCurrentUser();
        String createBy = SecurityUtils.getUsername();
        Date now = new Date();
        List<Long> createdIds = new ArrayList<>(documents.size());
        for (AiDocuments doc : documents) {
            doc.setCreateBy(createBy);
            // 初始状态必须是 PROCESSING，不能是 ENABLED！
            doc.setStatus(DocumentStatus.PROCESSING.getStatus());
            doc.setProcessError(null);
            doc.setProcessRetryCount(0);
            doc.setRetryable(1);
            doc.setNextRetryAt(now);
            doc.setNeedAudit(needAudit);
            this.save(doc);
            createdIds.add(doc.getId());
            // TEXT：contentFormatted/contentPlain 不持久化到 ai_documents（exist=false），
            // 落一块临时 chunk 供调度器 reload 后恢复正文（复用回处理的恢复路径）。
            if (DocumentType.TEXT.getType().equals(doc.getDocType())) {
                persistTextProvisionalChunk(doc);
            }
        }
        return createdIds;
    }

    @Override
    public void createAndProcessSingleDocument(AiDocuments document) {
        checkKnowledgeLevel(document);
        normalizeDocumentType(document);
        assertKnowledgeWritable(document.getKnowledgeId());
        document.setCreateBy(SecurityUtils.getUsername());
        document.setStatus(DocumentStatus.PROCESSING.getStatus());
        document.setProcessError(null);
        this.save(document);
        try {
            this.transactionHandler.runInTransaction(() -> createAiDocument(document));
            if (!auditRequirementService.needAuditForCurrentUser()) {
                updateDocumentStatus(document.getId(), DocumentStatus.ENABLED, null);
                this.updateStatus(document.getId(), DocumentStatus.ENABLED.getStatus());
            } else {
                updateDocumentStatus(document.getId(), DocumentStatus.PENDING, null);
                documentAuditService.onDocumentEnteredPending(document.getId());
            }
        } catch (Exception e) {
            // 失败原因同样收敛成短而清晰（不落整坨异常 dump），同步失败错误栏可读
            String errorMsg = resolveFailureReason(e);
            log.error("同步处理文档失败, docId={}: {}", document.getId(), JSONUtil.toJsonStr(document), e);
            updateDocumentStatus(document.getId(), DocumentStatus.FAILED, errorMsg);
            throw e instanceof RuntimeException re ? re : new RuntimeException(errorMsg, e);
        }
    }

    private void checkKnowledgeLevel(AiDocuments documents) {
        AiKnowledge aiKnowledge = aiKnowledgeMapper.selectById(documents.getKnowledgeId());
        if (aiKnowledge == null || aiKnowledge.getLevel() != 2) {
            throw new IllegalArgumentException("知识库必须是2级");
        }
    }

    /**
     * 写入权限：当前用户部门须落在知识库归属部门树内（管理员/未登录/无归属库放行）。
     * 与只读的 {@link KnowledgeShareAccessHelper#isReadableByDept}（含共享部门）不同，写入仅限归属部门。
     */
    private void assertKnowledgeWritable(Long knowledgeId) {
        deptAccessGuard.assertKnowledgeWritable(knowledgeId);
    }

    /** 将 jpg/png 等扩展名统一为 image 等标准 doc_type */
    private void normalizeDocumentType(AiDocuments doc) {
        if (doc == null || StrUtil.isBlank(doc.getDocType())) {
            return;
        }
        DocumentType documentType = DocumentType.fromType(doc.getDocType());
        doc.setDocType(documentType.getType());
        assertOfficeConversionSupported(documentType);
    }

    /** 未配置 Office 转 PDF 服务时，拒绝需要该服务的旧版 Office 格式。 */
    private void assertOfficeConversionSupported(DocumentType documentType) {
        if ((documentType == DocumentType.DOC || documentType == DocumentType.PPT)
                && !officeHelper.isConfigured()) {
            throw new IllegalArgumentException(
                "未配置 Office 转 PDF 服务（file.office.url），暂不支持上传 .doc/.ppt，"
                    + "请先转换为 .docx/.pptx 后重试");
        }
    }

    @Override
    public void updateDocumentStatus(Long docId, DocumentStatus newStatus, String processError) {
        updateDocumentStatus(docId, newStatus, processError, SecurityUtils.getUsername());
    }

    /**
     * 状态转移更新。operatorName 为空时回退为文档创建人（调度器跨 Pod 执行时用）。
     */
    private void updateDocumentStatus(Long docId, DocumentStatus newStatus, String processError, String operatorName) {
        // 1. 查询当前状态（加锁 or 乐观锁）
        AiDocuments current = this.getById(docId);
        if (current == null) {
            throw new RuntimeException("文档不存在: " + docId);
        }

        DocumentStatus currentStatus = DocumentStatus.fromStatus(current.getStatus());
        log.info("更新文档状态: docId={}, from={}, to={}", docId, currentStatus.getStatus(), newStatus.getStatus());
        // 2. 校验状态转换合法性
        DocumentStateMachine.requireTransition(currentStatus, newStatus);

        // 3. 更新状态（建议加 version 乐观锁防并发冲突）
        AiDocuments update = new AiDocuments();
        update.setId(docId);
        update.setStatus(newStatus.getStatus());
        update.setProcessError(processError);
        update.setUpdateBy(StrUtil.isNotBlank(operatorName) ? operatorName : current.getCreateBy());

        boolean success = this.updateById(update);
        if (!success) {
            throw new RuntimeException("状态更新失败，可能已被其他操作修改");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateAiDocument(AiDocuments documents, boolean forResubmit) {
        AiDocuments document = this.getById(documents.getId());
        if (document == null) {
            throw new IllegalArgumentException("文档不存在");
        }
        assertKnowledgeWritable(document.getKnowledgeId());
        if (documentAuditService.getDocumentIdsWithPendingAudit(java.util.List.of(document.getId())).contains(document.getId())) {
            throw new ServiceException("该文档有待审核记录，请先撤回或等待审核完成后再操作");
        }

        DocumentType documentType = DocumentType.fromType(document.getDocType());
        String currentStatus = document.getStatus();
        boolean isEditAuditScope = documentType == DocumentType.TEXT
                && (DocumentStatus.ENABLED.getStatus().equals(currentStatus) || DocumentStatus.DISABLED.getStatus().equals(currentStatus));
        // TEXT 驳回/撤回后重新提交：走编辑审核，operation=edit（与非TEXT的 replaceFile 一致）
        boolean isResubmitEditScope = documentType == DocumentType.TEXT && forResubmit
                && (DocumentStatus.REJECTED.getStatus().equals(currentStatus) || DocumentStatus.WITHDRAWN.getStatus().equals(currentStatus));

        if (isResubmitEditScope) {
            if (!auditRequirementService.needAuditForCurrentUser()) {
                try {
                    java.util.Map<String, Object> snapshot = new java.util.HashMap<>();
                    snapshot.put("title", documents.getTitle());
                    snapshot.put("docType", document.getDocType());
                    snapshot.put("tags", documents.getTags());
                    snapshot.put("attachments", documents.getAttachments() != null ? documents.getAttachments() : "");
                    java.util.List<java.util.Map<String, Object>> chunksList = new java.util.ArrayList<>();
                    java.util.Map<String, Object> chunk = new java.util.HashMap<>();
                    chunk.put("contentPlain", documents.getContentPlain());
                    chunk.put("contentFormatted", documents.getContentFormatted());
                    chunk.put("pageNumber", 1);
                    chunksList.add(chunk);
                    snapshot.put("chunks", chunksList);
                    String contentSnapshot = objectMapper.writeValueAsString(snapshot);
                    applySnapshotToDocument(documents.getId(), contentSnapshot);
                    this.updateStatus(documents.getId(), DocumentStatus.ENABLED.getStatus());
                } catch (Exception e) {
                    throw new ServiceException("免审直接生效失败: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
                }
                return;
            }
            try {
                java.util.Map<String, Object> snapshot = new java.util.HashMap<>();
                snapshot.put("title", documents.getTitle());
                snapshot.put("docType", document.getDocType());
                snapshot.put("tags", documents.getTags());
                snapshot.put("attachments", documents.getAttachments() != null ? documents.getAttachments() : "");
                java.util.List<java.util.Map<String, Object>> chunksList = new java.util.ArrayList<>();
                java.util.Map<String, Object> chunk = new java.util.HashMap<>();
                chunk.put("contentPlain", documents.getContentPlain());
                chunk.put("contentFormatted", documents.getContentFormatted());
                chunk.put("pageNumber", 1);
                chunksList.add(chunk);
                snapshot.put("chunks", chunksList);
                String contentSnapshot = objectMapper.writeValueAsString(snapshot);
                documentAuditService.submitEditAudit(documents.getId(), contentSnapshot);
                updateDocumentStatus(documents.getId(), DocumentStatus.PENDING, null);
            } catch (Exception e) {
                throw new ServiceException("构建快照失败: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
            }
            return;
        }
        if (isEditAuditScope && !forResubmit) {
            if (!auditRequirementService.needAuditForCurrentUser()) {
                // 免审：直接更新文档并写 ES
                doDirectEditUpdate(documents, document);
                documentAuditService.recordEdit(documents.getId());
                return;
            }
            // 编辑审核：不更新文档，仅将请求体作为快照提交；审核通过后才写入
            try {
                java.util.Map<String, Object> snapshot = new java.util.HashMap<>();
                snapshot.put("title", documents.getTitle());
                snapshot.put("docType", document.getDocType());
                snapshot.put("tags", documents.getTags());
                snapshot.put("attachments", documents.getAttachments() != null ? documents.getAttachments() : "");
                java.util.List<java.util.Map<String, Object>> chunksList = new java.util.ArrayList<>();
                java.util.Map<String, Object> chunk = new java.util.HashMap<>();
                chunk.put("contentPlain", documents.getContentPlain());
                chunk.put("contentFormatted", documents.getContentFormatted());
                chunk.put("pageNumber", 1);
                chunksList.add(chunk);
                snapshot.put("chunks", chunksList);
                String contentSnapshot = objectMapper.writeValueAsString(snapshot);
                documentAuditService.submitEditAudit(documents.getId(), contentSnapshot);
            } catch (Exception e) {
                throw new ServiceException("构建快照失败: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
            }
            return;
        }

        // 非编辑审核范围：直接更新文档
        LambdaUpdateWrapper<AiDocuments> updateWrapper = Wrappers.lambdaUpdate(AiDocuments.class);
        updateWrapper.eq(AiDocuments::getId, documents.getId());
        updateWrapper.set(StrUtil.isNotBlank(documents.getTitle()), AiDocuments::getTitle, documents.getTitle());
        updateWrapper.set(AiDocuments::getUpdateBy, SecurityUtils.getUsername());
        if (documentType == DocumentType.TEXT) {
            updateWrapper.set(AiDocuments::getAttachments, documents.getAttachments() != null ? documents.getAttachments() : "");
            if (CollUtil.isNotEmpty(documents.getTags())) {
                try {
                    String tagsJson = this.objectMapper.writeValueAsString(documents.getTags());
                    updateWrapper.set(AiDocuments::getTags, tagsJson);
                } catch (Exception e) {
                    throw new RuntimeException("序列化 tags 失败", e);
                }
            }

            LambdaQueryWrapper<AiChunks> queryWrapper = Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, documents.getId()).orderByDesc(AiChunks::getPageNumber);
            List<AiChunks> aiChunks = this.aiChunksMapper.selectList(queryWrapper);
            if (CollUtil.isNotEmpty(aiChunks)) {
                LambdaUpdateWrapper<AiChunks> aiChunksLambdaUpdateWrapper = Wrappers.lambdaUpdate(AiChunks.class);
                AiChunks aiChunk = aiChunks.get(0);
                aiChunksLambdaUpdateWrapper.eq(AiChunks::getId, aiChunk.getId());
                boolean hasUpdateField = false;

                if (StrUtil.isNotBlank(documents.getContentPlain())) {
                    updateWrapper.set(AiDocuments::getFileSize, documents.getContentPlain().length());
                    aiChunksLambdaUpdateWrapper.set(AiChunks::getContentPlain, documents.getContentPlain());
                    String contentWithTitle = (StrUtil.isNotBlank(documents.getTitle()) ? "标题：" + documents.getTitle() + "\n" : "") + documents.getContentPlain();
                    String oldEsId = aiChunk.getEsDocId();
                    KbDocument kDocument = new KbDocument();
                    kDocument.setContent(contentWithTitle);
                    kDocument.setPageNumber(1);
                    kDocument.setStatus(DocumentStatus.ENABLED.getStatus());
                    KbDocument savedDoc = upsertDocumentByEsId(document.getKnowledgeId(), oldEsId, kDocument);
                    aiChunksLambdaUpdateWrapper.set(AiChunks::getEsDocId, savedDoc.getId());
                    kbDocumentService.refreshIndex(document.getKnowledgeId());
                    hasUpdateField = true;
                }
                if (StrUtil.isNotBlank(documents.getContentFormatted())) {
                    aiChunksLambdaUpdateWrapper.set(AiChunks::getContentFormatted, documents.getContentFormatted());
                    hasUpdateField = true;
                }
                if (hasUpdateField) {
                    aiChunksLambdaUpdateWrapper.set(AiChunks::getUpdateBy, SecurityUtils.getUsername());
                    aiChunksMapper.update(aiChunksLambdaUpdateWrapper);
                }
            }
        }
        this.update(updateWrapper);

        if (forResubmit) {
            return;
        }
        documentAuditService.recordEdit(documents.getId());
    }

    /** 免审时直接更新 TEXT 文档并写 ES */
    private void doDirectEditUpdate(AiDocuments documents, AiDocuments document) {
        LambdaUpdateWrapper<AiDocuments> updateWrapper = Wrappers.lambdaUpdate(AiDocuments.class);
        updateWrapper.eq(AiDocuments::getId, documents.getId());
        updateWrapper.set(StrUtil.isNotBlank(documents.getTitle()), AiDocuments::getTitle, documents.getTitle());
        updateWrapper.set(AiDocuments::getUpdateBy, SecurityUtils.getUsername());
        updateWrapper.set(AiDocuments::getAttachments, documents.getAttachments() != null ? documents.getAttachments() : "");
        if (CollUtil.isNotEmpty(documents.getTags())) {
            try {
                String tagsJson = this.objectMapper.writeValueAsString(documents.getTags());
                updateWrapper.set(AiDocuments::getTags, tagsJson);
            } catch (Exception e) {
                throw new RuntimeException("序列化 tags 失败", e);
            }
        }
        LambdaQueryWrapper<AiChunks> queryWrapper = Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, documents.getId()).orderByDesc(AiChunks::getPageNumber);
        List<AiChunks> aiChunks = this.aiChunksMapper.selectList(queryWrapper);
        if (CollUtil.isNotEmpty(aiChunks)) {
            LambdaUpdateWrapper<AiChunks> aiChunksLambdaUpdateWrapper = Wrappers.lambdaUpdate(AiChunks.class);
            AiChunks aiChunk = aiChunks.get(0);
            aiChunksLambdaUpdateWrapper.eq(AiChunks::getId, aiChunk.getId());
            boolean hasUpdateField = false;
            if (StrUtil.isNotBlank(documents.getContentPlain())) {
                updateWrapper.set(AiDocuments::getFileSize, documents.getContentPlain().length());
                aiChunksLambdaUpdateWrapper.set(AiChunks::getContentPlain, documents.getContentPlain());
                String contentWithTitle = (StrUtil.isNotBlank(documents.getTitle()) ? "标题：" + documents.getTitle() + "\n" : "") + documents.getContentPlain();
                String oldEsId = aiChunk.getEsDocId();
                KbDocument kDocument = new KbDocument();
                kDocument.setContent(contentWithTitle);
                kDocument.setPageNumber(1);
                kDocument.setStatus(DocumentStatus.ENABLED.getStatus());
                KbDocument savedDoc = upsertDocumentByEsId(document.getKnowledgeId(), oldEsId, kDocument);
                aiChunksLambdaUpdateWrapper.set(AiChunks::getEsDocId, savedDoc.getId());
                kbDocumentService.refreshIndex(document.getKnowledgeId());
                hasUpdateField = true;
            }
            if (StrUtil.isNotBlank(documents.getContentFormatted())) {
                aiChunksLambdaUpdateWrapper.set(AiChunks::getContentFormatted, documents.getContentFormatted());
                hasUpdateField = true;
            }
            if (hasUpdateField) {
                aiChunksLambdaUpdateWrapper.set(AiChunks::getUpdateBy, SecurityUtils.getUsername());
                aiChunksMapper.update(aiChunksLambdaUpdateWrapper);
            }
        }
        this.update(updateWrapper);
    }

    /**
     * 优先按已有 esDocId 覆盖写入；若无旧ID则新增。
     */
    private KbDocument upsertDocumentByEsId(Long knowledgeId, String existingEsDocId, KbDocument inputDoc) {
        if (StrUtil.isNotBlank(existingEsDocId)) {
            inputDoc.setId(existingEsDocId);
            kbDocumentService.updateDocument(knowledgeId, inputDoc);
            return inputDoc;
        }
        inputDoc.setId(null);
        return kbDocumentService.saveDocument(knowledgeId, inputDoc);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAiDocument(Long id) {
        AiDocuments aiDocument = this.getById(id);
        if (aiDocument == null) {
            return;
        }
        assertKnowledgeWritable(aiDocument.getKnowledgeId());
        if (documentAuditService.getDocumentIdsWithPendingAudit(java.util.List.of(id)).contains(id)) {
            throw new ServiceException("该文档有待审核记录，请先撤回或等待审核完成后再操作");
        }
        String status = aiDocument.getStatus();
        // 已启用/已禁用：按角色判断是否免审
        if (DocumentStatus.ENABLED.getStatus().equals(status) || DocumentStatus.DISABLED.getStatus().equals(status)) {
            if (!auditRequirementService.needAuditForCurrentUser()) {
                performSoftDelete(id);
                return;
            }
            documentAuditService.submitDeleteAudit(id);
            return;
        }
        // 其他状态（含 处理失败/failed、待审核/pending、已驳回/rejected、已撤回/withdrawn、正在处理/processing）：直接软删除，不走审批
        performSoftDelete(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void performSoftDelete(Long id) {
        AiDocuments aiDocument = this.getById(id);
        if (aiDocument == null) {
            return;
        }
        // 删除审核通过：先删除 ES 中的索引，再删除 chunks 和文档
        List<AiChunks> aiChunks = aiChunksMapper.selectList(Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, id));
        if (CollUtil.isNotEmpty(aiChunks)) {
            List<String> esIds = aiChunks.stream().map(AiChunks::getEsDocId).filter(StrUtil::isNotBlank).toList();
            if (!esIds.isEmpty()) {
                kbDocumentService.deleteByIds(aiDocument.getKnowledgeId(), esIds);
            }
            aiChunksMapper.delete(Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, id));
        }
        this.removeById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void withdrawAiDocument(Long id) {
        AiDocuments doc = this.getById(id);
        if (doc == null) {
            throw new ServiceException("文档不存在或已删除");
        }
        assertKnowledgeWritable(doc.getKnowledgeId());
        String currentUser = SecurityUtils.getUsername();
        if (currentUser == null) {
            throw new ServiceException("未登录");
        }
        String status = doc.getStatus();
        // 文档为 enabled/disabled 时：仅撤回审核记录，不改变文档状态（编辑/删除审核的申请人可操作）
        if (DocumentStatus.ENABLED.getStatus().equals(status) || DocumentStatus.DISABLED.getStatus().equals(status)) {
            documentAuditService.withdrawPendingAuditByApplicant(id);
            return;
        }
        if (!DocumentStatus.PENDING.getStatus().equals(status)) {
            throw new ServiceException("只能撤回待审核状态的文档");
        }
        // 撤回权限：最后一次提交/重新提交的人（update_by），若无则用创建人（create_by）
        String withdrawer = doc.getUpdateBy() != null ? doc.getUpdateBy() : doc.getCreateBy();
        if (!currentUser.equals(withdrawer)) {
            throw new ServiceException("仅最后一次提交该文档的人员可撤回");
        }
        documentAuditService.recordWithdraw(doc);
        updateDocumentStatus(id, DocumentStatus.WITHDRAWN, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, String status) {
        AiDocuments aiDocument = this.getById(id);
        if (aiDocument == null) {
            throw new IllegalArgumentException("文档不存在");
        }
        assertKnowledgeWritable(aiDocument.getKnowledgeId());
        updateStatus(id, status, SecurityUtils.getUsername());
    }

    /**
     * 修改文档状态；operatorName 为空时回退为文档创建人（调度器跨 Pod 执行时用）。
     */
    private void updateStatus(Long id, String status, String operatorName) {
        AiDocuments aiDocument = this.getById(id);
        if (aiDocument == null) {
            throw new IllegalArgumentException("文档不存在");
        }
        DocumentStatus documentStatus = DocumentStatus.fromStatus(status);
        updateDocumentStatus(id, documentStatus, null, operatorName);
        // 启用/禁用涉及逐 chunk embedding + ES 写入，大文档可能数分钟；事务内同步会拖死审核接口。
        // 状态先落库并快速返回，ES 在事务提交后异步同步。
        if (documentStatus == DocumentStatus.ENABLED || documentStatus == DocumentStatus.DISABLED) {
            String updateBy = StrUtil.isNotBlank(operatorName) ? operatorName : aiDocument.getCreateBy();
            Long knowledgeId = aiDocument.getKnowledgeId();
            String title = aiDocument.getTitle();
            scheduleEsSyncAfterCommit(id, knowledgeId, title, documentStatus, updateBy);
        }
    }

    /**
     * 事务提交后再异步同步 ES，避免未提交数据被读到，也不阻塞 HTTP。
     */
    private void scheduleEsSyncAfterCommit(Long documentId, Long knowledgeId, String title,
                                           DocumentStatus targetStatus, String updateBy) {
        TransmittableSecurityContext.capture();
        Runnable task = () -> {
            TransmittableSecurityContext.restore();
            try {
                syncDocumentChunksToEs(documentId, knowledgeId, title, targetStatus, updateBy);
            } catch (Exception e) {
                log.error("文档 ES 异步同步失败 docId={}, status={}", documentId, targetStatus.getStatus(), e);
            } finally {
                TransmittableSecurityContext.clear();
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(task, ioThreadPool);
                }
            });
        } else {
            CompletableFuture.runAsync(task, ioThreadPool);
        }
    }

    /**
     * 将文档 chunks 写入或移出 ES。执行前复核 DB 状态，避免启用入库未完成时又被禁用等竞态。
     */
    private void syncDocumentChunksToEs(Long documentId, Long knowledgeId, String title,
                                        DocumentStatus targetStatus, String updateBy) {
        AiDocuments current = this.getById(documentId);
        if (current == null) {
            log.warn("文档 ES 同步跳过：文档不存在 docId={}", documentId);
            return;
        }
        if (!targetStatus.getStatus().equals(current.getStatus())) {
            log.info("文档 ES 同步跳过：状态已变更 docId={}, expected={}, actual={}",
                    documentId, targetStatus.getStatus(), current.getStatus());
            return;
        }
        List<AiChunks> aiChunks = aiChunksMapper.selectList(
                Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, documentId));
        if (CollUtil.isEmpty(aiChunks)) {
            log.info("文档 ES 同步跳过：无 chunk docId={}", documentId);
            return;
        }
        long t0 = System.currentTimeMillis();
        if (targetStatus == DocumentStatus.ENABLED) {
            log.info("文档 ES 异步入库开始 docId={}, chunks={}", documentId, aiChunks.size());
            for (AiChunks item : aiChunks) {
                KbDocument kbDocument = new KbDocument();
                String contentWithTitle = (StrUtil.isNotBlank(title) ? "标题：" + title + "\n" : "")
                        + item.getContentPlain();
                kbDocument.setContent(contentWithTitle);
                kbDocument.setPageNumber(item.getPageNumber());
                kbDocument.setStatus(DocumentStatus.ENABLED.getStatus());
                KbDocument saved = upsertDocumentByEsId(knowledgeId, item.getEsDocId(), kbDocument);
                LambdaUpdateWrapper<AiChunks> w = Wrappers.lambdaUpdate(AiChunks.class);
                w.eq(AiChunks::getId, item.getId());
                w.set(AiChunks::getEsDocId, saved.getId());
                w.set(AiChunks::getUpdateBy, updateBy);
                aiChunksMapper.update(w);
            }
            kbDocumentService.refreshIndex(knowledgeId);
            log.info("文档 ES 异步入库完成 docId={}, chunks={}, ms={}",
                    documentId, aiChunks.size(), System.currentTimeMillis() - t0);
        } else if (targetStatus == DocumentStatus.DISABLED) {
            log.info("文档 ES 异步下架开始 docId={}, chunks={}", documentId, aiChunks.size());
            List<String> esIds = aiChunks.stream().map(AiChunks::getEsDocId).toList();
            kbDocumentService.deleteByIds(knowledgeId, esIds);
            for (AiChunks item : aiChunks) {
                LambdaUpdateWrapper<AiChunks> w = Wrappers.lambdaUpdate(AiChunks.class);
                w.eq(AiChunks::getId, item.getId());
                w.set(AiChunks::getEsDocId, null);
                w.set(AiChunks::getUpdateBy, updateBy);
                aiChunksMapper.update(w);
            }
            log.info("文档 ES 异步下架完成 docId={}, chunks={}, ms={}",
                    documentId, aiChunks.size(), System.currentTimeMillis() - t0);
        }
    }


    @Override
    public Optional<AiDocuments> getDocumentByEsId(String esDocId) {
        AiChunks chunks = this.aiChunksMapper.selectOne(Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getEsDocId, esDocId));
        if (chunks != null && chunks.getDocumentId() != null) {
            AiDocuments aiDocuments = this.getById(chunks.getDocumentId());
            if (aiDocuments != null) {
                return Optional.of(aiDocuments);
            }
            log.error("AiDocuments文档不存在,aiDocumentId：{},esId: {}", esDocId, chunks.getDocumentId());
            return Optional.empty();
        }
        log.error("AiChunks文档不存在:{}", esDocId);
        return Optional.empty();
    }

    @Override
    public java.util.Map<String, AiDocuments> getDocumentsByEsIds(List<String> esDocIds) {
        if (CollUtil.isEmpty(esDocIds)) {
            return java.util.Collections.emptyMap();
        }

        // 批量查询AiChunks
        List<AiChunks> chunksList = this.aiChunksMapper.selectList(
                Wrappers.lambdaQuery(AiChunks.class)
                        .in(AiChunks::getEsDocId, esDocIds));

        if (CollUtil.isEmpty(chunksList)) {
            return java.util.Collections.emptyMap();
        }

        // 提取所有的documentId
        List<Long> documentIds = chunksList.stream()
                .map(AiChunks::getDocumentId)
                .filter(id -> id != null)
                .distinct()
                .collect(java.util.stream.Collectors.toList());

        if (CollUtil.isEmpty(documentIds)) {
            return java.util.Collections.emptyMap();
        }

        // 批量查询AiDocuments
        List<AiDocuments> documentsList = this.listByIds(documentIds);
        java.util.Map<Long, AiDocuments> documentMap = documentsList.stream()
                .collect(java.util.stream.Collectors.toMap(AiDocuments::getId, doc -> doc, (k1, k2) -> k1));

        // 构建esDocId到AiDocuments的映射
        java.util.Map<String, AiDocuments> result = new java.util.HashMap<>();
        for (AiChunks chunk : chunksList) {
            if (chunk.getEsDocId() != null && chunk.getDocumentId() != null) {
                AiDocuments doc = documentMap.get(chunk.getDocumentId());
                if (doc != null) {
                    result.put(chunk.getEsDocId(), doc);
                }
            }
        }

        return result;
    }

    @Override
    public void rehandleAiDocument(Long id) {
        AiDocuments document = this.getById(id);
        if (document == null) {
            throw new IllegalArgumentException("文档不存在");
        }
        assertKnowledgeWritable(document.getKnowledgeId());
        String status = document.getStatus();
        // 允许对 enabled / disabled / failed 的文档重新处理。
        // processing / pending / rejected / withdrawn 等流转中状态不允许，避免与审核/解析流程冲突。
        boolean statusOk = DocumentStatus.ENABLED.getStatus().equals(status)
                || DocumentStatus.DISABLED.getStatus().equals(status)
                || DocumentStatus.FAILED.getStatus().equals(status);
        if (!statusOk) {
            throw new IllegalArgumentException("当前文档状态不支持重新处理");
        }
        // 仅复位并登记，交调度器处理：幂等清理（删旧 ES+chunks 再重跑解析）由调度器统一执行。
        boolean needAudit = auditRequirementService.needAuditForCurrentUser();
        LambdaUpdateWrapper<AiDocuments> u = Wrappers.lambdaUpdate(AiDocuments.class);
        u.eq(AiDocuments::getId, id)
                .set(AiDocuments::getStatus, DocumentStatus.PROCESSING.getStatus())
                .set(AiDocuments::getProcessRetryCount, 0)
                .set(AiDocuments::getRetryable, 1)
                .set(AiDocuments::getNextRetryAt, new Date())
                .set(AiDocuments::getNeedAudit, needAudit)
                .set(AiDocuments::getProcessError, "开始重新处理")
                .set(AiDocuments::getUpdateBy, SecurityUtils.getUsername());
        this.update(u);
    }

    // ==================== 文档处理调度器（worker 侧） ====================

    /**
     * 领取一批「可处理」文档（初始 / 自动重试 / 自动重试后的继续）。
     * <p>`next_retry_at IS NULL OR next_retry_at<=now` 统一作为领取门槛：初次登记、手动重新处理、以及退避到期的自动重试
     * 都会在登记时置为 now；瞬时类失败由 {@link #handleProcessFailure} 写入 now+退避；NULL 视为立即可领
     * （避免 SQL 中 NULL 比较为 UNKNOWN 使文档对调度器隐形）。
     * 真正防并发由调度器的每个文档 Redis 锁负责，本方法只负责把候选捞出来。</p>
     */
    @Override
    public List<AiDocuments> claimProcessCandidates(int limit, int retryMax) {
        Date now = new Date();
        LambdaQueryWrapper<AiDocuments> q = Wrappers.lambdaQuery();
        // 注意：分支间必须用 .or() 链接（外层 .and(w->...) 负责整体加括号），不能用 .and(a).or().and(b)
        // 否则 MP 会把 or() 之后的 and(consumer) 又以 AND 连接，导致两个分支永远同时成立、选不中任何文档。
        q.and(w -> w
                .eq(AiDocuments::getStatus, DocumentStatus.PROCESSING.getStatus())
                .and(nr -> nr.isNull(AiDocuments::getNextRetryAt).or().le(AiDocuments::getNextRetryAt, now))
                .or()
                .eq(AiDocuments::getStatus, DocumentStatus.FAILED.getStatus())
                .eq(AiDocuments::getRetryable, 1)
                .lt(AiDocuments::getProcessRetryCount, retryMax)
                .and(nr -> nr.isNull(AiDocuments::getNextRetryAt).or().le(AiDocuments::getNextRetryAt, now)));
        q.orderByAsc(AiDocuments::getId);
        q.last("LIMIT " + Math.max(1, limit));
        return this.list(q);
    }

    /** {@inheritDoc} */
    @Override
    public long countQueued() {
        Date now = new Date();
        LambdaQueryWrapper<AiDocuments> q = Wrappers.lambdaQuery();
        q.and(w -> w
                .eq(AiDocuments::getStatus, DocumentStatus.PROCESSING.getStatus())
                .and(nr -> nr.isNull(AiDocuments::getNextRetryAt).or().le(AiDocuments::getNextRetryAt, now))
                .or()
                .eq(AiDocuments::getStatus, DocumentStatus.FAILED.getStatus())
                .eq(AiDocuments::getRetryable, 1)
                .lt(AiDocuments::getProcessRetryCount, docProcessConfig.getRetryMax())
                .and(nr -> nr.isNull(AiDocuments::getNextRetryAt).or().le(AiDocuments::getNextRetryAt, now)));
        return this.count(q);
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, Object> getProcessQueueStatus() {
        // 正在处理 = Redis 原子计数器（与 DocumentProcessScheduler 心跳同源，key 字面量一致）
        Object v = redisCache.redisTemplate.opsForValue().get("doc:process:inflight");
        long processing = v == null ? 0 : Math.max(0, Long.parseLong(v.toString()));
        // 待处理 = 可领取总数 − 正在处理，与心跳日志口径一致
        long queued = Math.max(0, countQueued() - processing);
        Map<String, Object> m = new HashMap<>();
        m.put("processing", processing);
        m.put("queued", queued);
        m.put("maxConcurrency", docProcessConfig.getMaxConcurrency());
        return m;
    }

    /**
     * 调度器 worker：领取后执行一次完整处理（幂等清理 → 解析落块 → 终态/重试）。
     * 由 {@link com.wanji.know.document.DocumentProcessScheduler} 在 documentProcessExecutor 上调用，
     * 线程内无 Spring Security 上下文，操作人取文档 createBy，审计决策读登记的 need_audit。
     */
    @Override
    public void processDocumentFromDispatcher(Long docId) {
        // 状态守卫：仅 PROCESSING/FAILED 可进入本轮处理，防止与用户并发操作（删除/替换）冲突。
        if (!markProcessing(docId)) {
            log.warn("调度器领取失败/状态已变，docId={}", docId);
            return;
        }
        AiDocuments doc = this.getById(docId);
        if (doc == null) {
            log.warn("调度器领取文档不存在 docId={}", docId);
            return;
        }
        String operator = doc.getCreateBy();
        try {
            // 幂等清理：崩溃残留/重试均安全，先清旧 ES+chunks 再解析，避免半截数据重复。
            cleanupChunksAndEsForReprocess(doc);
        } catch (Exception e) {
            handleProcessFailure(docId, doc, e);
            return;
        }
        try {
            this.transactionHandler.runInTransaction(() -> createAiDocument(doc, operator));
            if (!Boolean.TRUE.equals(doc.getNeedAudit())) {
                updateDocumentStatus(docId, DocumentStatus.ENABLED, null, operator);
                this.updateStatus(docId, DocumentStatus.ENABLED.getStatus(), operator);
            } else {
                updateDocumentStatus(docId, DocumentStatus.PENDING, null, operator);
                documentAuditService.onDocumentEnteredPending(docId);
            }
            resetRetryStateOnSuccess(docId);
            log.info("文档调度处理成功 docId={} title={}", docId, doc.getTitle());
        } catch (Exception e) {
            handleProcessFailure(docId, doc, e);
        }
    }

    /** 将文档置为 PROCESSING（仅 PROCESSING/FAILED 状态可进入）；返回是否落库成功。 */
    private boolean markProcessing(Long docId) {
        LambdaUpdateWrapper<AiDocuments> u = Wrappers.lambdaUpdate(AiDocuments.class);
        u.eq(AiDocuments::getId, docId)
                .in(AiDocuments::getStatus,
                        DocumentStatus.PROCESSING.getStatus(), DocumentStatus.FAILED.getStatus())
                .set(AiDocuments::getStatus, DocumentStatus.PROCESSING.getStatus())
                .set(AiDocuments::getUpdateTime, new Date());
        return this.update(u);
    }

    /**
     * 幂等清理：TEXT 先恢复 content（不持久化，需从现有 chunk 读回），再删旧 ES + chunk。
     */
    private void cleanupChunksAndEsForReprocess(AiDocuments doc) {
        List<AiChunks> chunks = aiChunksMapper.selectList(
                Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, doc.getId()));
        if (CollUtil.isEmpty(chunks)) {
            return;
        }
        if (DocumentType.TEXT.getType().equals(doc.getDocType())) {
            AiChunks firstChunk = chunks.get(0);
            if (firstChunk != null) {
                doc.setContentFormatted(firstChunk.getContentFormatted());
                doc.setContentPlain(firstChunk.getContentPlain());
            }
        }
        List<String> esIds = chunks.stream().map(AiChunks::getEsDocId).filter(StrUtil::isNotBlank).toList();
        if (!esIds.isEmpty()) {
            kbDocumentService.deleteByIds(doc.getKnowledgeId(), esIds);
        }
        // 按 documentId 删除（deleteByIds(List<实体>) 在本 MP 版本下按原始 id 处理、对实体静默失效，不能用于清理）
        aiChunksMapper.delete(Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, doc.getId()));
    }

    /** TEXT：持久化一块临时 chunk 供调度器 reload 后恢复正文（content 不落 ai_documents 表）。 */
    private void persistTextProvisionalChunk(AiDocuments doc) {
        if (doc.getId() == null || StrUtil.isBlank(doc.getContentPlain())) {
            return;
        }
        AiChunks chunk = new AiChunks();
        chunk.setDocumentId(doc.getId());
        chunk.setPageNumber(1);
        chunk.setContentPlain(doc.getContentPlain());
        chunk.setContentFormatted(StrUtil.isNotBlank(doc.getContentFormatted())
                ? doc.getContentFormatted() : doc.getContentPlain());
        chunk.setCreateBy(doc.getCreateBy());
        aiChunksMapper.insert(chunk);
    }

    /** 处理成功：复位重试状态（下次失败重新从退避序列开始）。 */
    private void resetRetryStateOnSuccess(Long docId) {
        LambdaUpdateWrapper<AiDocuments> u = Wrappers.lambdaUpdate(AiDocuments.class);
        u.eq(AiDocuments::getId, docId)
                .set(AiDocuments::getProcessRetryCount, 0)
                .set(AiDocuments::getNextRetryAt, null)
                .set(AiDocuments::getRetryable, 1);
        this.update(u);
    }

    /**
     * 统一失败处理：写 error + 递增重试计数 + 退避登记。
     * 瞬时类失败且在重试上限内 → FAILED(可重试, next_retry_at=now+退避)；否则终态 FAILED 仅手动。
     */
    private void handleProcessFailure(Long docId, AiDocuments doc, Throwable e) {
        // 失败原因用 resolveFailureReason 收敛成「短、清晰」的文案写库：不落整坨 MyBatis dump，
        // 死锁/网络/文件缺失给中文定性，其余取根因首行并截断
        String errorMsg = resolveFailureReason(e);
        log.error("文档处理失败, docId={}: {}", docId, errorMsg, e);
        boolean retryable = isRetryableFailure(e);
        int cur = doc.getProcessRetryCount() == null ? 0 : doc.getProcessRetryCount();
        int nextCount = cur + 1;
        boolean willRetry = retryable && nextCount < docProcessConfig.getRetryMax();
        LambdaUpdateWrapper<AiDocuments> u = Wrappers.lambdaUpdate(AiDocuments.class);
        u.eq(AiDocuments::getId, docId)
                .eq(AiDocuments::getStatus, DocumentStatus.PROCESSING.getStatus()) // 仅仍为 PROCESSING 时置失败
                .set(AiDocuments::getStatus, DocumentStatus.FAILED.getStatus())
                .set(AiDocuments::getProcessError, errorMsg)
                .set(AiDocuments::getProcessRetryCount, nextCount)
                .set(AiDocuments::getRetryable, willRetry ? 1 : 0);
        if (willRetry) {
            long backoffMin = backoffMinutesFor(nextCount);
            u.set(AiDocuments::getNextRetryAt, new Date(System.currentTimeMillis() + backoffMin * 60_000L));
            log.info("文档将自动重试 docId={}, 第{}/{}次, 下次{}分钟", docId, nextCount, docProcessConfig.getRetryMax(), backoffMin);
        } else {
            u.set(AiDocuments::getNextRetryAt, null);
            log.info("文档处理终态失败(不自动重试/重试超限), docId={}", docId);
        }
        this.update(u);
    }

    /** process_error 文案长度上限（字符），防止写入整坨异常/指令 dump */
    private static final int PROCESS_ERROR_MAX_CHARS = 300;

    /**
     * 把处理失败收敛成「短、清晰」的原因串，供写入 {@code process_error}。
     * <p>不做整坨异常 dump（如 MyBatis 会把死锁翻译成一大段 {@code ### Error updating...}）：
     * <ol>
     *   <li>扫整条 cause 链，对已知基础设施异常给中文定性（比机器原文更直观）；</li>
     *   <li>其余取「首个单行、非空、非 '#' 引导串」的有意义消息（恰好保留代码里抛的中文，
     *       如「文件不存在: /path」「Excel 文档解析失败」），并截断到 {@link #PROCESS_ERROR_MAX_CHARS}；</li>
     *   <li>整条链都无可用消息时回退到异常类名。</li>
     * </ol>
     */
    private String resolveFailureReason(Throwable e) {
        if (e == null) {
            return "未知异常";
        }
        // 1) 基础设施异常中文定性（扫描 cause 链，越早命中越贴内层）
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof DeadlockLoserDataAccessException
                    || t instanceof CannotAcquireLockException) {
                return "并发处理冲突（数据库死锁），已自动排程重试";
            }
            if (t instanceof java.net.SocketTimeoutException
                    || t instanceof java.net.ConnectException
                    || t instanceof java.net.UnknownHostException
                    || t instanceof java.net.SocketException) {
                return "网络/模型服务调用超时或不可达";
            }
            if (t instanceof java.nio.file.NoSuchFileException
                    || t instanceof java.io.FileNotFoundException) {
                return "文件不存在";
            }
        }
        // 2) 兜底：首个「单行、非空、非 '#' 引导串」的有意义消息
        String best = "";
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = t.getMessage();
            if (StrUtil.isBlank(m)) {
                continue;
            }
            int nl = m.indexOf('\n');
            String first = (nl > 0 ? m.substring(0, nl) : m).trim();
            if (StrUtil.isBlank(first) || first.startsWith("#")) {
                continue;
            }
            if (first.length() <= PROCESS_ERROR_MAX_CHARS) {
                return first;
            }
            if (best.isEmpty()) {
                best = first;
            }
        }
        if (!best.isEmpty()) {
            return best.length() > PROCESS_ERROR_MAX_CHARS
                    ? best.substring(0, PROCESS_ERROR_MAX_CHARS) + "…"
                    : best;
        }
        return e.getClass().getSimpleName();
    }

    /** 第 count 次重试对应的退避分钟数：1→1min, 2→10min, 3→1h, 4+→6h。 */
    private long backoffMinutesFor(int count) {
        List<Integer> seq = docProcessConfig.getBackoffMinutes();
        int idx = Math.min(Math.max(count - 1, 0), seq.size() - 1);
        return seq.get(idx);
    }

    /**
     * 判定失败是否可由调度器自动重试：仅透明网络/超时/ES/Redis/模型等瞬时异常可重试；
     * 确定类（参数校验、业务异常、文件损坏/解析空等）与未知异常默认不重试，直接终态。
     * 注意：并发重处理下同文档 DELETE+INSERT 极易撞 MySQL 死锁（DeadlockLoser/CannotAcquireLock），
     * 这类锁竞争是瞬时的、重试即成功，必须归为重试——否则会被误判为终态失败。
     */
    private boolean isRetryableFailure(Throwable e) {
        Throwable cur = e;
        int depth = 0;
        while (cur != null && depth++ < 20) {
            if (cur instanceof IllegalArgumentException || cur instanceof ServiceException) {
                return false;
            }
            String cls = cur.getClass().getName();
            String msg = String.valueOf(cur.getMessage());
            // MySQL 死锁/锁获取失败：瞬时锁竞争，非业务错误，应自动重试
            if (cur instanceof DeadlockLoserDataAccessException
                    || cur instanceof CannotAcquireLockException) {
                return true;
            }
            if (cur instanceof java.net.SocketException
                    || cur instanceof java.net.SocketTimeoutException
                    || cur instanceof java.net.ConnectException
                    || cur instanceof java.net.UnknownHostException) {
                return true;
            }
            String m = msg.toLowerCase();
            if (cls.contains("ConnectTransportException") || cls.contains("EsRejected")
                    || cls.contains("RetryableElasticsearch")
                    || cls.contains(".RedisConnection") || cls.contains("redis.clients")) {
                return true;
            }
            if (m.contains("connection refused") || m.contains("connect timed out")
                    || m.contains("read timed out") || m.contains("timed out") || m.contains("timeout")
                    || m.contains("network is unreachable") || m.contains("es_rejected_execution_exception")
                    || m.contains("cannot obtain connection") || m.contains("waiting for connection")
                    || m.contains("429") || m.contains("503") || m.contains("unavailable")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    /** 非 TEXT 重新上传允许的扩展名 */
    private static final String[] REPLACE_FILE_EXTENSIONS = {
            "pdf", "docx", "xlsx", "xls", "pptx", "jpg", "jpeg", "png", "bmp", "gif"
    };

    /** 重新上传解析超时（分钟） */
    private static final int REPLACE_PARSE_TIMEOUT_MINUTES = 5;

    @Override
    public void replaceFile(Long id, MultipartFile file) {
        AiDocuments document = this.getById(id);
        if (document == null) {
            throw new IllegalArgumentException("文档不存在");
        }
        assertKnowledgeWritable(document.getKnowledgeId());
        if (documentAuditService.getDocumentIdsWithPendingAudit(java.util.List.of(id)).contains(id)) {
            throw new ServiceException("该文档有待审核记录，请先撤回或等待审核完成后再操作");
        }
        DocumentType documentType = DocumentType.fromType(document.getDocType());
        if (documentType == DocumentType.TEXT) {
            throw new IllegalArgumentException("文本文档不支持重新上传，请使用编辑功能");
        }
        String status = document.getStatus();
        boolean statusAllowed = DocumentStatus.ENABLED.getStatus().equals(status)
                || DocumentStatus.DISABLED.getStatus().equals(status)
                || DocumentStatus.REJECTED.getStatus().equals(status)
                || DocumentStatus.WITHDRAWN.getStatus().equals(status);
        if (!statusAllowed) {
            throw new IllegalArgumentException("当前文档状态不允许重新上传，仅已启用/已禁用/已驳回/已撤回时可操作");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的文件");
        }

        final String newFilePath;
        try {
            String baseDir = WanjiConfig.getProfile();
            String uploaded = FileUploadUtils.upload(baseDir, file, REPLACE_FILE_EXTENSIONS);
            newFilePath = (uploaded != null) ? uploaded.replaceAll("/+", "/").trim() : null;
        } catch (Exception e) {
            throw new ServiceException("文件上传失败: " + e.getMessage());
        }
        if (newFilePath == null) {
            throw new ServiceException("文件上传失败");
        }

        // 通过前不替换：仅解析，存快照，不更新文档、不删旧 chunks
        AiDocuments docForParse = new AiDocuments();
        docForParse.setId(document.getId());
        docForParse.setKnowledgeId(document.getKnowledgeId());
        docForParse.setTitle(document.getTitle());
        docForParse.setDocType(document.getDocType());
        docForParse.setFilePath(newFilePath);
        docForParse.setAttachments(document.getAttachments());
        // 审核快照需在同线程拿到 htmlPath；与主流程异步预览解耦后的折中方案
        docForParse.setSynchronousHtmlPreview(true);

        TransmittableSecurityContext.capture();
        try {
            CompletableFuture<java.util.Map<String, Object>> future = CompletableFuture.supplyAsync(() -> {
                TransmittableSecurityContext.restore();
                DocumentHandleBase<AiDocuments, List<AiChunks>> handle = documentHandleFactory.getDocumentHandle(documentType);
                List<AiChunks> newChunks = handle.doCallback(docForParse);
                java.util.Map<String, Object> snapshot = new java.util.HashMap<>();
                snapshot.put("title", docForParse.getTitle());
                snapshot.put("docType", docForParse.getDocType());
                snapshot.put("filePath", newFilePath);
                snapshot.put("htmlPath", docForParse.getHtmlPath());
                snapshot.put("fileSize", docForParse.getFileSize() != null ? docForParse.getFileSize() : file.getSize());
                snapshot.put("totalPages", docForParse.getTotalPages());
                snapshot.put("attachments", docForParse.getAttachments());
                java.util.List<java.util.Map<String, Object>> chunksList = new java.util.ArrayList<>();
                for (AiChunks c : newChunks) {
                    java.util.Map<String, Object> chunk = new java.util.HashMap<>();
                    chunk.put("contentFormatted", c.getContentFormatted());
                    chunk.put("contentPlain", c.getContentPlain());
                    chunk.put("pageNumber", c.getPageNumber());
                    chunksList.add(chunk);
                }
                snapshot.put("chunks", chunksList);
                return snapshot;
            }, ioThreadPool);
            java.util.Map<String, Object> snapshot = future.get(REPLACE_PARSE_TIMEOUT_MINUTES, TimeUnit.MINUTES);
            String contentSnapshot = objectMapper.writeValueAsString(snapshot);
            if (!auditRequirementService.needAuditForCurrentUser()) {
                applySnapshotToDocument(id, contentSnapshot);
                if (DocumentStatus.ENABLED.getStatus().equals(status)) {
                    this.updateStatus(id, DocumentStatus.ENABLED.getStatus());
                } else if (DocumentStatus.DISABLED.getStatus().equals(status)) {
                    // 保持 DISABLED，不写 ES
                } else if (DocumentStatus.REJECTED.getStatus().equals(status) || DocumentStatus.WITHDRAWN.getStatus().equals(status)) {
                    updateDocumentStatus(id, DocumentStatus.ENABLED, null);
                    this.updateStatus(id, DocumentStatus.ENABLED.getStatus());
                }
                return;
            }
            documentAuditService.submitEditAudit(id, contentSnapshot);
            // rejected/withdrawn 重新上传后，文档状态需同步为 pending，与审核记录一致
            if (DocumentStatus.REJECTED.getStatus().equals(status) || DocumentStatus.WITHDRAWN.getStatus().equals(status)) {
                updateDocumentStatus(id, DocumentStatus.PENDING, null);
            }
        } catch (TimeoutException e) {
            log.error("替换文件解析超时, docId={}", id);
            throw new ServiceException("文档解析超时，请稍后重试");
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            String errorMsg = cause != null ? cause.getMessage() : e.getMessage();
            if (errorMsg == null) {
                errorMsg = "解析失败";
            }
            log.error("替换文件后解析失败, docId={}: {}", id, errorMsg, cause);
            throw new ServiceException("解析失败: " + errorMsg);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("操作已中断");
        } catch (Exception e) {
            if (e instanceof ServiceException) {
                throw (ServiceException) e;
            }
            log.error("replaceFile 构建快照失败, docId={}", id, e);
            throw new ServiceException("处理失败: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applySnapshotToDocument(Long documentId, String contentSnapshotJson) {
        if (StrUtil.isBlank(contentSnapshotJson)) {
            return;
        }
        try {
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> snapshot = objectMapper.readValue(contentSnapshotJson,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
            AiDocuments document = this.getById(documentId);
            if (document == null) {
                return;
            }
            // 非 TEXT：有 filePath 则替换文件与 chunks
            String filePath = (String) snapshot.get("filePath");
            if (StrUtil.isNotBlank(filePath)) {
                document.setFilePath(filePath);
                document.setHtmlPath((String) snapshot.get("htmlPath"));
                Object fs = snapshot.get("fileSize");
                document.setFileSize(fs != null ? (fs instanceof Number ? ((Number) fs).longValue() : Long.parseLong(fs.toString())) : null);
                Object tp = snapshot.get("totalPages");
                document.setTotalPages(tp != null ? (tp instanceof Number ? ((Number) tp).intValue() : Integer.parseInt(tp.toString())) : null);
                this.updateById(document);
                // 删除旧 chunks 和 ES
                List<AiChunks> oldChunks = aiChunksMapper.selectList(Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, documentId));
                if (CollUtil.isNotEmpty(oldChunks)) {
                    List<String> esIds = oldChunks.stream().map(AiChunks::getEsDocId).filter(StrUtil::isNotBlank).toList();
                    if (!esIds.isEmpty()) {
                        kbDocumentService.deleteByIds(document.getKnowledgeId(), esIds);
                    }
                    aiChunksMapper.delete(Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, documentId));
                }
                @SuppressWarnings("unchecked")
                List<java.util.Map<String, Object>> chunksList = (List<java.util.Map<String, Object>>) snapshot.get("chunks");
                if (CollUtil.isNotEmpty(chunksList)) {
                    String createBy = SecurityUtils.getUsername();
                    int pageNum = 1;
                    for (java.util.Map<String, Object> cm : chunksList) {
                        AiChunks chunk = new AiChunks();
                        chunk.setDocumentId(documentId);
                        Object pn = cm.get("pageNumber");
                        chunk.setPageNumber(pn != null ? (pn instanceof Number ? ((Number) pn).intValue() : Integer.parseInt(pn.toString())) : pageNum);
                        chunk.setContentFormatted((String) cm.get("contentFormatted"));
                        chunk.setContentPlain((String) cm.get("contentPlain"));
                        chunk.setCreateBy(createBy);
                        aiChunksMapper.insert(chunk);
                        pageNum++;
                    }
                }
            } else {
                // TEXT：仅更新 title、tags、attachments、chunks
                if (snapshot.get("title") != null) {
                    document.setTitle(snapshot.get("title").toString());
                }
                if (snapshot.get("tags") != null) {
                    try {
                        @SuppressWarnings("unchecked")
                        List<String> tags = objectMapper.convertValue(snapshot.get("tags"), new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
                        document.setTags(tags);
                    } catch (Exception ignored) {}
                }
                if (snapshot.get("attachments") != null) {
                    document.setAttachments(snapshot.get("attachments").toString());
                }
                this.updateById(document);
                @SuppressWarnings("unchecked")
                List<java.util.Map<String, Object>> chunksList = (List<java.util.Map<String, Object>>) snapshot.get("chunks");
                if (CollUtil.isNotEmpty(chunksList)) {
                    LambdaQueryWrapper<AiChunks> q = Wrappers.lambdaQuery(AiChunks.class).eq(AiChunks::getDocumentId, documentId).orderByDesc(AiChunks::getPageNumber);
                    List<AiChunks> existing = aiChunksMapper.selectList(q);
                    if (CollUtil.isNotEmpty(existing)) {
                        AiChunks first = existing.get(0);
                        java.util.Map<String, Object> c0 = chunksList.get(0);
                        LambdaUpdateWrapper<AiChunks> w = Wrappers.lambdaUpdate(AiChunks.class).eq(AiChunks::getId, first.getId());
                        w.set(AiChunks::getContentPlain, c0.get("contentPlain"));
                        w.set(AiChunks::getContentFormatted, c0.get("contentFormatted"));
                        w.set(AiChunks::getUpdateBy, SecurityUtils.getUsername());
                        aiChunksMapper.update(w);
                        if (c0.get("contentPlain") != null) {
                            LambdaUpdateWrapper<AiDocuments> dw = Wrappers.lambdaUpdate(AiDocuments.class).eq(AiDocuments::getId, documentId);
                            dw.set(AiDocuments::getFileSize, c0.get("contentPlain").toString().length());
                            this.update(dw);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.error("applySnapshotToDocument 失败, documentId={}", documentId, e);
            throw new ServiceException("应用快照失败: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        }
    }

    @Override
    public void retryDocumentPreview(Long id) throws Exception{
        AiDocuments doc = this.getById(id);
        if (doc == null) {
            throw new ServiceException("文档不存在");
        }
        assertKnowledgeWritable(doc.getKnowledgeId());
        DocumentType dt = DocumentType.fromType(doc.getDocType());
        if (dt == DocumentType.TEXT || dt == DocumentType.IMAGE) {
            throw new ServiceException("该类型无需 HTML 预览");
        }
        if (StrUtil.isBlank(doc.getFilePath())) {
            throw new ServiceException("文件路径为空");
        }
        Path realPath = FileUploadUtils.getRealPath(doc.getFilePath());
        if (!Files.isRegularFile(realPath)) {
            throw new ServiceException("原始文件不存在");
        }
        // 预览已改由前端 vue-office 直接渲染源文件，后端不再依赖 LibreOffice / 远程 pdf2htmlEX 生成 HTML。
        log.info("忽略 HTML 预览重试（预览走前端 vue-office）, docId={}", id);
    }

    /**
     * 文档处理结果
     */
    private record DocResult(String title, boolean success, String error) {
    }
}