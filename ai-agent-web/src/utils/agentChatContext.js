const STORAGE_KEY = 'agentChat:lastContext'

/** 智能体聊天页写入：供技能设置页恢复左侧对话记录 */
export function saveAgentChatLastContext(ctx) {
  if (!ctx || (ctx.id == null && !ctx.uniqueKey)) return
  try {
    const returnQuery = { ...(ctx.returnQuery || {}) }
    if (ctx.id != null) returnQuery.id = String(ctx.id)
    if (ctx.uniqueKey) returnQuery.uniqueKey = String(ctx.uniqueKey)
    if (ctx.name) returnQuery.name = String(ctx.name)
    if (ctx.description) returnQuery.description = String(ctx.description)
    if (ctx.stage) returnQuery.stage = String(ctx.stage)
    if (ctx.kbVisible != null) returnQuery.kbVisible = ctx.kbVisible ? '1' : '0'
    if (ctx.kbDefaultEnabled != null) returnQuery.kbDefaultEnabled = ctx.kbDefaultEnabled ? '1' : '0'
    if (ctx.sessionId != null) returnQuery.sessionId = String(ctx.sessionId)
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify({
      id: ctx.id != null ? Number(ctx.id) : null,
      uniqueKey: ctx.uniqueKey ? String(ctx.uniqueKey) : '',
      name: ctx.name ? String(ctx.name) : '',
      description: ctx.description ? String(ctx.description) : '',
      stage: ctx.stage ? String(ctx.stage) : '',
      kbVisible: ctx.kbVisible != null ? !!ctx.kbVisible : true,
      kbDefaultEnabled: ctx.kbDefaultEnabled != null ? !!ctx.kbDefaultEnabled : true,
      sessionId: ctx.sessionId != null ? Number(ctx.sessionId) : null,
      returnQuery
    }))
  } catch (e) {
    /* ignore quota / private mode */
  }
}

export function loadAgentChatLastContext() {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const data = JSON.parse(raw)
    if (!data || (data.id == null && !data.uniqueKey)) return null
    const idNum = data.id != null ? Number(data.id) : null
    const sessionIdNum = data.sessionId != null ? Number(data.sessionId) : null
    return {
      id: idNum != null && !Number.isNaN(idNum) ? idNum : null,
      uniqueKey: data.uniqueKey ? String(data.uniqueKey) : '',
      name: data.name ? String(data.name) : '',
      description: data.description ? String(data.description) : '',
      kbVisible: data.kbVisible != null ? !!data.kbVisible : true,
      kbDefaultEnabled: data.kbDefaultEnabled != null ? !!data.kbDefaultEnabled : true,
      sessionId: sessionIdNum != null && !Number.isNaN(sessionIdNum) ? sessionIdNum : null,
      returnQuery: data.returnQuery && typeof data.returnQuery === 'object' ? { ...data.returnQuery } : {}
    }
  } catch (e) {
    return null
  }
}

/** 构造 settings 路由上的 from 参数（编码后的 /agentChat?...） */
export function buildAgentChatFromQuery(ctx) {
  if (!ctx) return ''
  const query = { ...(ctx.returnQuery || {}) }
  if (ctx.id != null) query.id = String(ctx.id)
  if (ctx.uniqueKey) query.uniqueKey = String(ctx.uniqueKey)
  if (ctx.name) query.name = String(ctx.name)
  if (ctx.description) query.description = String(ctx.description)
  if (ctx.kbVisible != null) query.kbVisible = ctx.kbVisible ? '1' : '0'
  if (ctx.kbDefaultEnabled != null) query.kbDefaultEnabled = ctx.kbDefaultEnabled ? '1' : '0'
  if (ctx.sessionId != null) query.sessionId = String(ctx.sessionId)
  const qs = new URLSearchParams(query).toString()
  return encodeURIComponent('/agentChat' + (qs ? '?' + qs : ''))
}

/** 跳转技能设置时附带 from / agentName，保证侧栏可恢复 */
export function partnerSettingsQueryFromAgent(ctx, extra = {}) {
  const query = { section: 'skills', tab: 'mine', ...extra }
  if (ctx) {
    query.from = buildAgentChatFromQuery(ctx)
    if (ctx.name) query.agentName = ctx.name
  }
  return query
}
