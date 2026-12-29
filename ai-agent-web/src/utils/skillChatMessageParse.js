/** 用户上传附件后缀（已有） */
export const SKILL_CHAT_ATTACHMENTS_MARKER = /\n<<<skill-chat-attachments>>>\n([\s\S]*)$/

/** SimpleClaw 产出文件后缀（助手消息） */
export const SKILL_CHAT_ARTIFACTS_MARKER = /\n<<<skill-chat-artifacts>>>\n([\s\S]*)$/

function inferAttachmentTypeFromName(name) {
  const ext = String(name || '')
    .split('.')
    .pop()
    .toLowerCase()
  if (['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg'].includes(ext)) return 'image'
  return 'file'
}

export function normalizeSkillArtifactEntries(rawList) {
  if (!Array.isArray(rawList)) return []
  return rawList
    .map((x) => {
      if (!x || typeof x !== 'object') return null
      const name = String(x.name || '').trim()
      const n = name || '文件'
      const action = String(x.action || '').trim()
      let statusText = ''
      if (action === 'created') statusText = '新建'
      else if (action === 'overwritten') statusText = '已覆盖'
      else if (action === 'edited') statusText = '已编辑'
      return {
        name: n,
        type: x.type === 'image' ? 'image' : inferAttachmentTypeFromName(n),
        accessUrl: String(x.accessUrl || '').trim(),
        action: action || undefined,
        tool: x.tool != null ? String(x.tool) : undefined,
        statusText: statusText || undefined
      }
    })
    .filter(Boolean)
}

export function parseSkillChatUserMessageContent(full) {
  let base = String(full || '')
  let fromJson = []
  const mh = SKILL_CHAT_ATTACHMENTS_MARKER.exec(base)
  if (mh) {
    base = base.slice(0, mh.index)
    try {
      const parsed = JSON.parse(mh[1])
      if (Array.isArray(parsed)) {
        fromJson = parsed
          .map((x) => {
            if (!x || typeof x !== 'object') return null
            const name = String(x.name || '').trim()
            const n = name || '附件'
            return {
              name: n,
              type: x.type === 'image' ? 'image' : inferAttachmentTypeFromName(n),
              accessUrl: String(x.accessUrl || '').trim()
            }
          })
          .filter(Boolean)
      }
    } catch (_) {
      fromJson = []
    }
  }
  return { content: base.trimEnd(), attachments: fromJson }
}

export function parseSkillChatAssistantMessageContent(full) {
  let base = String(full || '')
  let artifacts = []
  const mh = SKILL_CHAT_ARTIFACTS_MARKER.exec(base)
  if (mh) {
    base = base.slice(0, mh.index)
    try {
      const parsed = JSON.parse(mh[1])
      artifacts = normalizeSkillArtifactEntries(parsed)
    } catch (_) {
      artifacts = []
    }
  }
  return { content: base.trimEnd(), attachments: artifacts }
}

/**
 * 将 /profile/… 或相对路径拼成浏览器可打开的完整 URL。
 */
export function resolveSkillWorkspaceFileHref(pathOrUrl) {
  const raw = pathOrUrl != null ? String(pathOrUrl).trim() : ''
  if (!raw) return ''
  if (/^https?:\/\//i.test(raw)) return raw
  let path = String(raw).replace(/\/{2,}/g, '/')
  if (!path.startsWith('/')) path = '/' + path
  const apiBase = (process.env.VUE_APP_BASE_API || '').replace(/\/+$/, '')
  if (apiBase && path.startsWith(apiBase)) {
    path = path.slice(apiBase.length) || '/'
    if (!path.startsWith('/')) path = '/' + path
  }
  if (typeof window === 'undefined' || !window.location || !window.location.origin) {
    return `${apiBase}${path}`
  }
  const origin = String(window.location.origin).replace(/\/+$/, '')
  return `${origin}${apiBase}${path}`
}
