/** 思考链标签（与后端 AiChatServiceImpl 一致；think 放最后避免误匹配） */
export const THINK_TAG = '(?:redacted_thinking|thinking|think)'
export const THINK_OPEN_RE = new RegExp('<' + THINK_TAG + '>', 'i')
export const THINK_CLOSE_RE = new RegExp('</' + THINK_TAG + '>', 'i')

/** 从 SSE data 提取 chunk/think 正文字符串（兼容字符串 JSON、嵌套 data 字段） */
export function extractSseChunkContent (data) {
  if (data == null) return ''
  let payload = data
  if (typeof payload === 'string') {
    const trimmed = payload.trim()
    if (!trimmed) return ''
    if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
      try {
        payload = JSON.parse(trimmed)
      } catch (e) {
        return trimmed
      }
    } else {
      return trimmed
    }
  }
  if (payload && typeof payload === 'object') {
    if (typeof payload.content === 'string') return payload.content
    if (typeof payload.data === 'string') {
      try {
        const inner = JSON.parse(payload.data)
        if (inner && typeof inner.content === 'string') return inner.content
      } catch (e) { /* ignore */ }
    }
  }
  return ''
}

/** 解析  思考块与主回答 */
export function parseThinkBlocks (content) {
  if (!content || typeof content !== 'string') return { thinkParts: [], mainContent: content || '' }
  const TAG = THINK_TAG
  const regex = new RegExp('<' + TAG + '>([\\s\\S]*?)</' + TAG + '>', 'gi')
  const openTagRegex = new RegExp('<' + TAG + '>', 'i')
  const openCaptureRegex = new RegExp('<' + TAG + '>([\\s\\S]*)', 'i')
  const thinkParts = []
  let match
  while ((match = regex.exec(content)) !== null) {
    const part = (match[1] || '').trim()
    if (part) thinkParts.push(part)
  }
  let mainContent = content.replace(regex, '').trim()
  const openIdx = mainContent.search(openTagRegex)
  if (openIdx !== -1) {
    const unclosedMatch = mainContent.match(openCaptureRegex)
    if (unclosedMatch) {
      const part = (unclosedMatch[1] || '').trim()
      if (part || !THINK_CLOSE_RE.test(content)) thinkParts.push(part)
    }
    mainContent = mainContent.slice(0, openIdx).trim()
  }
  return { thinkParts, mainContent }
}

/** 将思考增量写入助手消息 content（开/闭标签由前后端共同维护） */
export function appendThinkDeltaToContent (prevContent, delta) {
  const piece = delta == null ? '' : String(delta)
  if (!piece) return prevContent || ''
  let content = prevContent || ''
  if (!THINK_OPEN_RE.test(content)) {
    return '<think>' + piece
  }
  if (THINK_CLOSE_RE.test(content)) {
    return content + piece
  }
  const closeIdx = content.search(THINK_CLOSE_RE)
  if (closeIdx === -1) {
    return content + piece
  }
  return content.slice(0, closeIdx) + piece + content.slice(closeIdx)
}
