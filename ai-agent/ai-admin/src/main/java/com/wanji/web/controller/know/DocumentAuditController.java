package com.wanji.web.controller.know;

import com.github.pagehelper.PageHelper;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.core.page.TableDataInfo;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.service.IDocumentAuditRequirementService;
import com.wanji.know.service.IDocumentAuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 文档审核 API
 * 审核记录列表、权限、通过/驳回
 */
@Tag(name = "文档审核", description = "审核记录、通过/驳回、权限查询")
@RestController
@RequestMapping("/know/documents/audit")
@RequiredArgsConstructor
public class DocumentAuditController extends BaseController {

    private final IDocumentAuditService documentAuditService;
    private final IDocumentAuditRequirementService documentAuditRequirementService;

    @Operation(summary = "审核记录列表", description = "内置管理员(userId=1)看全量；部门经理看本部门；其余只看本人申请")
    @GetMapping("/list")
    public TableDataInfo list(
            @RequestParam(required = false) String documentTitle,
            @RequestParam(required = false) String applicant,
            @RequestParam(required = false) String auditor,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        // 权限与过滤条件须在 startPage 之前解析，避免 PageHelper 被前置 SQL 消费（否则列表会返回全量）
        String applicantId = null;
        List<Long> deptIds = null;
        // isCurrentUserDeptLeader() 对内置管理员也为 true，但若这里仍按部门过滤，管理员只能看到本部门记录。
        // 内置管理员不传 applicantId / deptIds，Mapper 不加过滤，可看全库审核记录。
        if (SecurityUtils.isAdmin()) {
            applicantId = null;
            deptIds = null;
        } else if (documentAuditService.isCurrentUserDeptLeader()) {
            Long deptId = SecurityUtils.getDeptId();
            if (deptId != null) {
                deptIds = List.of(deptId);
            }
        } else {
            applicantId = SecurityUtils.getUsername();
        }
        PageHelper.startPage(pageNum, pageSize);
        List<Map<String, Object>> list = documentAuditService.listAuditRecords(
                documentTitle, applicant, auditor, result, startDate, endDate, applicantId, deptIds);
        return getDataTable(list);
    }

    @Operation(summary = "审核权限", description = "部门经理；needAudit 由需审核/免审核角色（sys_config role_key 名单）决定")
    @GetMapping("/permission")
    public AjaxResult permission() {
        return success(Map.of(
                "isDeptLeader", documentAuditService.isCurrentUserDeptLeader(),
                "needAudit", documentAuditRequirementService.needAuditForCurrentUser(),
                "auditRoleType", documentAuditRequirementService.auditRoleTypeForCurrentUser()));
    }

    @Operation(summary = "审核通过/驳回", description = "部门经理操作，仅待审核文档")
    @PutMapping("/{id}")
    public AjaxResult audit(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String result = body.get("result") != null ? body.get("result").toString() : null;
        Object commentObj = body.get("comment");
        String comment = commentObj != null ? commentObj.toString() : "";
        Integer score = null;
        Object scoreObj = body.get("score");
        if (scoreObj instanceof Number) {
            score = ((Number) scoreObj).intValue();
        } else if (scoreObj != null && !scoreObj.toString().trim().isEmpty()) {
            try {
                score = Integer.parseInt(scoreObj.toString().trim());
            } catch (NumberFormatException e) {
                return error("知识分数格式错误");
            }
        }
        documentAuditService.audit(id, result, comment, score);
        return success("审核成功");
    }

    @Operation(summary = "批量审核", description = "管理员或部门经理；body.documentIds；驳回时 comment 必填")
    @PostMapping("/batch")
    public AjaxResult batchAudit(@RequestBody Map<String, Object> body) {
        if (!documentAuditService.isCurrentUserDeptLeader()) {
            return error("无权限批量审核");
        }
        if (body == null) {
            return error("请求体不能为空");
        }
        Object idsObj = body.get("documentIds");
        if (!(idsObj instanceof List)) {
            return error("请传入 documentIds 数组");
        }
        List<Long> documentIds = new ArrayList<>();
        for (Object o : (List<?>) idsObj) {
            if (o == null) {
                continue;
            }
            if (o instanceof Number) {
                documentIds.add(((Number) o).longValue());
            } else {
                try {
                    documentIds.add(Long.parseLong(o.toString().trim()));
                } catch (NumberFormatException e) {
                    return error("documentIds 格式错误");
                }
            }
        }
        Object resultObj = body.get("result");
        String result = resultObj != null ? resultObj.toString().trim() : "";
        Object commentObj = body.get("comment");
        String comment = commentObj != null ? commentObj.toString() : "";
        Integer score = null;
        Object scoreObj = body.get("score");
        if (scoreObj instanceof Number) {
            score = ((Number) scoreObj).intValue();
        } else if (scoreObj != null && !scoreObj.toString().trim().isEmpty()) {
            try {
                score = Integer.parseInt(scoreObj.toString().trim());
            } catch (NumberFormatException e) {
                return error("知识分数格式错误");
            }
        }
        documentAuditService.batchAudit(documentIds, result, comment, score);
        return success("批量审核成功");
    }

    @Operation(summary = "获取审核记录内容快照", description = "返回该条审核记录发生时的文档内容，用于查看历史版本")
    @GetMapping("/snapshot/{auditId}")
    public AjaxResult getAuditSnapshot(
            @Parameter(description = "审核记录ID", required = true)
            @PathVariable Long auditId) {
        Map<String, Object> snapshot = documentAuditService.getAuditSnapshot(auditId);
        return success(snapshot);
    }
}
