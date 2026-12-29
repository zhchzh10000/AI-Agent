/**
 * 技能图标地址：与列表卡片、详情一致。
 * 后端可能返回相对路径（如 /data/upload/… 或历史 /profile/upload/…），需拼接 API 基础路径。
 */
import { resolveResourceUrl } from './resourceUrl'

export function resolveSkillIconUrl(raw) {
  return resolveResourceUrl(raw)
}
