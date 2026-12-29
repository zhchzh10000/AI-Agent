/**
 * 解析 fetch POST 返回的 SSE 流（event:/data: 行格式）
 */
export async function consumeFetchSse(reader, handlers = {}) {
  const onEvent = handlers.onEvent || (() => {})
  const decoder = new TextDecoder()
  let buffer = ''
  let currentEventType = 'chunk'

  const dispatchLineBlock = async (lines) => {
    let pendingData = null
    for (const line of lines) {
      if (line.trim() === '') {
        if (pendingData !== null) {
          try {
            await onEvent(currentEventType, pendingData)
          } catch (e) {
            throw e
          }
          pendingData = null
        }
        currentEventType = 'chunk'
        continue
      }
      if (line.startsWith('event:')) {
        currentEventType = line.substring(6).trim()
      } else if (line.startsWith('data:')) {
        const dataStr = line.substring(5).trim()
        if (dataStr) {
          try {
            pendingData = JSON.parse(dataStr)
          } catch (e) {
            console.error('SSE JSON 解析失败', e, dataStr)
          }
        }
      }
    }
    if (pendingData !== null) {
      await onEvent(currentEventType, pendingData)
    }
  }

  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    const lines = buffer.split('\n')
    buffer = lines.pop() || ''
    await dispatchLineBlock(lines)
  }

  if (buffer.trim()) {
    await dispatchLineBlock(buffer.split('\n'))
  }
}

export function resolveSseEventType(eventType, data) {
  if (data && typeof data === 'object' && data.eventType) {
    const inner = String(data.eventType).toLowerCase()
    if (['complete', 'references', 'error', 'start', 'stage', 'chunk'].includes(inner)) {
      return inner
    }
  }
  return (eventType || 'chunk').toLowerCase()
}

export function extractSseChunkContent(data) {
  if (!data) return ''
  if (typeof data.content === 'string') return data.content
  if (typeof data === 'string') return data
  return ''
}
