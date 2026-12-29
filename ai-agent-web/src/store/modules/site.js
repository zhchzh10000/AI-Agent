import { getSiteInfo } from '@/api/system/site'

/**
 * 站点外观（名称、Logo）。
 * 从后端匿名接口加载；本地持久化，刷新时先按上次值渲染，再以接口结果校正。
 */
const state = {
  name: '',
  logo: '',
  loaded: false
}

const mutations = {
  SET_SITE: (state, { name, logo }) => {
    state.name = name || ''
    state.logo = logo || ''
    state.loaded = true
  }
}

const actions = {
  // 拉取站点外观；失败时保留本地缓存与默认值，不阻断页面
  fetchSiteInfo({ commit }) {
    return getSiteInfo({ headers: { skipErrorHandler: true } }).then(res => {
      const data = (res && res.data) || {}
      commit('SET_SITE', { name: data.name, logo: data.logo })
      return data
    }).catch(() => null)
  },
  // 保存成功后同步到内存（持久化由 vuex-persistedstate 处理）
  applySiteInfo({ commit }, payload) {
    commit('SET_SITE', { name: payload && payload.name, logo: payload && payload.logo })
  }
}

export default {
  namespaced: true,
  state,
  mutations,
  actions
}
