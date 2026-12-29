/**
 * 智能体聊天：将当前问答补充录入知识库（TEXT）的选项与文案工具
 */

/** 统一知识库条目（兼容 ChatKnowledgeBaseResponse 与 AiKnowledge） */
export function normalizeKnowledgeBaseItem(kb) {
  if (!kb || kb.id == null) return null
  const parentName = (kb.parentName || '').trim()
  let parentId = kb.parentId != null ? kb.parentId : null
  let level = kb.level != null ? Number(kb.level) : null
  if (level == null) {
    level = parentId != null || parentName ? 2 : 1
  }
  return {
    id: kb.id,
    name: (kb.name || '').trim() || '未命名',
    description: kb.description,
    parentId,
    parentName,
    level
  }
}

/**
 * 构建知识库级联：仅二级（叶子）可选；一级仅用于展开分组。
 */
export function buildKbSupplementCascaderOptions(knowledgeBases) {
  const list = (Array.isArray(knowledgeBases) ? knowledgeBases : [])
    .map(normalizeKnowledgeBaseItem)
    .filter(Boolean)
  if (!list.length) return []

  const level1 = list.filter(k => k.level === 1)
  const level2 = list.filter(k => k.level === 2)
  const level1ById = {}
  level1.forEach(k => {
    level1ById[String(k.id)] = k
  })

  /** @type {Map<string, { label: string, parentId: string|null, children: Array<{value, label}> }>} */
  const groups = new Map()

  for (const child of level2) {
    let groupKey
    let groupLabel
    let parentId = null
    const pid = child.parentId != null ? String(child.parentId) : null
    if (pid && level1ById[pid]) {
      groupKey = 'id:' + pid
      groupLabel = level1ById[pid].name
      parentId = pid
    } else if (child.parentName) {
      groupKey = 'name:' + child.parentName
      groupLabel = child.parentName
    } else {
      groupKey = 'orphan'
      groupLabel = '未分组'
    }
    if (!groups.has(groupKey)) {
      groups.set(groupKey, { label: groupLabel, parentId, children: [] })
    }
    groups.get(groupKey).children.push({
      value: child.id,
      label: child.name
    })
  }

  const options = []
  const groupedParentIds = new Set()

  for (const [key, g] of groups) {
    if (g.parentId && level1ById[g.parentId]) {
      groupedParentIds.add(g.parentId)
      options.push({
        value: level1ById[g.parentId].id,
        label: g.label,
        children: g.children
      })
    } else if (g.children.length === 1 && groups.size === 1 && key === 'orphan') {
      options.push(g.children[0])
    } else {
      options.push({
        value: 'p-' + key,
        label: g.label,
        children: g.children.length ? g.children : undefined
      })
    }
  }

  // 仅绑定一级且无二级：展示但不可选（必须选叶子）
  for (const l1 of level1) {
    if (!groupedParentIds.has(String(l1.id))) {
      const hasChild = level2.some(c => String(c.parentId) === String(l1.id))
      if (!hasChild) {
        options.push({ value: l1.id, label: l1.name, disabled: true })
      }
    }
  }

  if (!options.length && level2.length) {
    return level2.map(c => ({ value: c.id, label: c.name }))
  }

  return options
}

/** 是否为级联中的叶子选项（用户实际选中的值） */
export function isLeafInKbSupplementCascader(knowledgeId, options) {
  if (knowledgeId == null || knowledgeId === '') return false
  const target = String(knowledgeId)
  if (target.startsWith('p-')) return false
  let found = false
  const walk = (nodes) => {
    for (const o of nodes || []) {
      if (o.disabled) continue
      if (o.children && o.children.length) {
        walk(o.children)
      } else if (o.value != null && String(o.value) === target) {
        found = true
        return
      }
    }
  }
  walk(options)
  return found
}

/** 绑定列表中的条目是否为可录入的二级（叶子） */
export function isKbSupplementLeafItem(item) {
  if (!item) return false
  const level = item.level != null ? Number(item.level) : null
  if (level === 2) return true
  if (item.parentId != null && item.parentId !== '') return true
  if ((item.parentName || '').trim()) return true
  return false
}

/** 是否至少有一个可选叶子节点 */
export function hasSelectableKbLeaves(options) {
  if (!options || !options.length) return false
  const walk = (nodes) => {
    for (const o of nodes) {
      if (o.disabled) continue
      if (o.children && o.children.length) {
        if (walk(o.children)) return true
      } else if (o.value != null && !String(o.value).startsWith('p-')) {
        return true
      }
    }
    return false
  }
  return walk(options)
}

/**
 * 提交用：必须为二级知识库（叶子节点）。
 * @returns {{ id: number|string }|{ error: string }}
 */
export function resolveSupplementKnowledgeId(knowledgeId, knowledgeBases, cascaderOptions) {
  if (knowledgeId == null || knowledgeId === '') return { error: '请选择知识库' }
  const opts = cascaderOptions || buildKbSupplementCascaderOptions(knowledgeBases)
  if (isLeafInKbSupplementCascader(knowledgeId, opts)) {
    return { id: knowledgeId }
  }
  const list = (Array.isArray(knowledgeBases) ? knowledgeBases : [])
    .map(normalizeKnowledgeBaseItem)
    .filter(Boolean)
  const item = list.find(k => String(k.id) === String(knowledgeId))
  if (item) {
    if (isKbSupplementLeafItem(item)) {
      return { id: item.id }
    }
    const children = list.filter(
      c => isKbSupplementLeafItem(c) && c.parentId != null && String(c.parentId) === String(item.id)
    )
    if (children.length === 0) {
      return { error: '该一级知识库下暂无二级目录，无法录入文档' }
    }
    return { error: '请选择二级知识库（叶子节点）' }
  }
  return { error: '请选择二级知识库（叶子节点）' }
}

/**
 * 聊天页知识库树：一级、二级均可勾选；一级勾选后由后端展开为其下已绑定二级。
 */
export function buildAgentKnowledgeTreeData(knowledgeBases) {
  const list = (Array.isArray(knowledgeBases) ? knowledgeBases : [])
    .map(normalizeKnowledgeBaseItem)
    .filter(Boolean)
  if (!list.length) return []

  const toNodeId = (raw) => (raw == null ? raw : (typeof raw === 'string' ? raw : String(raw)))
  const level1 = list.filter(k => k.level === 1)
  const level2 = list.filter(k => k.level === 2)
  const level1ById = {}
  level1.forEach(k => {
    level1ById[String(k.id)] = k
  })

  const groups = new Map()
  for (const child of level2) {
    const pid = child.parentId != null ? String(child.parentId) : null
    let groupKey
    let groupLabel
    let parentId = null
    if (pid && level1ById[pid]) {
      groupKey = 'id:' + pid
      groupLabel = level1ById[pid].name
      parentId = pid
    } else if (child.parentName) {
      groupKey = 'name:' + child.parentName
      groupLabel = child.parentName
    } else {
      groupKey = 'orphan'
      groupLabel = '未分组'
    }
    if (!groups.has(groupKey)) {
      groups.set(groupKey, { label: groupLabel, parentId, children: [] })
    }
    groups.get(groupKey).children.push(child)
  }

  const tree = []
  const groupedParentIds = new Set()

  for (const [key, g] of groups) {
    if (g.parentId && level1ById[g.parentId]) {
      groupedParentIds.add(g.parentId)
      tree.push({
        id: toNodeId(level1ById[g.parentId].id),
        label: g.label,
        disabled: false,
        children: g.children.map(c => ({
          id: toNodeId(c.id),
          label: c.name,
          disabled: false
        }))
      })
    } else if (g.children.length) {
      tree.push({
        id: 'p-' + key,
        label: g.label,
        disabled: false,
        children: g.children.map(c => ({
          id: toNodeId(c.id),
          label: c.name,
          disabled: false
        }))
      })
    }
  }

  for (const l1 of level1) {
    if (!groupedParentIds.has(String(l1.id))) {
      const hasChild = level2.some(c => String(c.parentId) === String(l1.id))
      if (!hasChild) {
        tree.push({ id: toNodeId(l1.id), label: l1.name, disabled: false })
      }
    }
  }

  if (!tree.length && level2.length) {
    return level2.map(c => ({ id: toNodeId(c.id), label: c.name, disabled: false }))
  }

  return tree
}

/** 知识库级联为空时的提示文案 */
export function getKbSupplementEmptyTip(knowledgeBases, options) {
  const list = (Array.isArray(knowledgeBases) ? knowledgeBases : [])
    .map(normalizeKnowledgeBaseItem)
    .filter(Boolean)
  if (!list.length) {
    return '当前智能体未绑定知识库'
  }
  if (!options || !options.length) {
    return '未解析到可选知识库，请检查智能体关联配置'
  }
  const hasLevel2 = list.some(k => k.level === 2)
  const hasLevel1 = list.some(k => k.level === 1)
  if (!hasLevel2 && hasLevel1) {
    return '所绑定的一级知识库下暂无二级目录，请先在知识库管理中创建二级知识库'
  }
  return ''
}

/** 在消息列表中查找该条助手回复之前的用户问题 */
export function findUserQuestionBeforeAssistant(messages, assistantMsg) {
  const list = Array.isArray(messages) ? messages : []
  let idx = -1
  if (assistantMsg && assistantMsg.id != null) {
    idx = list.findIndex(m => m.id != null && String(m.id) === String(assistantMsg.id))
  }
  if (idx < 0 && assistantMsg) idx = list.indexOf(assistantMsg)
  if (idx < 0) return ''
  for (let i = idx - 1; i >= 0; i--) {
    if (list[i].role === 'user') {
      return String(list[i].content || '').trim()
    }
  }
  return ''
}

/** 默认正文：留空，由用户自行填写（问题仅用于标题，不写入正文） */
export function buildDefaultKbSupplementHtml() {
  return ''
}

/** 提交文档时默认携带的一个关键词（标题优先，否则用户问题） */
export function buildDefaultSupplementTags(title, userQuestion) {
  const t = (title || '').trim()
  if (t) return [t.length > 100 ? t.slice(0, 100) : t]
  const q = (userQuestion || '').trim()
  if (q) return [q.length > 100 ? q.slice(0, 100) : q]
  return ['补充录入']
}

/**
 * 调用 /know/documents/tokens 取一个词作为关键词；失败则用标题兜底。
 * @param {Function} tokensApi knowledgeBaseManagement.tokens
 */
export async function resolveOneSupplementTag(tokensApi, knowledgeId, title, userQuestion) {
  const fallback = buildDefaultSupplementTags(title, userQuestion)
  const text = (title || '').trim()
  const kid = knowledgeId != null ? knowledgeId : null
  if (!text || kid == null || typeof tokensApi !== 'function') {
    return fallback
  }
  try {
    const res = await tokensApi({
      indexName: [kid],
      text
    })
    if (res && res.code === 200 && Array.isArray(res.data) && res.data.length) {
      const first = String(res.data[0] || '').trim()
      if (first) {
        return [first.length > 100 ? first.slice(0, 100) : first]
      }
    }
  } catch (e) {
    console.warn('resolveOneSupplementTag', e)
  }
  return fallback
}

/** 与后端 batch 接口 key 一致：messageId_versionOrder */
/** 消息行补充按钮：图标与样式（按文档状态区分） */
export function getKbSupplementStatusUi(record) {
  if (!record || !record.submitted) {
    return {
      icon: 'el-icon-folder-add',
      btnClass: '',
      title: '补充录入知识库'
    }
  }
  const label = (record.documentStatusLabel || '').trim()
  const s = record.documentStatus || ''
  const canResubmit = record.canResubmit === true || s === 'rejected' || s === 'withdrawn'
  const titleWithLabel = label ? `已补充·${label}，点击查看` : '已补充录入，点击查看'
  const rejectBrief = (record.rejectReason || '').trim()
  const rejectInTitle = rejectBrief
    ? (rejectBrief.length > 40 ? rejectBrief.slice(0, 40) + '…' : rejectBrief)
    : ''
  const resubmitTitle = label
    ? `已补充·${label}，点击重新提交`
    : (s === 'withdrawn'
      ? '已撤回，点击重新提交'
      : (rejectInTitle ? `已驳回：${rejectInTitle}，点击重新提交` : '已驳回，点击重新提交'))
  const map = {
    pending: { icon: 'el-icon-time', btnClass: 'kb-supplement--pending', title: titleWithLabel },
    processing: { icon: 'el-icon-time', btnClass: 'kb-supplement--pending', title: titleWithLabel || '已补充·处理中，点击查看' },
    enabled: { icon: 'el-icon-circle-check', btnClass: 'kb-supplement--enabled', title: titleWithLabel },
    rejected: { icon: 'el-icon-circle-close', btnClass: 'kb-supplement--rejected', title: canResubmit ? resubmitTitle : titleWithLabel },
    withdrawn: { icon: 'el-icon-refresh-left', btnClass: 'kb-supplement--withdrawn', title: canResubmit ? resubmitTitle : titleWithLabel },
    failed: { icon: 'el-icon-warning-outline', btnClass: 'kb-supplement--failed', title: titleWithLabel }
  }
  return map[s] || { icon: 'el-icon-folder-checked', btnClass: 'kb-supplement--default', title: titleWithLabel }
}

/** 统计条展示项（图标与消息行补充按钮一致） */
export const KB_SUPPLEMENT_STAT_CHIPS = [
  { key: 'total', label: '已提交', statKey: 'totalSubmitted', icon: 'el-icon-document', toneClass: 'kb-supplement-stat--total' },
  { key: 'pending', label: '待审核', statKey: 'pendingCount', icon: 'el-icon-time', toneClass: 'kb-supplement-stat--pending' },
  { key: 'enabled', label: '已生效', statKey: 'enabledCount', icon: 'el-icon-circle-check', toneClass: 'kb-supplement-stat--enabled' },
  { key: 'rejected', label: '已驳回', statKey: 'rejectedCount', icon: 'el-icon-circle-close', toneClass: 'kb-supplement-stat--rejected' },
  { key: 'withdrawn', label: '已撤回', statKey: 'withdrawnCount', icon: 'el-icon-refresh-left', toneClass: 'kb-supplement-stat--withdrawn' },
  { key: 'failed', label: '失败', statKey: 'failedCount', icon: 'el-icon-warning-outline', toneClass: 'kb-supplement-stat--failed' }
]

export function buildKbSupplementStatChips(stats) {
  const s = stats || {}
  return KB_SUPPLEMENT_STAT_CHIPS.map(chip => ({
    ...chip,
    value: Number(s[chip.statKey]) || 0
  }))
}

export function emptyKbSupplementStats() {
  return {
    totalSubmitted: 0,
    pendingCount: 0,
    enabledCount: 0,
    rejectedCount: 0,
    withdrawnCount: 0,
    failedCount: 0
  }
}

export function emptyKbSupplementStatsGrouped() {
  return {
    agent: emptyKbSupplementStats(),
    bySessionId: {}
  }
}

/** 解析分组统计接口返回（兼容 Map 或普通对象） */
export function normalizeKbSupplementStatsGrouped(data) {
  const empty = emptyKbSupplementStatsGrouped()
  if (!data || typeof data !== 'object') return empty
  const agent = { ...empty.agent, ...(data.agent || {}) }
  const raw = data.bySessionId || {}
  const bySessionId = {}
  Object.keys(raw).forEach(k => {
    bySessionId[String(k)] = { ...emptyKbSupplementStats(), ...(raw[k] || {}) }
  })
  return { agent, bySessionId }
}

export function getKbSupplementStatsForSession(grouped, sessionId) {
  if (!grouped || sessionId == null) return emptyKbSupplementStats()
  const s = grouped.bySessionId && grouped.bySessionId[String(sessionId)]
  return s ? { ...emptyKbSupplementStats(), ...s } : emptyKbSupplementStats()
}

/** 问题下拉里「手动录入」固定 value */
export const KB_SUPPLEMENT_MANUAL_VALUE = 'manual'

/** 手动录入 messageId 占位（不关联会话消息） */
export const KB_SUPPLEMENT_MANUAL_MESSAGE_ID = 0

/** 解析有效的会话 ID（避免 Number(null) === 0） */
export function normalizeSupplementSessionId(sessionId) {
  if (sessionId == null || sessionId === '') return null
  const n = Number(sessionId)
  if (!Number.isFinite(n) || n <= 0) return null
  return n
}

export function isManualKbSupplementMessageId(messageId) {
  return Number(messageId) === KB_SUPPLEMENT_MANUAL_MESSAGE_ID
}

/** 下拉里「新建一条手动录入」 */
export function isManualKbSupplementNewOption(opt) {
  return !!(opt && opt.value === KB_SUPPLEMENT_MANUAL_VALUE)
}

export function isManualKbSupplementHistoryValue(value) {
  const s = String(value || '')
  return /^0_\d+_\d+$/.test(s) || /^0_\d+$/.test(s)
}

export function isManualKbSupplementOption(opt) {
  if (!opt) return false
  if (isManualKbSupplementNewOption(opt)) return true
  if (isManualKbSupplementHistoryValue(opt.value)) return true
  return Number(opt.messageId) === KB_SUPPLEMENT_MANUAL_MESSAGE_ID && opt.value !== KB_SUPPLEMENT_MANUAL_VALUE
}

export function buildManualKbSupplementOption() {
  return {
    value: KB_SUPPLEMENT_MANUAL_VALUE,
    messageId: 0,
    versionOrder: null,
    question: '',
    /** 选中后输入框展示（不含「新建」，新建走「+ 新建一条」按钮） */
    label: '手动录入',
    optionLabel: '手动录入（不关联会话问答）',
    questionLabel: '手动录入（不关联会话问答）',
    statusIcon: 'el-icon-edit-outline',
    statusClass: 'kb-supplement--manual',
    statusLabel: '',
    record: null,
    isManual: true
  }
}

/** 当前会话下手动录入占用的 versionOrder（messageId=0） */
export function nextManualKbSupplementVersionOrder(kbSupplementMap, sessionId) {
  if (sessionId == null || sessionId === '') return 0
  let max = -1
  const sid = String(sessionId)
  const map = kbSupplementMap || {}
  Object.keys(map).forEach((key) => {
    const rec = map[key]
    const mNew = new RegExp(`^0_${sid}_(\\d+)$`).exec(String(key))
    if (mNew) {
      const vo = parseInt(mNew[1], 10)
      if (!Number.isNaN(vo)) max = Math.max(max, vo)
      return
    }
    const mOld = /^0_(\d+)$/.exec(String(key))
    if (mOld && rec && rec.sessionId != null && String(rec.sessionId) === sid) {
      const vo = parseInt(mOld[1], 10)
      if (!Number.isNaN(vo)) max = Math.max(max, vo)
    }
  })
  return max + 1
}

/** 当前会话已提交的手动录入（用于问题下拉） */
export function buildManualKbSupplementHistoryOptions(kbSupplementMap, sessionId) {
  if (sessionId == null || sessionId === '') return []
  const sid = String(sessionId)
  const map = kbSupplementMap || {}
  const items = []
  const seen = new Set()

  Object.keys(map).forEach((key) => {
    const rec = map[key]
    if (!rec || !rec.submitted) return

    let vo = null
    const mNew = new RegExp(`^0_${sid}_(\\d+)$`).exec(String(key))
    if (mNew) {
      vo = parseInt(mNew[1], 10)
    } else {
      const mOld = /^0_(\d+)$/.exec(String(key))
      if (mOld && rec.sessionId != null && String(rec.sessionId) === sid) {
        vo = parseInt(mOld[1], 10)
      }
    }
    if (vo == null || Number.isNaN(vo)) return

    const value = kbSupplementMapKey(0, vo, sessionId)
    if (seen.has(value)) return
    seen.add(value)

    const record = rec
    const ui = getKbSupplementStatusUi(record)
    const title = (rec.title || '').trim()
    const shortTitle = title.length > 40 ? title.slice(0, 40) + '…' : title
    const questionLabel = shortTitle || `手动录入 ${vo + 1}`
    const statusLabel = (record.documentStatusLabel || '').trim()

    items.push({
      value,
      messageId: 0,
      versionOrder: vo,
      question: title,
      optionLabel: statusLabel ? `${questionLabel}（${statusLabel}）` : questionLabel,
      label: questionLabel,
      questionLabel,
      statusIcon: ui.icon,
      statusClass: ui.btnClass || 'kb-supplement--manual',
      statusLabel,
      record,
      isManual: true,
      isManualHistory: true
    })
  })

  items.sort((a, b) => (b.versionOrder || 0) - (a.versionOrder || 0))
  return items
}

/**
 * 当前会话可补充录入的问答选项（最新在前，首项为手动录入）
 * @param {Array} messages
 * @param {Object} kbSupplementMap
 * @param {(msg: object) => number} getVersionOrder
 */
export function buildKbSupplementQuestionOptions(messages, kbSupplementMap, getVersionOrder, sessionId) {
  const list = Array.isArray(messages) ? messages : []
  const map = kbSupplementMap || {}
  const opts = []
  for (let i = 0; i < list.length; i++) {
    const msg = list[i]
    if (!msg || msg.role !== 'assistant' || msg.id == null) continue
    const question = findUserQuestionBeforeAssistant(list, msg)
    if (!question) continue
    const versionOrder = typeof getVersionOrder === 'function' ? getVersionOrder(msg) : 0
    const value = kbSupplementMapKey(msg.id, versionOrder)
    const rec = map[value]
    const record = rec && rec.submitted ? rec : null
    const ui = getKbSupplementStatusUi(record)
    const questionLabel = question.length > 48 ? question.slice(0, 48) + '…' : question
    const statusLabel = record ? (record.documentStatusLabel || '').trim() : ''
    opts.push({
      value,
      messageId: msg.id,
      versionOrder,
      question,
      /** 下拉列表完整文案（含状态） */
      optionLabel: statusLabel ? `${questionLabel}（${statusLabel}）` : questionLabel,
      /** 选中后输入框展示（较短，移动端不挤版） */
      label: questionLabel,
      questionLabel,
      statusIcon: ui.icon,
      statusClass: ui.btnClass || 'kb-supplement--none',
      statusLabel,
      record
    })
  }
  const manualOpts = [
    buildManualKbSupplementOption(),
    ...buildManualKbSupplementHistoryOptions(kbSupplementMap, sessionId)
  ]
  return [...manualOpts, ...opts.reverse()]
}

export function kbSupplementMapKey(messageId, versionOrder, sessionId) {
  const vo = versionOrder != null ? versionOrder : 0
  if (Number(messageId) === KB_SUPPLEMENT_MANUAL_MESSAGE_ID && sessionId != null && sessionId !== '') {
    return `0_${sessionId}_${vo}`
  }
  return `${messageId}_${vo}`
}

export function formatKbKnowledgeLabel(record) {
  if (!record) return ''
  const p = (record.parentKnowledgeName || '').trim()
  const n = (record.knowledgeName || '').trim()
  if (p && n) return `${p} / ${n}`
  return n || p || ''
}

export function htmlToPlainText(html) {
  if (!html) return ''
  const div = document.createElement('div')
  div.innerHTML = html
  return (div.textContent || div.innerText || '').trim()
}
