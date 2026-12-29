package com.wanji.know.dto.crm;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * CRM / 外部渠道身份解析结果。
 */
@Data
@AllArgsConstructor
public class CrmIdentityResult {

    /** 写入 ai_chat_session.user_key */
    private String userKey;

    /** platform / feishu / ticket */
    private String source;

    /** 是否为工单单次访问模式（ticketNo 驱动 get-or-create） */
    private boolean ticketMode;
}
