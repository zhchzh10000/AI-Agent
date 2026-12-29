package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.core.domain.entity.SysRole;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.service.IDocumentAuditRequirementService;
import com.wanji.system.service.ISysConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 按角色判断知识库文档是否走审核：
 * <ul>
 *   <li>{@code know.document.audit.skip_role_keys}：免审核角色的 role_key（逗号分隔）</li>
 *   <li>{@code know.document.audit.require_role_keys}：需审核角色的 role_key（逗号分隔）</li>
 * </ul>
 * 命中免审核角色优先免审；否则命中需审核角色则待审核；若配置了需审核名单但未命中任何角色则免审；
 * 若仅配置免审核名单（未配置需审核名单）则沿用旧逻辑：不在免审名单即需审核。
 */
@Service
@RequiredArgsConstructor
public class DocumentAuditRequirementServiceImpl implements IDocumentAuditRequirementService {

    private static final String SKIP_CONFIG_KEY = "know.document.audit.skip_role_keys";
    private static final String REQUIRE_CONFIG_KEY = "know.document.audit.require_role_keys";

    private final ISysConfigService sysConfigService;

    @Override
    public boolean needAuditForCurrentUser() {
        return resolveNeedAudit() == AuditDecision.REQUIRED;
    }

    @Override
    public String auditRoleTypeForCurrentUser() {
        return resolveNeedAudit().name();
    }

    private AuditDecision resolveNeedAudit() {
        try {
            if (SecurityUtils.isAdmin()) {
                return AuditDecision.ADMIN_EXEMPT;
            }
            List<SysRole> roles = SecurityUtils.getLoginUser().getUser().getRoles();
            if (roles == null || roles.isEmpty()) {
                return defaultWhenNoRoleMatch(parseRoleKeys(REQUIRE_CONFIG_KEY));
            }
            Set<String> userRoleKeys = roles.stream()
                    .map(r -> r != null ? r.getRoleKey() : null)
                    .filter(StrUtil::isNotBlank)
                    .map(String::trim)
                    .collect(Collectors.toSet());
            if (userRoleKeys.isEmpty()) {
                return defaultWhenNoRoleMatch(parseRoleKeys(REQUIRE_CONFIG_KEY));
            }

            Set<String> skipRoleKeys = parseRoleKeys(SKIP_CONFIG_KEY);
            for (String key : userRoleKeys) {
                if (skipRoleKeys.contains(key)) {
                    return AuditDecision.EXEMPT_ROLE;
                }
            }

            Set<String> requireRoleKeys = parseRoleKeys(REQUIRE_CONFIG_KEY);
            for (String key : userRoleKeys) {
                if (requireRoleKeys.contains(key)) {
                    return AuditDecision.REQUIRED;
                }
            }

            return defaultWhenNoRoleMatch(requireRoleKeys);
        } catch (Exception e) {
            return AuditDecision.REQUIRED;
        }
    }

    private AuditDecision defaultWhenNoRoleMatch(Set<String> requireRoleKeys) {
        if (requireRoleKeys != null && !requireRoleKeys.isEmpty()) {
            return AuditDecision.EXEMPT_ROLE;
        }
        return AuditDecision.REQUIRED;
    }

    private Set<String> parseRoleKeys(String configKey) {
        String raw = sysConfigService.selectConfigByKey(configKey);
        if (StrUtil.isBlank(raw)) {
            return Collections.emptySet();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toCollection(HashSet::new));
    }

    public enum AuditDecision {
        /** 需审核角色 */
        REQUIRED,
        /** 免审核角色 */
        EXEMPT_ROLE,
        /** 管理员（免审） */
        ADMIN_EXEMPT
    }
}
