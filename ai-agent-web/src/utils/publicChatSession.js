/**
 * 发布页 /public/chat：登录后仅允许访问发布页与登录页，不进入管理端。
 * 使用 sessionStorage，关标签页即失效；管理端顶栏注销会清除全部标记。
 */
const KEY = 'PUBLIC_CHAT_SESSION_ONLY'
const RETURN_KEY = 'PUBLIC_CHAT_RETURN_PATH'

export function isPublicChatRoutePath (pathOrFull) {
  if (pathOrFull == null || pathOrFull === '') return false
  const s = String(pathOrFull)
  const pathOnly = s.split('?')[0].replace(/\/+$/, '') || '/'
  return pathOnly === '/public/chat'
}

export function rememberPublicChatReturnPath (fullPath) {
  if (!fullPath || !isPublicChatRoutePath(fullPath)) return
  sessionStorage.setItem(RETURN_KEY, String(fullPath))
}

export function getPublicChatReturnPath () {
  const saved = sessionStorage.getItem(RETURN_KEY)
  if (saved && isPublicChatRoutePath(saved)) return saved
  return '/public/chat'
}

export function setPublicChatSessionOnly (on) {
  if (on) {
    sessionStorage.setItem(KEY, '1')
  } else {
    sessionStorage.removeItem(KEY)
    sessionStorage.removeItem(RETURN_KEY)
  }
}

export function isPublicChatSessionOnly () {
  return sessionStorage.getItem(KEY) === '1'
}

/** 进入发布页流程时调用：限制路由并记住带 query 的完整回跳地址 */
export function enterPublicChatFlow (fullPath) {
  setPublicChatSessionOnly(true)
  if (fullPath) rememberPublicChatReturnPath(fullPath)
}
