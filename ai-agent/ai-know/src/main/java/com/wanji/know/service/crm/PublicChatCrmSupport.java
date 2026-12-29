package com.wanji.know.service.crm;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.dto.crm.CrmIdentityResult;
import com.wanji.know.dto.request.ChatRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 公开聊天 CRM 入参预处理：身份解析并写入 ChatRequest。
 */
@Component
@RequiredArgsConstructor
public class PublicChatCrmSupport {

    private final CrmIdentityResolver crmIdentityResolver;

    /**
     * 若含 ticketNo 则解析 CRM 身份；否则仅根据 externalChannelType 设置来源提示。
     */
    public void applyIdentity(ChatRequest request) {
        if (request == null) {
            return;
        }
        if (crmIdentityResolver.hasCrmFields(request.getUsername(), request.getTicketNo())) {
            CrmIdentityResult identity = crmIdentityResolver.resolveForCrm(
                    request.getUsername(), request.getTicketNo());
            request.setExternalUserKey(identity.getUserKey());
            request.setChatSource(identity.getSource());
            return;
        }
        if (StrUtil.isNotBlank(request.getExternalChannelType())
                && "feishu".equalsIgnoreCase(request.getExternalChannelType().trim())) {
            request.setChatSource(ChatSource.FEISHU.getCode());
        }
    }
}
