-- 问答落库时记录当时使用的对话模型、联网检索模型（展示名），供统计「用户提问详情」展示
ALTER TABLE ai_chat_message
    ADD COLUMN chat_model_name VARCHAR(512) DEFAULT NULL COMMENT '生成该回复时使用的对话模型（服务商/名称快照）' AFTER used_web_search,
    ADD COLUMN web_search_engine VARCHAR(512) DEFAULT NULL COMMENT '启用联网时使用的联网检索模型（服务商/名称快照）' AFTER chat_model_name;

ALTER TABLE ai_chat_message_version
    ADD COLUMN chat_model_name VARCHAR(512) DEFAULT NULL COMMENT '该版本生成时使用的对话模型快照' AFTER used_web_search,
    ADD COLUMN web_search_engine VARCHAR(512) DEFAULT NULL COMMENT '该版本启用联网时使用的联网检索模型快照' AFTER chat_model_name;
