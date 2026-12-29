/**
 * Mermaid 预加载：在进入聊天页前提前加载，避免首次渲染时阻塞
 * 使用与 Vditor 相同的 CDN 和 id，确保 Vditor 复用已加载的脚本
 */
const VDITOR_MERMAID_URL = 'https://unpkg.com/vditor@3.11.2/dist/js/mermaid/mermaid.min.js?v=11.6.0'
const VDITOR_MERMAID_SCRIPT_ID = 'vditorMermaidScript'

let preloadStarted = false

export function preloadMermaid () {
  if (typeof window === 'undefined') return
  if (document.getElementById(VDITOR_MERMAID_SCRIPT_ID)) return
  if (preloadStarted) return
  preloadStarted = true
  const script = document.createElement('script')
  script.id = VDITOR_MERMAID_SCRIPT_ID
  script.src = VDITOR_MERMAID_URL
  script.async = true
  document.head.appendChild(script)
}
