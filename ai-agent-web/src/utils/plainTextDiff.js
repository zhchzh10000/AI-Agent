import diff_match_patch from 'diff-match-patch'

const DIFF_DELETE = -1
const DIFF_INSERT = 1
const DIFF_EQUAL = 0

/** 防止 innerHTML / diff 主线程卡死或栈溢出 */
const MAX_HTML_PARSE_LEN = 400000
const MAX_PLAIN_DIFF_CHARS = 80000

export function truncatePlainForDiff(s, max = MAX_PLAIN_DIFF_CHARS) {
  const str = s || ''
  if (str.length <= max) return str
  return str.slice(0, max) + '\n\n…（已截断，仅对比前 ' + max + ' 字）'
}

/**
 * 整页预览 HTML（如 pdf2htmlEX）head 里常有巨量 &lt;style&gt;（含 base64），不应参与「正文」对比。
 * 仅用于预览 URL 拉取后的文本 diff，勿用于需保留内联样式的富文本编辑器内容。
 */
export function stripPreviewPageHtmlForTextDiff(html) {
  const raw = html == null ? '' : String(html)
  if (!raw) return ''
  let s = raw.length > MAX_HTML_PARSE_LEN ? raw.slice(0, MAX_HTML_PARSE_LEN) : raw
  s = s.replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, '\n')
  s = s.replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, '\n')
  s = s.replace(/<noscript\b[^>]*>[\s\S]*?<\/noscript>/gi, '\n')
  return s
}

/** 将富文本 HTML 转为用于对比的纯文本（段落间保留换行） */
export function htmlToPlainForDiff(html) {
  const raw = html == null ? '' : typeof html === 'string' ? html : String(html)
  if (!raw) return ''
  const h = raw.length > MAX_HTML_PARSE_LEN ? raw.slice(0, MAX_HTML_PARSE_LEN) : raw
  if (typeof document === 'undefined') {
    return h
      .replace(/<\/p>/gi, '\n')
      .replace(/<br\s*\/?>/gi, '\n')
      .replace(/<[^>]+>/g, '')
      .replace(/\r\n/g, '\n')
      .replace(/\n{3,}/g, '\n\n')
      .trim()
  }
  try {
    const div = document.createElement('div')
    div.innerHTML = h
    let t = div.innerText || div.textContent || ''
    t = t.replace(/\r\n/g, '\n').replace(/\n{3,}/g, '\n\n')
    return t.trim()
  } catch (e) {
    return h.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim()
  }
}

function escapeHtml(s) {
  if (s == null) return ''
  return String(s)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

/**
 * 左右分栏差异 HTML：左栏标删除，右栏标新增（基于纯文本 diff）
 * @returns {{ leftHtml: string, rightHtml: string }}
 */
export function buildSideBySidePlainDiff(leftPlain, rightPlain) {
  const leftStr = truncatePlainForDiff(leftPlain || '')
  const rightStr = truncatePlainForDiff(rightPlain || '')
  const dmp = new diff_match_patch()
  dmp.Diff_Timeout = 2
  const diffs = dmp.diff_main(leftStr, rightStr)
  dmp.diff_cleanupSemantic(diffs)

  let left = ''
  let right = ''
  for (let i = 0; i < diffs.length; i++) {
    const op = diffs[i][0]
    const text = diffs[i][1]
    const esc = escapeHtml(text).replace(/\n/g, '<br/>')
    if (op === DIFF_EQUAL) {
      left += esc
      right += esc
    } else if (op === DIFF_DELETE) {
      left += `<span class="diff-text-del">${esc}</span>`
    } else if (op === DIFF_INSERT) {
      right += `<span class="diff-text-ins">${esc}</span>`
    }
  }
  const empty = '<span class="diff-text-muted">（无内容）</span>'
  return {
    leftHtml: left || empty,
    rightHtml: right || empty
  }
}
