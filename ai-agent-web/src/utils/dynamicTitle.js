import store from '@/store'
import defaultSettings from '@/settings'

/**
 * 动态修改标题
 */
export function useDynamicTitle() {
  // 站点名称可在「系统管理 → 站点外观」修改；未配置时回退编译期默认名称
  const siteName = (store.state.site && store.state.site.name) || defaultSettings.title
  if (store.state.settings.dynamicTitle && store.state.settings.title) {
    document.title = store.state.settings.title + ' - ' + siteName
  } else {
    document.title = siteName
  }
}