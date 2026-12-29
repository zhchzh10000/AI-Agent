/** 附件预览字段归一化（智能体 / 技能聊天通用） */
export function normalizeAttachmentForPreview (att) {
  if (!att) return att
  const filePath = att.filePath || att.file_path || ''
  const parseStatus = att.parseStatus || att.status
  return {
    ...att,
    id: att.id ?? att.attachmentId ?? att.tempId,
    attachmentId: att.attachmentId ?? att.id,
    fileName: att.fileName || att.name,
    fileType: att.fileType || att.type,
    parseStatus,
    // skipped = 原图直传，终态与 success 一致，避免输入区显示「解析中」
    status: parseStatus === 'skipped' ? 'success' : (att.status || parseStatus),
    parseProgress: att.parseProgress,
    accessUrl: att.accessUrl || filePath
  }
}

/** 附件是否处于上传字节流阶段 */
export function isAttachmentUploading (att) {
  return !!(att && att.status === 'uploading')
}

/** 上传完成后的解析阶段（含 pending / processing） */
export function isAttachmentParsing (att) {
  if (!att || att.status === 'uploading') return false
  if (att.status === 'parsing') return true
  const ps = att.parseStatus
  return ps === 'pending' || ps === 'processing'
}

/** 是否为原图直传（多模态模型跳过 OCR） */
export function isAttachmentSkipped (att) {
  return !!(att && att.parseStatus === 'skipped')
}

/** 上传进度到 100% 后进入解析态 */
export function applyAttachmentUploadComplete (att) {
  if (!att) return att
  const terminal = att.parseStatus === 'success' || att.parseStatus === 'failed' || att.parseStatus === 'skipped'
  return {
    ...att,
    uploadProgress: 100,
    status: att.parseStatus === 'skipped' ? 'success' : 'parsing',
    parseStatus: terminal ? att.parseStatus : 'processing'
  }
}
/** 轮询解析状态：首次立即请求，默认 600ms 间隔 */
export const ATTACHMENT_POLL_INTERVAL_MS = 600
export const ATTACHMENT_POLL_MAX_ATTEMPTS = 150

/** 将 getAttachment 响应合并为输入区附件项 */
export function mapPolledAttachment (attachment) {
  if (!attachment) return null
  return {
    id: attachment.id,
    attachmentId: attachment.id,
    fileName: attachment.fileName,
    fileType: attachment.fileType,
    fileSize: attachment.fileSize,
    parseStatus: attachment.parseStatus,
    parseError: attachment.parseError,
    parseProgress: attachment.parseProgress,
    contentText: attachment.contentText,
    filePath: attachment.filePath,
    status: attachment.parseStatus === 'success' || attachment.parseStatus === 'skipped'
      ? 'success'
      : (attachment.parseStatus === 'failed' ? 'failed' : 'parsing'),
    uploadProgress: 100
  }
}

/**
 * 轮询附件解析状态直至 success / failed / 超时。
 * @returns {function} stop — 取消后续轮询
 */
export function startAttachmentParsePoll ({
  attachmentId,
  getAttachment,
  onUpdate,
  onSuccess,
  onFailed,
  onTimeout,
  intervalMs = ATTACHMENT_POLL_INTERVAL_MS,
  maxAttempts = ATTACHMENT_POLL_MAX_ATTEMPTS
}) {
  let attempts = 0
  let stopped = false
  let timerId = null

  const schedule = () => {
    if (stopped) return
    timerId = setTimeout(poll, intervalMs)
  }

  const poll = async () => {
    if (stopped) return
    if (attempts >= maxAttempts) {
      onTimeout && onTimeout()
      return
    }
    attempts += 1
    try {
      const res = await getAttachment(attachmentId)
      if (stopped || !res || res.code !== 200) {
        schedule()
        return
      }
      const mapped = mapPolledAttachment(res.data)
      if (mapped && onUpdate) onUpdate(mapped)
      const status = res.data && res.data.parseStatus
      if (status === 'processing' || status === 'pending') {
        schedule()
      } else if (status === 'failed') {
        onFailed && onFailed(mapped)
      } else if (status === 'success' || status === 'skipped') {
        onSuccess && onSuccess(mapped)
      }
    } catch (_) {
      schedule()
    }
  }

  poll()

  return () => {
    stopped = true
    if (timerId != null) clearTimeout(timerId)
  }
}

export function formatAttachmentParseStatus (att) {
  if (!att) return ''
  if (isAttachmentUploading(att)) return '上传中'
  if (isAttachmentParsing(att)) {
    const p = att.parseProgress
    if (p != null && p > 0 && p < 100) return `解析中 ${p}%`
    return '解析中'
  }
  if (att.parseStatus === 'failed' || att.status === 'failed') return '解析失败'
  if (att.parseStatus === 'skipped') return ''
  if (att.parseStatus === 'success') return ''
  return ''
}

/** 发送时快照可发送附件：OCR 成功且有正文，或多模态原图直传（skipped） */
export function snapshotSentAttachments (attachments) {
  return (attachments || [])
    .filter(a => {
      if (!a || !(a.attachmentId || a.id)) return false
      if (a.parseStatus === 'skipped') return true
      if (a.parseStatus !== 'success') return false
      return String(a.contentText || '').trim().length > 0
    })
    .map(a => normalizeAttachmentForPreview(a))
}

/** 解析成功但未提取到可用正文（模型侧会丢弃）；skipped 原图直传不受影响 */
export function hasAttachmentWithoutExtractedText (attachments) {
  return (attachments || []).some(a =>
    a && a.parseStatus === 'success' && (a.attachmentId || a.id)
    && !String(a.contentText || '').trim()
  )
}

/** 附件是否解析失败 */
export function isAttachmentFailed (att) {
  return !!(att && (att.parseStatus === 'failed' || att.status === 'failed'))
}

/**
 * 输入区存在未就绪附件时阻止发送：上传中 / 解析中 / 解析失败 / 成功但无正文。
 * 有附件时须全部就绪（解析成功且提取到正文）才允许发送。
 */
export function hasUnreadyAttachments (attachments) {
  const list = attachments || []
  if (!list.length) return false
  return list.some(a => {
    if (!a) return false
    if (isAttachmentUploading(a) || isAttachmentParsing(a)) return true
    if (isAttachmentFailed(a)) return true
    if (hasAttachmentWithoutExtractedText([a])) return true
    // 已上传字节但尚未创建附件记录
    if (!a.attachmentId && !a.id && a.tempId) return true
    return false
  })
}

/** 阻止发送时的提示文案 */
export function getAttachmentSendBlockMessage (attachments) {
  const list = attachments || []
  if (!list.length || !hasUnreadyAttachments(list)) return ''
  if (list.some(a => isAttachmentUploading(a) || isAttachmentParsing(a))) {
    return '附件正在解析中，请稍候再发送消息'
  }
  if (hasAttachmentWithoutExtractedText(list)) {
    return '附件未提取到可用文字，请重新上传或换清晰文件后再发送'
  }
  if (list.some(isAttachmentFailed)) {
    return '附件解析失败，请删除失败附件或重新上传后再发送'
  }
  return '请等待附件处理完成后再发送'
}

export function resolveChatAttachmentHref (pathOrUrl) {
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

/** 将已绑定 messageId 的会话附件合并到用户消息 */
export function mergeMessageAttachments (messages, sessionAttachments) {
  if (!messages || !messages.length || !sessionAttachments || !sessionAttachments.length) {
    return messages
  }
  const byMessageId = {}
  for (const raw of sessionAttachments) {
    const att = normalizeAttachmentForPreview(raw)
    const mid = raw.messageId ?? raw.message_id
    if (mid == null) continue
    const key = String(mid)
    if (!byMessageId[key]) byMessageId[key] = []
    byMessageId[key].push(att)
  }
  return messages.map(m => {
    if (m.role !== 'user' || m.id == null) return m
    const bound = byMessageId[String(m.id)]
    if (!bound || !bound.length) return m
    return { ...m, attachments: bound }
  })
}

/** 会话附件：未绑定消息的留在输入区，已绑定的用于消息展示 */
export function splitSessionAttachments (list) {
  const all = (list || []).map(normalizeAttachmentForPreview)
  const pending = all.filter(a => a.messageId == null && a.message_id == null)
  const bound = all.filter(a => a.messageId != null || a.message_id != null)
  return { pending, bound }
}

/** 字数格式化：<1万显示「N 字」，≥1万显示「X.X 万字」。供附件处理摘要角标复用。 */
export function formatChars (n) {
  n = Number(n) || 0
  if (n < 10000) return n + ' 字'
  return (n / 10000).toFixed(1) + ' 万字'
}
