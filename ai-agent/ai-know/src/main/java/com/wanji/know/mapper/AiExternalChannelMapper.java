package com.wanji.know.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wanji.know.domain.AiExternalChannel;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.springframework.stereotype.Repository;

import java.util.Date;

@Repository
public interface AiExternalChannelMapper extends BaseMapper<AiExternalChannel> {

    /**
     * 原子抢占 WS 租约：无持有者或租约已过期时可成功。
     */
    @Update("UPDATE ai_external_channel SET ws_holder = #{holder}, ws_lease_until = #{leaseUntil} "
            + "WHERE id = #{channelId} AND del_flag = '0' AND status = '1' "
            + "AND (ws_holder IS NULL OR ws_holder = '' OR ws_lease_until IS NULL OR ws_lease_until < NOW())")
    int tryAcquireWsLease(@Param("channelId") Long channelId, @Param("holder") String holder,
            @Param("leaseUntil") Date leaseUntil);

    /**
     * 续租：仅当前持有者可将租约延长。
     */
    @Update("UPDATE ai_external_channel SET ws_lease_until = #{leaseUntil} "
            + "WHERE id = #{channelId} AND ws_holder = #{holder}")
    int renewWsLease(@Param("channelId") Long channelId, @Param("holder") String holder,
            @Param("leaseUntil") Date leaseUntil);

    /**
     * 释放租约：仅持有者本人可清空。
     */
    @Update("UPDATE ai_external_channel SET ws_holder = NULL, ws_lease_until = NULL "
            + "WHERE id = #{channelId} AND ws_holder = #{holder}")
    int releaseWsLease(@Param("channelId") Long channelId, @Param("holder") String holder);

    /** 管理端主动重启渠道时清空租约，由当前实例重新抢占。 */
    @Update("UPDATE ai_external_channel SET ws_holder = NULL, ws_lease_until = NULL WHERE id = #{channelId}")
    int forceClearWsLease(@Param("channelId") Long channelId);
}
