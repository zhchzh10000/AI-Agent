/** 输入前缀：发送时自动视为新话题并剥离 */
const NEW_TOPIC_PREFIX_PATTERNS = [
  /^\/新话题\s+/,
  /^\/new\s+/i,
  /^新话题[:：]\s*/
]

const SLASH_MENU_PATTERNS = ['/', '/新', '/新话', '/新话题']

/** 空闲自动新话题阈值。设为 Infinity = 关闭「30 分钟无活动自动新话题」机制
 *  （同时停用历史分割线）。新话题改为仅由用户手动触发（/新话题 前缀或菜单）。 */
export const AUTO_NEW_TOPIC_IDLE_MS = Number.POSITIVE_INFINITY

/**
 * 解析 outgoing 消息：是否按新话题发送，以及剥离前缀后的正文。
 * @param {string} raw
 * @param {boolean} pendingFlag 输入区已标记「下一条为新话题」
 */
export function parseNewTopicOutgoing (raw, pendingFlag) {
  let message = (raw || '').trim()
  let newTopic = !!pendingFlag
  for (const pattern of NEW_TOPIC_PREFIX_PATTERNS) {
    if (pattern.test(message)) {
      newTopic = true
      message = message.replace(pattern, '').trim()
      break
    }
  }
  return { message, newTopic }
}

/** 有历史消息时，输入 `/` 或 `/新话题` 前缀是否展示斜杠菜单 */
export function shouldShowSlashMenu (text) {
  const t = (text || '').trim()
  return SLASH_MENU_PATTERNS.includes(t)
}

/** 用户完整输入 `/新话题` 时自动激活 */
export function isSlashNewTopicComplete (text) {
  return (text || '').trim() === '/新话题'
}

export function parseMessageTimestamp (msg) {
  if (!msg) return null
  const raw = msg.createTime ?? msg.create_time ?? msg.timestamp
  if (raw == null || raw === '') return null
  if (typeof raw === 'number') {
    return raw > 1e12 ? raw : raw * 1000
  }
  const t = new Date(raw).getTime()
  return Number.isNaN(t) ? null : t
}

export function getLastConversationActivityAt (messages, fallbackLastAt = null) {
  if (Array.isArray(messages)) {
    for (let i = messages.length - 1; i >= 0; i--) {
      const t = parseMessageTimestamp(messages[i])
      if (t != null) return t
    }
  }
  return fallbackLastAt != null ? fallbackLastAt : null
}

export function shouldAutoNewTopicByIdle (
  messages,
  now = Date.now(),
  idleMs = AUTO_NEW_TOPIC_IDLE_MS,
  fallbackLastAt = null
) {
  if (!messages || messages.length === 0) return false
  const lastAt = getLastConversationActivityAt(messages, fallbackLastAt)
  if (lastAt == null) return false
  return now - lastAt >= idleMs
}

/**
 * 发送前综合判定：手动新话题 / 前缀 / 空闲超时。
 */
export function resolveNewTopicOnSend (
  raw,
  pendingFlag,
  messages,
  now = Date.now(),
  fallbackLastAt = null,
  idleMs = AUTO_NEW_TOPIC_IDLE_MS
) {
  const parsed = parseNewTopicOutgoing(raw, pendingFlag)
  if (parsed.newTopic) {
    return parsed
  }
  if (shouldAutoNewTopicByIdle(messages, now, idleMs, fallbackLastAt)) {
    return { ...parsed, newTopic: true, autoIdle: true }
  }
  return parsed
}

/**
 * 历史消息按时间间隔补「新话题」分割线（仅 UI，不持久化）。
 */
export function applyIdleNewTopicDividers (messages, idleMs = AUTO_NEW_TOPIC_IDLE_MS) {
  if (!messages || messages.length === 0) return messages
  let lastAt = null
  return messages.map((msg, index) => {
    const at = parseMessageTimestamp(msg)
    let isNewTopic = !!msg.isNewTopic
    if (
      !isNewTopic &&
      index > 0 &&
      msg.role === 'user' &&
      lastAt != null &&
      at != null &&
      at - lastAt >= idleMs
    ) {
      isNewTopic = true
    }
    if (at != null) lastAt = at
    return isNewTopic === msg.isNewTopic ? msg : { ...msg, isNewTopic }
  })
}
