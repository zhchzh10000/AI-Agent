package com.wanji.know.service;

import com.wanji.know.dto.request.ChatKbSupplementSubmitRequest;
import com.wanji.know.dto.response.ChatKbSupplementResponse;
import com.wanji.know.dto.response.ChatKbSupplementStatsGroupedResponse;
import com.wanji.know.dto.response.ChatKbSupplementStatsResponse;

import java.util.List;
import java.util.Map;

public interface IChatKbSupplementService {

    ChatKbSupplementResponse submit(ChatKbSupplementSubmitRequest req, String userKey);

    ChatKbSupplementResponse getForMessage(Long messageId, Integer versionOrder, String userKey);

    /**
     * 按会话查询补充记录：手动录入固定 {@code messageId=0}，同一用户在不同会话的手动补充
     * 必须互不影响，因此该场景下需要 sessionId 参与查重（与前端 {@code 0_sessionId_versionOrder} 的 key 口径一致）。
     *
     * @param sessionId 会话 ID；为 null 时回退旧口径（仅按 messageId + versionOrder 匹配）
     */
    ChatKbSupplementResponse getForMessage(Long messageId, Integer versionOrder, Long sessionId, String userKey);

    Map<String, ChatKbSupplementResponse> mapByMessageIds(List<Long> messageIds, String userKey);

    ChatKbSupplementResponse withdraw(Long supplementId, String userKey);

    ChatKbSupplementStatsResponse getStats(Long agentId, Long sessionId, String userKey);

    ChatKbSupplementStatsGroupedResponse getStatsGrouped(Long agentId, String userKey);
}
