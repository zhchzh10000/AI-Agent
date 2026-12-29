/** 解析 partner settings 的 from 查询（来源智能体聊天页） */
import { loadAgentChatLastContext } from '@/utils/agentChatContext'

export function parsePartnerSettingsFromQuery(fromRaw) {
  if (!fromRaw) return null
  try {
    const decoded = decodeURIComponent(String(fromRaw))
    const url = new URL(decoded, window.location.origin)
    const query = {}
    url.searchParams.forEach((value, key) => {
      query[key] = value
    })
    return {
      path: url.pathname,
      query,
      fullPath: decoded
    }
  } catch (e) {
    return null
  }
}

export function agentContextFromPartnerRoute(route) {
  const parsed = parsePartnerSettingsFromQuery(route && route.query && route.query.from)
  if (parsed && parsed.path === '/agentChat') {
    const q = parsed.query || {}
    const idStr = q.id != null ? String(q.id) : ''
    const idNum = idStr ? Number(idStr) : null
    const sessionIdStr = q.sessionId != null ? String(q.sessionId) : ''
    const sessionIdNum = sessionIdStr ? Number(sessionIdStr) : null
    return {
      id: idNum != null && !Number.isNaN(idNum) ? idNum : null,
      uniqueKey: q.uniqueKey ? String(q.uniqueKey) : '',
      name: q.name ? String(q.name) : (route.query.agentName ? String(route.query.agentName) : ''),
      description: q.description ? String(q.description) : '',
      sessionId: sessionIdNum != null && !Number.isNaN(sessionIdNum) ? sessionIdNum : null,
      returnPath: parsed.fullPath,
      returnQuery: { ...q }
    }
  }
  return loadAgentChatLastContext()
}

/** 在 partner settings 子页间跳转时保留 from / tab 等查询 */
export function partnerSettingsNavQuery(route, extra = {}) {
  const q = { ...(route && route.query ? route.query : {}) }
  Object.assign(q, extra)
  return q
}

export function buildAgentChatPath(agentContext, sessionId) {
  if (!agentContext) return '/agentChat'
  const query = { ...(agentContext.returnQuery || {}) }
  if (sessionId != null) {
    query.sessionId = String(sessionId)
  } else {
    delete query.sessionId
  }
  const qs = new URLSearchParams(query).toString()
  return '/agentChat' + (qs ? '?' + qs : '')
}
