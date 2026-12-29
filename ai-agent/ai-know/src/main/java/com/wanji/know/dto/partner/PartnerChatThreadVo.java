package com.wanji.know.dto.partner;

import com.wanji.know.domain.AiPartnerChatMessage;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能伙伴首页对话主线（Aily 式单线程，无多会话 UI）
 */
@Data
public class PartnerChatThreadVo {

    /** 内部会话 ID，前端无需展示或切换 */
    private Long threadId;

    private List<AiPartnerChatMessage> messages = new ArrayList<>();
}
