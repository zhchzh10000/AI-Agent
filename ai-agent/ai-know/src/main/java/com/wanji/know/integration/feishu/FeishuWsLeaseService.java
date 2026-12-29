package com.wanji.know.integration.feishu;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.mapper.AiExternalChannelMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.UUID;

/**
 * 飞书 WebSocket 分布式租约：多 Pod 部署时同一渠道仅一个实例持有长连接。
 */
@Service
@Slf4j
public class FeishuWsLeaseService {

    private final AiExternalChannelMapper externalChannelMapper;
    private final String instanceId;
    private final long leaseSeconds;

    public FeishuWsLeaseService(AiExternalChannelMapper externalChannelMapper,
            @Value("${feishu.ws.lease-seconds:60}") long leaseSeconds) {
        this.externalChannelMapper = externalChannelMapper;
        this.leaseSeconds = Math.max(30L, leaseSeconds);
        this.instanceId = resolveInstanceId();
        log.info("飞书 WS 租约实例标识 instanceId={} leaseSeconds={}", instanceId, this.leaseSeconds);
    }

    public String getInstanceId() {
        return instanceId;
    }

    /**
     * 尝试抢占渠道 WS 租约。
     */
    public boolean tryAcquire(Long channelId) {
        if (channelId == null) {
            return false;
        }
        Date leaseUntil = leaseUntil();
        int rows = externalChannelMapper.tryAcquireWsLease(channelId, instanceId, leaseUntil);
        if (rows > 0) {
            log.info("飞书 WS 租约抢占成功 channelId={} holder={} until={}", channelId, instanceId, leaseUntil);
            return true;
        }
        log.debug("飞书 WS 租约已被其他实例持有，跳过 channelId={} holder={}", channelId, instanceId);
        return false;
    }

    /**
     * 续租；失败表示本实例已失去持有权。
     */
    public boolean renew(Long channelId) {
        if (channelId == null) {
            return false;
        }
        Date leaseUntil = leaseUntil();
        int rows = externalChannelMapper.renewWsLease(channelId, instanceId, leaseUntil);
        if (rows > 0) {
            log.debug("飞书 WS 租约续期 channelId={} until={}", channelId, leaseUntil);
            return true;
        }
        log.warn("飞书 WS 租约续期失败（可能已失去持有权） channelId={} holder={}", channelId, instanceId);
        return false;
    }

    public void release(Long channelId) {
        if (channelId == null) {
            return;
        }
        int rows = externalChannelMapper.releaseWsLease(channelId, instanceId);
        if (rows > 0) {
            log.info("飞书 WS 租约已释放 channelId={} holder={}", channelId, instanceId);
        }
    }

    private Date leaseUntil() {
        return new Date(System.currentTimeMillis() + leaseSeconds * 1000L);
    }

    private static String resolveInstanceId() {
        String pod = System.getenv("POD_NAME");
        if (StrUtil.isNotBlank(pod)) {
            return pod.trim();
        }
        pod = System.getenv("HOSTNAME");
        if (StrUtil.isNotBlank(pod)) {
            return pod.trim();
        }
        return "local-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
