/**
 * 知识库文档阅读页 URL 构建 + 打开工具。
 * 使用绝对 URL，避免在 /public/chat 等路径下 router 返回的相对 href 被解析成 /public/editor。
 * @param {object} opts 可选的定位/高亮信息：
 *   - pageNumber: 目标页码（>0 生效），用于渲染后定位到该页（PDF）
 *   - quote: 引用原文，阅读页据此在文档内高亮并滚动定位（PDF/DOCX）
 */

/** 解析出 /editor 的绝对地址（供新标签 / 内联面板复用） */
export function buildEditorUrl (router, docId, opts = {}) {
  const id = docId != null ? String(docId).trim() : ''
  if (!id) return ''
  const pageNumber = opts.pageNumber && Number(opts.pageNumber) > 0 ? Number(opts.pageNumber) : 1
  const query = { id, pageNumber: String(pageNumber) }
  if (opts.quote && String(opts.quote).trim()) {
    // 引用原文截断：避免长文本进 URL 顶到服务端请求头上限，500 字符已足以在原文中唯一命中
    query.quote = String(opts.quote).trim().slice(0, 500)
  }
  const resolved = router.resolve({
    path: '/editor',
    query
  })
  let href = resolved.href || ''
  if (!href) return ''
  if (!/^https?:\/\//i.test(href)) {
    if (!href.startsWith('/')) {
      href = '/' + href.replace(/^\/+/, '')
    }
    href = window.location.origin + href
  }
  return href
}

/** 新标签打开文档阅读页 */
export function openEditorInNewTab (router, docId, opts = {}) {
  const href = buildEditorUrl(router, docId, opts)
  if (!href) return false
  window.open(href, '_blank')
  return true
}
