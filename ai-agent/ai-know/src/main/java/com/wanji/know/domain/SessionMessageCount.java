package com.wanji.know.domain;

import lombok.Data;

/**
 * 会话消息数聚合结果（countBySessionIds 用）。
 *
 * @author wanji
 * @date 2026-07-15
 */
@Data
public class SessionMessageCount {

    private Long sessionId;

    private Integer count;
}
