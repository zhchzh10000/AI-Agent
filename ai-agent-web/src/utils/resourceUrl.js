/**
 * 后端资源路径 → 浏览器可访问地址。
 * 后端可能返回相对路径（如 /profile/upload/…、/data/upload/…），需拼接 API 基础路径；
 * http(s)/data/blob 等完整地址原样返回。
 */
export function resolveResourceUrl(raw) {
  const u = (raw == null ? '' : String(raw)).trim()
  if (!u) return ''
  if (/^(https?:|data:|blob:)/i.test(u)) return u
  const base = (process.env.VUE_APP_BASE_API || '').replace(/\/$/, '')
  const path = u.startsWith('/') ? u : '/' + u
  return base ? base + path : path
}
