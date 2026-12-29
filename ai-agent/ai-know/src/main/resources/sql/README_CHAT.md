# 聊天功能数据库表创建脚本

## 执行SQL脚本

请执行 `chat_tables.sql` 创建聊天相关的数据库表。若智能体附件解析报错 **Incorrect string value for column 'content_text'**，说明表或连接未使用 utf8mb4，请：

1. 在数据源 URL 中使用 `characterEncoding=utf8mb4`（见 application-druid.yml）
2. 对已存在的表执行 `chat_attachment_utf8mb4_fix.sql` 转换字符集

然后执行以下脚本创建表（若尚未创建）：

```sql
-- 聊天会话表
CREATE TABLE IF NOT EXISTS `ai_chat_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `agent_id` BIGINT NOT NULL COMMENT '智能体ID',
  `title` VARCHAR(200) NOT NULL COMMENT '会话标题',
  `session_key` VARCHAR(64) NOT NULL COMMENT '会话唯一标识',
  `user_key` VARCHAR(64) DEFAULT 'default' COMMENT '用户标识',
  `deleted` BIGINT DEFAULT 0 COMMENT '逻辑删除时间戳（毫秒），0/NULL 表示未删除',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_time` DATETIME DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_agent_user` (`agent_id`, `user_key`),
  KEY `idx_session_key` (`session_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天会话表';

-- 聊天消息表
CREATE TABLE IF NOT EXISTS `ai_chat_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `session_id` BIGINT NOT NULL COMMENT '会话ID',
  `role` VARCHAR(20) NOT NULL COMMENT '消息角色：user, assistant, system',
  `content` TEXT NOT NULL COMMENT '消息内容',
  `message_order` INT NOT NULL COMMENT '消息序号',
  `document_ids` VARCHAR(500) DEFAULT NULL COMMENT '关联的文档ID列表（逗号分隔）',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_session_order` (`session_id`, `message_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天消息表';
```

## 配置文件说明

在 `application.yml` 中已添加以下配置：

```yaml
ai:
  chat:
    api-url: https://api.chatanywhere.tech
    api-key: YOUR_API_KEY
    model-name: gpt-4o-mini
```

## 功能说明

1. **会话管理**：每个智能体可以有多个会话，每个会话包含多条消息
2. **消息历史**：支持查看历史消息，最多加载最近10条用于上下文
3. **知识库集成**：聊天时会自动搜索知识库，并将相关内容作为上下文提供给AI
4. **文档引用**：AI回复中会标注引用的文档
