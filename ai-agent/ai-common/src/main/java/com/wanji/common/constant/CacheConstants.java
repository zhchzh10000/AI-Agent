package com.wanji.common.constant;

/**
 * 缓存的key 常量
 * 
 * @author wanji
 */
public class CacheConstants
{
    /**
     * 登录用户 redis key
     */
    public static final String LOGIN_TOKEN_KEY = "login_tokens:";

    /**
     * 验证码 redis key
     */
    public static final String CAPTCHA_CODE_KEY = "captcha_codes:";

    /**
     * 参数管理 cache key
     */
    public static final String SYS_CONFIG_KEY = "sys_config:";

    /**
     * 字典管理 cache key
     */
    public static final String SYS_DICT_KEY = "sys_dict:";

    /**
     * 防重提交 redis key
     */
    public static final String REPEAT_SUBMIT_KEY = "repeat_submit:";

    /**
     * 限流 redis key
     */
    public static final String RATE_LIMIT_KEY = "rate_limit:";

    /**
     * 登录账户密码错误次数 redis key
     */
    public static final String PWD_ERR_CNT_KEY = "pwd_err_cnt:";

    /**
     * 会话知识库选择 redis key（按 sessionId 存储，永久有效）
     */
    public static final String CHAT_KB_SELECTION_KEY = "chat_kb_selection:";

    /**
     * 会话检索缓存 redis key（按 sessionId 存储上一轮命中文档，TTL 见 ai.chat-turn.retrieval-cache.ttl-seconds）
     */
    public static final String CHAT_RETRIEVAL_CACHE_KEY = "chat_retrieval_cache:";

    /**
     * 智能伙伴用户偏好（按 username 存储 skill 模型选择等）
     */
    public static final String PARTNER_USER_SETTINGS_KEY = "partner_user_settings:";
}
