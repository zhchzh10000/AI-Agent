package com.wanji.know.dto.response;

import com.wanji.know.domain.AiChatMessage;
import lombok.Data;

import java.util.List;

/**
 * 会话消息分页响应。
 *
 * <p>首屏加载与上滑加载更早消息共用：{@code list} 为当前页消息（旧→新升序），
 * {@code hasMore} 表示是否还有更早消息可加载。
 *
 * @author wanji
 * @date 2026-07-15
 */
@Data
public class MessagePageResponse {

    private List<AiChatMessage> list;

    private boolean hasMore;

    public MessagePageResponse(List<AiChatMessage> list, boolean hasMore) {
        this.list = list;
        this.hasMore = hasMore;
    }
}
