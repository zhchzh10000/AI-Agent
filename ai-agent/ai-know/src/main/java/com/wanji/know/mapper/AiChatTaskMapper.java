package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiChatTask;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

/**
 * 任务模式执行记录Mapper接口
 *
 * @author wanji
 * @date 2026-09-23
 */
@Repository
public interface AiChatTaskMapper extends BaseMapper<AiChatTask> {

    /** 取某会话最近一次任务执行记录（用于断连重连读状态） */
    AiChatTask selectAiChatTaskBySessionId(Long sessionId);

    /** 按 ID 查询任务模式记录（XML 显式列，避免 BaseEntity 字段导致 Unknown column）。 */
    AiChatTask selectAiChatTaskById(@Param("id") Long id);

    /** 终态闸门：锁定任务模式行，复核 running 后再写回答。 */
    AiChatTask selectByIdForUpdate(@Param("id") Long id);
}
