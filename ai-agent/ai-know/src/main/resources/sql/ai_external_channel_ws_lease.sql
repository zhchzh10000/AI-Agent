-- 飞书 WebSocket 多实例租约：保证同一渠道仅一个 Pod 持有长连接
ALTER TABLE `ai_external_channel`
  ADD COLUMN `ws_holder` varchar(128) DEFAULT NULL COMMENT '当前持有 WS 的实例标识（Pod 名等）' AFTER `config`,
  ADD COLUMN `ws_lease_until` datetime DEFAULT NULL COMMENT 'WS 租约过期时间，过期后可被其他实例抢占' AFTER `ws_holder`;
