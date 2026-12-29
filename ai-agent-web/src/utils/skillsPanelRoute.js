function pickQuery(v) {
  if (v == null) return ''
  return Array.isArray(v) ? String(v[0] || '') : String(v)
}

/** 智能体聊天页右侧技能面板（path 始终 /agentChat，仅 query.panel 变化） */
export function isAgentChatSkillPanelRoute(route) {
  if (!route) return false
  const p = route.path || ''
  if (p !== '/agentChat' && p !== '/agentChat/') return false
  const panel = pickQuery(route.query && route.query.panel)
  return panel === 'skills' || panel === 'skills-create' || panel === 'skills-detail'
}

export function agentChatSkillPanelMode(route) {
  const panel = pickQuery(route && route.query && route.query.panel)
  if (panel === 'skills-create') return 'create'
  if (panel === 'skills-detail') return 'detail'
  if (panel === 'skills') return 'list'
  return null
}

/** 发布页独立技能市场（/skill-market，无 Layout） */
export function isSkillMarketRoute(route) {
  const p = (route && route.path) || ''
  return p === '/skill-market' || p.startsWith('/skill-market/')
}

/** 与 SkillsSection 等组件一致的移动端断点 */
export function isMobileViewport() {
  if (typeof window === 'undefined' || !window.matchMedia) return false
  return window.matchMedia('(max-width: 768px)').matches
}

export function skillsPanelBasePath(route) {
  if (isAgentChatSkillPanelRoute(route)) return '/agentChat'
  if (isSkillMarketRoute(route)) return '/skill-market'
  return '/partner/settings'
}

/** 子页跳转时保留智能体 query（id/uniqueKey/name/stage/sessionId 等） */
export function skillsPanelNavQuery(route, extra = {}) {
  const q = { ...(route && route.query ? route.query : {}) }
  Object.assign(q, extra)
  return q
}

export function agentChatQueryFromRoute(route) {
  const q = (route && route.query) || {}
  const out = {}
  ;['id', 'uniqueKey', 'name', 'description', 'stage', 'sessionId'].forEach((k) => {
    const v = pickQuery(q[k])
    if (v) out[k] = v
  })
  return out
}

/** 打开/切换智能体聊天内技能子面板（不更换 path，避免整页重载） */
export function agentChatSkillsNav(route, panel, extra = {}) {
  const q = skillsPanelNavQuery(route, extra)
  if (panel) {
    q.panel = panel
  } else {
    delete q.panel
  }
  if (panel !== 'skills-detail') {
    delete q.skillId
  }
  return { path: '/agentChat', query: q }
}

/** 关闭技能面板，回到同页聊天（仅改 query） */
export function backToAgentChatFromSkills(route) {
  const q = { ...(route && route.query ? route.query : {}) }
  ;['panel', 'skillId', 'section', 'tab'].forEach((k) => {
    delete q[k]
  })
  return { path: '/agentChat', query: q }
}

/** 发布页技能市场 → 返回 /public/chat，保留智能体 query（uniqueKey/id/name/stage 等） */
export function backToPublicChatFromSkills(route) {
  const rawFrom = pickQuery(route && route.query && route.query.from)
  if (rawFrom) {
    const u = new URL(decodeURIComponent(rawFrom), window.location.origin)
    const query = {}
    u.searchParams.forEach((v, k) => {
      query[k] = v
    })
    return { path: u.pathname, query }
  }
  const q = { ...(route && route.query ? route.query : {}) }
  ;['from', 'section', 'tab', 'panel', 'skillId'].forEach((k) => {
    delete q[k]
  })
  return { path: '/public/chat', query: q }
}

export function agentChatSkillDetailId(route) {
  if (!route) return ''
  if (isAgentChatSkillPanelRoute(route) && pickQuery(route.query.skillId)) {
    return pickQuery(route.query.skillId)
  }
  return route.params && route.params.id != null ? String(route.params.id) : ''
}
