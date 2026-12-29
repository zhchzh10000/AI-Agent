package com.wanji.know.service.crm;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.dto.crm.CrmIdentityResult;
import com.wanji.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 服务通 CRM 入口：用户名匹配系统用户，否则用工单号拼 userKey。
 */
@Component
@RequiredArgsConstructor
public class CrmIdentityResolver {

    public static final String TICKET_USER_KEY_PREFIX = "工单";

    private final ISysUserService sysUserService;

    /**
     * @param username CRM 用户名（可空）
     * @param ticketNo 工单编号（CRM 入口必填其一组合：有 ticketNo 即 CRM 模式）
     */
    public CrmIdentityResult resolveForCrm(String username, String ticketNo) {
        if (StrUtil.isBlank(ticketNo)) {
            throw new ServiceException("工单编号不能为空");
        }
        String userKey = resolveUserKey(username, ticketNo);
        return new CrmIdentityResult(userKey, ChatSource.TICKET.getCode(), true);
    }

    public boolean hasCrmFields(String username, String ticketNo) {
        return StrUtil.isNotBlank(ticketNo);
    }

    public String resolveUserKey(String username, String ticketNo) {
        if (StrUtil.isNotBlank(username) && sysUserService.selectUserByUserName(username.trim()) != null) {
            return username.trim();
        }
        return TICKET_USER_KEY_PREFIX + ticketNo.trim();
    }
}
