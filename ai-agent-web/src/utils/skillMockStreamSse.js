/**
 * 消费技能 mock-stream 的 SSE 响应，聚合为正文字符串。
 * （技能「使用页」可走自行增量解析并更新 UI）
 */
import { stripSkillAssistantLeakMarkup } from '@/utils/skillAssistantSanitize'

function skillStreamTextDeltaFromParsedJson(v) {
  if (v == null || typeof v !== 'object') return ''
  if (v.object !== 'chat.completion.chunk') return ''
  if (!Array.isArray(v.choices) || !v.choices.length) return ''
  const delta = v.choices[0] && v.choices[0].delta
  if (delta && typeof delta.content === 'string') return delta.content
  return ''
}

function skillSseParseEventBlock(eventBlock) {
  const lines = String(eventBlock || '').split('\n')
  let sseEvent = null
  const parts = []
  for (const rawLine of lines) {
    const line = rawLine.replace(/\r$/, '')
    const t = line.trim()
    if (!t) continue
    if (t.charAt(0) === ':') continue
    const evM = t.match(/^event:\s*(.*)$/i)
    if (evM) {
      sseEvent = ((evM[1] != null ? evM[1] : '') || '').trim() || null
      continue
    }
    if (/^id:\s*/i.test(t) || /^retry:\s*/i.test(t)) continue
    const dm = line.match(/^data:\s?(.*)$/i)
    if (dm) parts.push(dm[1] != null ? dm[1] : '')
  }
  const merged = parts.length ? parts.join('\n') : ''
  return { sseEvent, merged }
}

function skillSseProcessEventBlockTextOnly(eventBlock, sseState) {
  const { sseEvent, merged } = skillSseParseEventBlock(eventBlock)
  let p = merged == null ? '' : String(merged).replace(/^\uFEFF/, '')
  const trimmed = p.trim()
  if (!trimmed) return ''
  if (trimmed === '[DONE]' || trimmed === '"[DONE]"') {
    if (sseState && typeof sseState === 'object') sseState.streamDone = true
    return ''
  }
  try {
    const v = JSON.parse(trimmed)
    return skillStreamTextDeltaFromParsedJson(v)
  } catch (e) {
    return ''
  }
}

function skillSseDrainCompleteEvents(state, textChunk) {
  if (textChunk != null && textChunk !== '') {
    state.buffer += String(textChunk).replace(/\r\n/g, '\n')
  }
  if (state.buffer.length && state.buffer.charCodeAt(0) === 0xfeff) {
    state.buffer = state.buffer.slice(1)
  }
  let delta = ''
  while (true) {
    if (state.streamDone) break
    const idx = state.buffer.indexOf('\n\n')
    if (idx < 0) break
    const block = state.buffer.slice(0, idx).replace(/\r/g, '')
    state.buffer = state.buffer.slice(idx + 2)
    const piece = skillSseProcessEventBlockTextOnly(block, state)
    if (piece != null && piece.length > 0) delta += piece
    if (state.streamDone) break
  }
  return delta
}

function skillSseFinalizeTail(state) {
  const rest = (state.buffer || '').replace(/\r/g, '').replace(/\uFEFF/g, '').trimEnd()
  state.buffer = ''
  if (!rest) return ''
  const piece = skillSseProcessEventBlockTextOnly(rest, state)
  if (piece == null || piece.length === 0) return ''
  return piece
}

function consumeSkillSseTextAsStreamFat(sseText) {
  const state = { buffer: '', streamDone: false }
  const head = String(sseText || '').replace(/^\uFEFF/, '').replace(/\r\n/g, '\n')
  let built = skillSseDrainCompleteEvents(state, head)
  built += skillSseFinalizeTail(state)
  return built
}

/**
 * 使用 fetch ReadableStream，或单次 text() 整块解析；
 * @param {Response} resp fetch 返回值
 * @returns {Promise<string>}
 */
export async function consumeSkillMockStreamResponse(resp) {
  let built = ''
  if (!resp.body || typeof resp.body.getReader !== 'function') {
    const fat = await resp.text()
    built = consumeSkillSseTextAsStreamFat(fat)
    return stripSkillAssistantLeakMarkup(built)
  }
  const reader = resp.body.getReader()
  const dec = new TextDecoder()
  const sseState = { buffer: '', streamDone: false }
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      const chunk = dec.decode(value, { stream: true })
      const inc = skillSseDrainCompleteEvents(sseState, chunk)
      if (inc) built += inc
      if (sseState.streamDone) {
        try {
          await reader.cancel('[DONE]')
        } catch (ignore) {
          /* noop */
        }
        break
      }
    }
    const flushed = dec.decode()
    if (flushed) {
      const incFlush = skillSseDrainCompleteEvents(sseState, flushed)
      if (incFlush) built += incFlush
    }
    const tail = skillSseFinalizeTail(sseState)
    if (tail) built += tail
  } catch (e) {
    /* read/cancel/decode 过程中断：仍返回已拼接片段 */
    void e
  } finally {
    try {
      reader.releaseLock()
    } catch (_e2) {
      void _e2
      /* 已解锁或取消后再次释放等 */
    }
  }
  return stripSkillAssistantLeakMarkup(built)
}
