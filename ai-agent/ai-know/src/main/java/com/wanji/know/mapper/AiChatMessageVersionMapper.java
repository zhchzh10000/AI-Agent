package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiChatMessageVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 聊天消息版本 Mapper 接口
 *
 * @author wanji
 * @date 2026-03-04
 */
@Mapper
public interface AiChatMessageVersionMapper extends BaseMapper<AiChatMessageVersion> {

    List<AiChatMessageVersion> selectByMessageId(@Param("messageId") Long messageId);

    /**
     * 批量查询多条消息的历史版本，按 message_id, version_order 升序。
     * 用于 getMessages 消除逐条 selectByMessageId 的 N+1 查询。
     */
    List<AiChatMessageVersion> selectByMessageIds(@Param("messageIds") Collection<Long> messageIds);

    int countByMessageId(@Param("messageId") Long messageId);
}
