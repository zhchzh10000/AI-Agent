package com.wanji.know.service.impl;

import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.utils.StringUtils;
import com.wanji.know.service.IDocumentAuditNotifyService;
import com.wanji.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 文档审核通知服务实现
 * 当前为日志实现，可扩展为站内信、邮件等
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentAuditNotifyServiceImpl implements IDocumentAuditNotifyService {

    private final SysUserMapper sysUserMapper;

    @Override
    public void notifyCreatorOfResult(String title, String applicantId, String result, String comment) {
        String msg = "pass".equals(result)
                ? String.format("[通知] 文档「%s」已通过审核，现已可被检索使用。申请人：%s", title, applicantId)
                : String.format("[通知] 文档「%s」未通过审核，驳回原因：%s。申请人：%s", title, comment, applicantId);
        log.info(msg);
        // 可扩展：站内信、邮件等
    }

    @Override
    public void notifyLeadersOfPendingDoc(Long documentId, String title, Long deptId) {
        List<SysUser> leaders = sysUserMapper.selectDeptLeadersByDeptId(deptId);
        String joined = leaders.stream()
                .map(u -> StringUtils.isNotEmpty(u.getNickName()) ? u.getNickName() : u.getUserName())
                .filter(StringUtils::isNotEmpty)
                .collect(Collectors.joining(", "));
        String leaderNames = leaders.isEmpty() ? "(无部门经理)" : (joined.isEmpty() ? "(无有效名称)" : joined);
        log.info("[通知] 文档「{}」(id={}) 进入待审核，请部门经理 {} 至知识库-文档列表（待审核筛选）审核。部门ID：{}", title, documentId, leaderNames, deptId);
        // 可扩展：站内信、邮件等
    }
}
