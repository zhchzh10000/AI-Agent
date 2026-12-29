-- 飞书外部渠道接入方式：im_bot=聊天框机器人（长连接），h5_app=应用跳转 H5（无长连接）
ALTER TABLE `ai_external_channel`
  ADD COLUMN `access_mode` varchar(16) NOT NULL DEFAULT 'im_bot'
    COMMENT '接入方式：im_bot聊天框 h5_app应用跳转'
    AFTER `channel_type`;

UPDATE `ai_external_channel` SET `access_mode` = 'im_bot' WHERE `access_mode` IS NULL OR `access_mode` = '';

CREATE INDEX `idx_access_mode` ON `ai_external_channel` (`access_mode`);
