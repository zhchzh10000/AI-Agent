package com.wanji.web.controller.know;

import com.wanji.common.annotation.Anonymous;
import com.wanji.common.annotation.Log;
import com.wanji.common.annotation.RepeatSubmit;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.common.enums.BusinessType;
import com.wanji.know.constant.EsConstants;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.domain.AiDocumentFlow;
import com.wanji.know.dto.KnowledgeDocumentListContext;
import com.wanji.know.dto.request.TokenRequest;
import com.wanji.know.service.IAiDocumentFlowService;
import com.wanji.know.service.IAiDocumentsService;
import com.wanji.know.service.IDocumentAuditRequirementService;
import com.wanji.know.service.IDocumentAuditService;
import com.wanji.know.service.IKbDocumentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 知识库文档 API
 */
@Tag(name = "知识库文档", description = "文档列表、详情、新增、修改、删除、撤回、替换等")
@RestController
@RequestMapping("/know/documents")
@RequiredArgsConstructor
public class AiDocumentsController extends BaseController {

    private final IAiDocumentsService aiDocumentsService;
    private final IDocumentAuditService documentAuditService;
    private final IDocumentAuditRequirementService documentAuditRequirementService;
    private final IAiDocumentFlowService documentFlowService;
    private final IKbDocumentService kbDocumentService;

    @Operation(summary = "查询文档列表", description = "必传知识库id；listScope=knowledgeBase 时默认仅显示可用+自己提交的，可按 status 进一步筛选；sharedView=true 时仅展示已审核通过且无待审核记录的可用文档")
    @GetMapping("/list")
    public TableDataInfo list(AiDocuments documents,
                              @RequestParam(required = false) String listScope,
                              @RequestParam(required = false) Boolean sharedView) {
        KnowledgeDocumentListContext knowledgeContext = null;
        if ("knowledgeBase".equals(listScope)) {
            knowledgeContext = aiDocumentsService.resolveKnowledgeDocumentListContext(
                    documents.getKnowledgeId(), Boolean.TRUE.equals(sharedView));
            // 选中 1 级父级时，在分页前展开为其下所有 2 级子库 id；
            // 否则展开查询会吃掉 PageHelper 的一次性分页，导致父级列表无分页。
            documents.setKnowledgeIds(aiDocumentsService.resolveQueryKnowledgeIds(documents.getKnowledgeId()));
        }
        startPage();
        List<AiDocuments> list = "knowledgeBase".equals(listScope)
                ? aiDocumentsService.selectAiDocumentsListForKnowledge(documents, knowledgeContext)
                : aiDocumentsService.selectAiDocumentsList(documents, !isAdmin() && !documentAuditService.isCurrentUserDeptLeader());
        return getDataTable(list);
    }

    /**
     * 文档处理队列回显：processing=正在处理、queued=待处理、maxConcurrency=全局并发上限。
     * 供管理端文档列表页/统计首页轮询展示调度进度（口径与调度器心跳日志一致）。
     */
    @Operation(summary = "文档处理队列状态", description = "处理中/待处理数量与全局并发上限")
    @GetMapping("/process-status")
    public AjaxResult processStatus() {
        return AjaxResult.success(aiDocumentsService.getProcessQueueStatus());
    }

    @Operation(summary = "查询文档详情")
    @GetMapping("/{id}")
    @Anonymous
    public AjaxResult getAiDocument(@PathVariable Long id) {
        boolean enforce = !isAdmin() && !documentAuditService.isCurrentUserDeptLeader();
        return success(aiDocumentsService.getAiDocument(id, enforce));
    }

    @Operation(summary = "查询文档状态", description = "按文档ID查询状态与处理结果，供异步创建后轮询；与详情同口径的视图权限")
    @GetMapping("/{id}/status")
    public AjaxResult getDocumentStatus(@PathVariable Long id) {
        return success(aiDocumentsService.getDocumentStatusQuery(id));
    }

    @Operation(summary = "新增知识库文档（批量）", description = "单次最多 30 个，超出需分批；仅登记任务，由文档处理调度器按并发上限异步解析")
    @Log(title = "知识库文档", businessType = BusinessType.INSERT)
    @RepeatSubmit(interval = 3000)
    @PostMapping
    public AjaxResult batchCreateAiDocument(@RequestBody @Valid @Size(max = 30, message = "单次最多批量处理 30 个文档，请分批上传") List<AiDocuments> documents) {
        List<Long> ids = aiDocumentsService.batchCreateAiDocument(documents);
        return success(ids);
    }

    @Operation(summary = "修改知识库文档")
    @Log(title = "知识库文档", businessType = BusinessType.UPDATE)
    @PutMapping("/{id}")
    public AjaxResult updateAiDocument(@PathVariable Long id, @RequestBody AiDocuments documents,
                                      @RequestParam(required = false) Boolean forResubmit) {
        documents.setId(id);
        aiDocumentsService.updateAiDocument(documents, Boolean.TRUE.equals(forResubmit));
        return success();
    }

    @Operation(summary = "删除知识库文档")
    @Log(title = "知识库文档", businessType = BusinessType.DELETE)
    @DeleteMapping("/{id}")
    public AjaxResult deleteAiDocument(@PathVariable Long id) {
        aiDocumentsService.deleteAiDocument(id);
        return success();
    }

    @Operation(summary = "修改文档状态")
    @Log(title = "知识库文档", businessType = BusinessType.UPDATE)
    @PutMapping("/status/{id}")
    public AjaxResult updateStatus(@PathVariable Long id, @RequestParam String status) {
        aiDocumentsService.updateStatus(id, status);
        return success();
    }

    @Operation(summary = "重新处理知识库文档")
    @Log(title = "重新处理知识库文档", businessType = BusinessType.INSERT)
    @PutMapping("/rehandle/{id}")
    public AjaxResult rehandleAiDocument(@PathVariable Long id) {
        aiDocumentsService.rehandleAiDocument(id);
        return success();
    }

    @Operation(summary = "重新生成网页预览", description = "仅异步执行 PDF→HTML，不重跑解析与 ES")
    @Log(title = "知识库文档预览", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/preview/retry")
    public AjaxResult retryPreview(@PathVariable Long id) throws Exception{
        aiDocumentsService.retryDocumentPreview(id);
        return success("已提交重新生成预览");
    }

    @Operation(summary = "非 TEXT 文档重新上传", description = "替换文件并重新解析；成功→待审核；失败→抛异常")
    @Log(title = "重新上传文档", businessType = BusinessType.UPDATE)
    @PostMapping("/{id}/replace-file")
    public AjaxResult replaceFile(
            @Parameter(description = "文档 ID", required = true) @PathVariable Long id,
            @Parameter(description = "上传的新文件", required = true) @RequestParam("file") MultipartFile file) {
        aiDocumentsService.replaceFile(id, file);
        if (documentAuditRequirementService.needAuditForCurrentUser()) {
            return success("已提交审核");
        }
        return success("文档已更新");
    }

    @Operation(summary = "撤回待审核文档", description = "创建人撤回待审核文档，先写入审核记录再更新状态")
    @PutMapping("/withdraw/{id}")
    public AjaxResult withdraw(@PathVariable Long id) {
        aiDocumentsService.withdrawAiDocument(id);
        return success("撤回成功");
    }

    @Operation(summary = "重新提交审核", description = "驳回文档重新提交，status→pending，插入审核记录")
    @PutMapping("/resubmit/{id}")
    public AjaxResult resubmit(@PathVariable Long id) {
        documentAuditService.resubmit(id);
        return success("已重新提交，等待审核");
    }

    @Operation(summary = "文档流程节点列表", description = "按文档ID获取流程节点，用于流程查看")
    @GetMapping("/flow/{documentId}")
    public AjaxResult getDocumentFlow(@PathVariable Long documentId) {
        List<AiDocumentFlow> list = documentFlowService.listByDocumentId(documentId);
        return success(list);
    }

    @Operation(summary = "流程节点快照", description = "获取流程节点时的文档快照")
    @GetMapping("/flow/snapshot/{flowId}")
    public AjaxResult getFlowSnapshot(@PathVariable Long flowId) {
        return success(documentFlowService.getSnapshotByFlowId(flowId));
    }

    @Operation(summary = "获取关键词", description = "文本分词，默认IK细粒度分词器")
    @PostMapping("/tokens")
    public AjaxResult getTokensPost(@Valid @RequestBody TokenRequest request) {
        List<String> tokens = kbDocumentService.getTokens(
                request.getIndexName(), EsConstants.IK_SMART_CUSTOM, request.getText());
        return success(tokens);
    }
}
