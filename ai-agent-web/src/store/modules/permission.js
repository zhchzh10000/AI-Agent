import auth from '@/plugins/auth'
import router, { constantRoutes, dynamicRoutes } from '@/router'
import { getRouters } from '@/api/menu'
import Layout from '@/layout/index'
import ParentView from '@/components/ParentView'
import InnerLink from '@/layout/components/InnerLink'

const permission = {
  state: {
    routes: [],
    addRoutes: [],
    defaultRoutes: [],
    topbarRouters: [],
    sidebarRouters: [],
    auditMenuTitle: '' // 审核菜单标题：管理员/部门经理「审核记录」，普通用户「我的审核记录」
  },
  mutations: {
    SET_AUDIT_MENU_TITLE: (state, title) => {
      state.auditMenuTitle = title || ''
    },
    SET_ROUTES: (state, routes) => {
      state.addRoutes = routes
      state.routes = constantRoutes.concat(routes)
    },
    SET_DEFAULT_ROUTES: (state, routes) => {
      state.defaultRoutes = constantRoutes.concat(routes)
    },
    SET_TOPBAR_ROUTES: (state, routes) => {
      state.topbarRouters = routes
    },
    SET_SIDEBAR_ROUTERS: (state, routes) => {
      state.sidebarRouters = routes
    },
  },
  actions: {
    // 生成路由
    GenerateRoutes({ commit }) {
      return new Promise((resolve, reject) => {
        // 向后端请求路由数据
        getRouters().then(res => {
          console.log('getRouters 返回数据:', res)
          console.log('res.data:', res.data)
          
          // 检查返回数据格式
          if (!res || !res.data) {
            console.warn('getRouters 返回数据为空，使用默认路由')
            // 如果没有返回数据，至少设置 constantRoutes 中非 hidden 的路由
            const visibleConstantRoutes = constantRoutes.filter(route => !route.hidden)
            commit('SET_SIDEBAR_ROUTERS', visibleConstantRoutes)
            commit('SET_DEFAULT_ROUTES', [])
            commit('SET_TOPBAR_ROUTES', [])
            resolve([])
            return
          }
          
          const sdata = JSON.parse(JSON.stringify(res.data))
          const rdata = JSON.parse(JSON.stringify(res.data))
          console.log('处理后的 sdata:', sdata)
          
          const sidebarRoutes = filterAsyncRouter(sdata)
          const rewriteRoutes = filterAsyncRouter(rdata, false, true)
          const asyncRoutes = filterDynamicRoutes(dynamicRoutes)
          
          console.log('sidebarRoutes:', sidebarRoutes)
          console.log('constantRoutes:', constantRoutes)
          
          router.addRoutes(asyncRoutes)
          commit('SET_ROUTES', rewriteRoutes)
          
          // 合并 constantRoutes 和 sidebarRoutes，过滤掉 hidden 的路由
          const allSidebarRoutes = constantRoutes.concat(sidebarRoutes).filter(route => !route.hidden)
          console.log('最终设置的 sidebarRouters:', allSidebarRoutes)
          
          commit('SET_SIDEBAR_ROUTERS', allSidebarRoutes)
          commit('SET_DEFAULT_ROUTES', sidebarRoutes)
          commit('SET_TOPBAR_ROUTES', sidebarRoutes)
          resolve(rewriteRoutes)
        }).catch(error => {
          console.error('获取路由失败:', error)
          // 如果获取路由失败，至少设置 constantRoutes 中非 hidden 的路由
          const visibleConstantRoutes = constantRoutes.filter(route => !route.hidden)
          commit('SET_SIDEBAR_ROUTERS', visibleConstantRoutes)
          reject(error)
        })
      })
    }
  }
}

// 遍历后台传来的路由字符串，转换为组件对象
function filterAsyncRouter(asyncRouterMap, lastRouter = false, type = false) {
  return asyncRouterMap.filter(route => {
    if (type && route.children) {
      route.children = filterChildren(route.children)
    }
    if (route.component) {
      // Layout ParentView 组件特殊处理
      if (route.component === 'Layout') {
        route.component = Layout
      } else if (route.component === 'ParentView') {
        route.component = ParentView
      } else if (route.component === 'InnerLink') {
        route.component = InnerLink
      } else {
        route.component = loadView(route.component)
      }
    }
    if (route.children != null && route.children && route.children.length) {
      route.children = filterAsyncRouter(route.children, route, type)
    } else {
      delete route['children']
      delete route['redirect']
    }
    return true
  })
}

function filterChildren(childrenMap, lastRouter = false) {
  var children = []
  childrenMap.forEach(el => {
    el.path = lastRouter ? lastRouter.path + '/' + el.path : el.path
    if (el.children && el.children.length && el.component === 'ParentView') {
      children = children.concat(filterChildren(el.children, el))
    } else {
      children.push(el)
    }
  })
  return children
}

// 动态路由遍历，验证是否具备权限
export function filterDynamicRoutes(routes) {
  const res = []
  routes.forEach(route => {
    if (route.permissions) {
      if (auth.hasPermiOr(route.permissions)) {
        res.push(route)
      }
    } else if (route.roles) {
      if (auth.hasRoleOr(route.roles)) {
        res.push(route)
      }
    }
  })
  return res
}

export const loadView = (view) => {
  // 统一使用 require 方式，确保在所有浏览器中都能正常工作
  // 动态 import 在 Chrome 中可能存在路径解析问题
  return (resolve) => require([`@/views/${view}`], resolve)
}

export default {
  namespaced: true,
  ...permission
}
