import Vue from 'vue'
import Vuex from 'vuex'
import createPersistedState from 'vuex-persistedstate'
import app from './modules/app'
import dict from './modules/dict'
import user from './modules/user'
import tagsView from './modules/tagsView'
import permission from './modules/permission'
import settings from './modules/settings'
import site from './modules/site'
import getters from './getters'
import knowledgeBaseManagement from './modules/knowledgeBaseManagement'

Vue.use(Vuex)

const store = new Vuex.Store({
  modules: {
    app,
    dict,
    user,
    tagsView,
    permission,
    settings,
    site,
    knowledgeBaseManagement,
  },
  getters,
  plugins: [createPersistedState({
    key: 'storage',
    // 不持久化 permission：动态路由只在内存中，刷新后需重新 getRouters + addRoutes
    // 若持久化 sidebarRouters，刷新后不会走 GenerateRoutes，router 里没有动态路由会白屏
    paths: ['user', 'app', 'dict', 'tagsView', 'settings', 'site', 'knowledgeBaseManagement']
  })]
})

export default store
