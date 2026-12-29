import { marked } from 'marked'

/**
 * 判断字符串是否更像「已有 HTML」而非 Markdown 源码。
 * Quill 产出的内容（如 <p>、<h1>）应原样回显，避免二次转换。
 */
export function looksLikeHtml(str) {
  if (!str || typeof str !== 'string') return false
  const s = str.trim()
  if (!s) return false
  return /<\/?(?:p|div|span|br|h[1-6]|ul|ol|li|table|thead|tbody|tr|td|th|pre|code|blockquote|img|a|strong|em|b|i|u|s|hr|section|article|figure|figcaption)(?:\s|>|\/)/i.test(s)
}

/**
 * 粗略判断是否为 Markdown 源码（用于回显/粘贴时转 HTML）。
 */
export function looksLikeMarkdown(str) {
  if (!str || typeof str !== 'string') return false
  const s = str.trim()
  if (!s) return false
  if (looksLikeHtml(s)) return false

  const patterns = [
    /^#{1,6}\s+\S/m,
    /\*\*[^*\n]+\*\*/,
    /__[^_\n]+__/,
    /(^|\n)\s{0,3}([-*+]|\d+\.)\s+\S/,
    /(^|\n)\s{0,3}>\s+\S/,
    /```[\s\S]*?```/,
    /\[[^\]]+\]\([^)\s]+\)/,
    /!\[[^\]]*\]\([^)\s]+\)/,
    /(^|\n)\|.+\|(\s*\n\|?\s*:?-{3,})/m,
    /(^|\n)\s{0,3}(-{3,}|\*{3,}|_{3,})\s*($|\n)/
  ]
  return patterns.some((re) => re.test(s))
}

/**
 * Markdown → HTML（GFM）。失败时原样返回。
 */
export function markdownToHtml(md) {
  if (!md || typeof md !== 'string') return ''
  try {
    const html = marked.parse(md, {
      gfm: true,
      breaks: true,
      headerIds: false,
      mangle: false
    })
    return typeof html === 'string' ? html.trim() : String(md)
  } catch (e) {
    return md
  }
}

/**
 * 规范化编辑器内容：Markdown 源码转 HTML，已有 HTML 保持不变。
 */
export function normalizeEditorContent(content) {
  if (content == null) return ''
  const raw = String(content)
  if (!raw.trim()) return ''
  if (looksLikeMarkdown(raw)) {
    return markdownToHtml(raw)
  }
  return raw
}

/**
 * 剪贴板 HTML 是否只是纯文本的壳（浏览器/系统常会包一层 div/p）。
 */
export function isTrivialHtmlClipboard(html, plain) {
  if (!html || !plain) return !html
  const tmp = typeof document !== 'undefined' ? document.createElement('div') : null
  if (!tmp) return false
  tmp.innerHTML = html
  const text = (tmp.textContent || tmp.innerText || '').replace(/\u00a0/g, ' ').trim()
  return text === String(plain).replace(/\u00a0/g, ' ').trim()
}
