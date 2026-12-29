package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiChatSession;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 聊天会话Mapper接口
 *
 * @author wanji
 * @date 2026-02-03
 */
@Repository
public interface AiChatSessionMapper extends BaseMapper<AiChatSession> {

    /**
     * 根据智能体ID和用户标识查询会话列表
     *
     * @param params 参数Map，包含agentId和userKey
     * @return 会话列表
     */
    List<AiChatSession> selectSessionsByAgentAndUser(Map<String, Object> params);

    /**
     * 通用智能体审计会话分页查询。
     *
     * <p>默认包含软删除会话；requestSource 非空时按消息逐轮来源过滤。</p>
     */
    List<AiChatSession> selectGeneralAuditSessions(@Param("agentId") Long agentId,
            @Param("userKey") String userKey,
            @Param("requestSource") String requestSource,
            @Param("beginTime") Date beginTime,
            @Param("endTime") Date endTime);
}
