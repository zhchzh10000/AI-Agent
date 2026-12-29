package com.wanji.know.chat.turn;

/**
 * 单轮对话类型，决定检索与历史策略。
 */
public enum ChatTurnType {
    /** 独立新问题 */
    NEW_TOPIC,
    /** 对上一话题的追问（指代、省略） */
    FOLLOW_UP
}
