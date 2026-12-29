package com.wanji.know.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wanji.know.constant.DocumentStatus;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.dto.KnowledgeDocumentListContext;
import com.wanji.know.dto.response.AiDocumentResponse;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface IAiDocumentsService extends IService<AiDocuments> {

    /**
     * 查询文档列表
     * @param documents 文档
     * @param restrictToOwnAndEnabled 为 true 时，普通用户仅能查看：已通过文档 + 自己创建的文档
     * @param excludePendingAudit 为 true 时，排除存在待审核记录的文档（共享只读视图）
     * @return 文档列表
     */
    List<AiDocuments> selectAiDocumentsList(AiDocuments documents, boolean restrictToOwnAndEnabled, boolean excludePendingAudit);

    default List<AiDocuments> selectAiDocumentsList(AiDocuments documents, boolean restrictToOwnAndEnabled) {
        return selectAiDocumentsList(documents, restrictToOwnAndEnabled, false);
    }

    /**
     * 知识库列表模式：解析访问权限（须在 startPage 之前调用）
     */
    KnowledgeDocumentListContext resolveKnowledgeDocumentListContext(Long knowledgeId);

    KnowledgeDocumentListContext resolveKnowledgeDocumentListContext(Long knowledgeId, boolean sharedView);

    /**
     * 文档仅挂在 2 级知识库下；若传入 1 级父级，展开为其下所有 2 级子库 id。
     * 列表查询须在 startPage() 之前调用此方法填入 documents.knowledgeIds，避免展开查询吃掉分页。
     */
    List<Long> resolveQueryKnowledgeIds(Long knowledgeId);

    /**
     * 知识库列表模式：仅显示可用+自己提交的，并填充 myPendingAuditOperation
     */
    List<AiDocuments> selectAiDocumentsListForKnowledge(AiDocuments documents, KnowledgeDocumentListContext context);

    /**
     * 查询文档详情
     * @param id 文档 ID
     * @param enforceViewPermission 为 true 时，普通用户仅能查看已通过文档或自己创建的文档
     * @return 文档详情
     */
    AiDocumentResponse getAiDocument(Long id, boolean enforceViewPermission);

    /**
     * 创建文档
     *
     * @param document 文档
     */
    void createAiDocument(AiDocuments document);


    /**
     * 创建文档（批量）
     *
     * @param documents 文档列表
     * @return 本次成功登记的文档 id 列表（与入参一一对应），供调用方后续更新/删除
     */
    List<Long> batchCreateAiDocument(List<AiDocuments> documents);

    /**
     * 查询文档状态（供异步创建后按文档 id 轮询）。
     * <p>与 {@link #getAiDocument} 同口径的视图权限：管理员/部门负责人全量；
     * 否则仅「已启用」或「本人创建」的文档可见。</p>
     *
     * @param id 文档 id
     * @return 文档状态概要（id/knowledgeId/title/docType/status/processError/needAudit）
     */
    Map<String, Object> getDocumentStatusQuery(Long id);

    /**
     * 同步创建并处理单篇文档（聊天补充录入等需立即返回终态的场景）
     */
    void createAndProcessSingleDocument(AiDocuments document);

    void updateDocumentStatus(Long docId, DocumentStatus newStatus, String processError);

    /**
     * 修改知识库文档
     * @param forResubmit 是否为重新提交流程（是则跳过 recordEdit，避免与 resubmit 重复生成审核记录）
     */
    void updateAiDocument(AiDocuments documents, boolean forResubmit);

    void deleteAiDocument(Long id);

    /**
     * 执行实际软删除（审核通过删除申请时调用，不经过 pending 流程）
     *
     * @param id 文档ID
     */
    void performSoftDelete(Long id);

    /**
     * 撤回待审核文档（仅最后一次提交/重新提交的人可操作，即 update_by 或 create_by）：先写入审核记录，再更新状态为已撤回
     *
     * @param id 文档ID
     */
    void withdrawAiDocument(Long id);

    void updateStatus(Long id, String status);

    Optional<AiDocuments> getDocumentByEsId(String esDocId);

    /**
     * 批量根据ES文档ID查询文档
     *
     * @param esDocIds ES文档ID列表
     * @return ES文档ID到文档的映射
     */
    java.util.Map<String, AiDocuments> getDocumentsByEsIds(List<String> esDocIds);

    void rehandleAiDocument(Long id);

    /**
     * 领取一批「可处理」文档（初始 / 自动重试），供文档处理调度器按并发上限拉取。
     *
     * @param limit    本批次最大领取数
     * @param retryMax 自动重试上限（process_retry_count < retryMax 才可被重试领取）
     */
    List<AiDocuments> claimProcessCandidates(int limit, int retryMax);

    /**
     * 统计当前「可领取」的文档总数（不设 LIMIT，口径与 {@link #claimProcessCandidates} 一致）：
     * PROCESSING 且 next_retry_at<=now 的全部 + FAILED 可自动重试且未超上限、退避到期的。
     * 供调度器心跳日志展示「排队待处理」规模使用。
     */
    long countQueued();

    /**
     * 文档处理队列状态回显：processing=正在处理（Redis inflight 计数）、queued=待处理（countQueued()-processing）、
     * maxConcurrency=全局并发上限。供管理端前端轮询展示调度进度使用。
     */
    Map<String, Object> getProcessQueueStatus();

    /**
     * 调度器 worker：领取后执行一次完整处理（幂等清理 → 解析落块 → 终态/重试）。
     * 线程内无 Spring Security 上下文，操作人取文档 createBy，审计决策读登记的 need_audit。
     */
    void processDocumentFromDispatcher(Long docId);

    /**
     * 非 TEXT 文档重新上传：仅解析存快照，审核通过后才替换
     *
     * @param id   文档 ID
     * @param file 上传的新文件
     */
    void replaceFile(Long id, MultipartFile file);

    /**
     * 将快照内容应用到文档（审核通过 edit 时调用）
     *
     * @param documentId          文档ID
     * @param contentSnapshotJson 快照 JSON（来自 audit.content_snapshot）
     */
    void applySnapshotToDocument(Long documentId, String contentSnapshotJson);

    /**
     * 仅重新生成 HTML 预览（异步），不重新解析正文、不写 ES。
     */
    void retryDocumentPreview(Long id) throws Exception;
}
