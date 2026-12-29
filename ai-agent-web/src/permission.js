import router, { constantRoutes } from './router'
import store from './store'
import { Message } from 'element-ui'
import NProgress from 'nprogress'
import 'nprogress/nprogress.css'
import { getToken } from '@/utils/auth'
import { isPathMatch } from '@/utils/validate'
import { preloadMermaid } from '@/utils/mermaidPreload'
import {
  enterPublicChatFlow,
  getPublicChatReturnPath,
  isPublicChatSessionOnly
} from '@/utils/publicChatSession'

NProgress.configure({ showSpinner: false })

const whiteList = ['/login', '/register', '/editor']

/** 去掉末尾 /，便于与白名单、发布页会话限制一致匹配（如 /editor/ 视为 /editor） */
function normalizeRoutePath (path) {
  if (path == null || path === '') return '/'
  const p = String(path).replace(/\/+$/, '')
  return p === '' ? '/' : p
}

const isWhiteList = (path) => {
  const np = normalizeRoutePath(path)
  return whiteList.some(pattern => isPathMatch(pattern, np))
}

/** 智能体发布页：免登录可直接访问（与路由 meta.noAuth 一致），避免先被踢到登录再因异常落到首页 */
function isPublicChatPath (path) {
  return normalizeRoutePath(path) === '/public/chat'
}

/** 技能发布详情页：免登录 */
function isPublicSkillDetailPath (path) {
  return /^\/publish\/skill\/[^/]+\/detail$/.test(normalizeRoutePath(path))
}

/** 智能体发布详情页：免登录 */
function isPublicAgentDetailPath (path) {
  return /^\/publish\/agent\/[^/]+\/detail$/.test(normalizeRoutePath(path))
}

/** 技能发布使用页：免登录可打开页面（对话需登录，与 /public/chat 一致） */
function isPublicSkillUsePath (path) {
  return /^\/publish\/skill\/[^/]+$/.test(normalizeRoutePath(path))
}

/** 发布页会话下允许访问的路由（发布页、登录、文档阅读等，路径已 normalize） */
function isAllowedPathWhenPublicSessionOnly (path) {
  const p = normalizeRoutePath(path)
  return (
    p === '/public/chat' ||
    p === '/login' ||
    p === '/register' ||
    p === '/editor' ||
    p === '/401' ||
    p === '/404' ||
    p === '/workArtifactPreview' ||
    p === '/skill-market' ||
    p.startsWith('/skill-market/')
  )
}

router.beforeEach((to, from, next) => {
  NProgress.start()
  // 进入聊天页时预加载 Mermaid，减少首次渲染阻塞
  if (to.path === '/agentChat' || to.path === '/public/chat') {
    preloadMermaid()
  }
  if (isPublicChatPath(to.path)) {
    enterPublicChatFlow(to.fullPath)
  }
  if (getToken()) {
    to.meta.title && store.dispatch('settings/setTitle', to.meta.title)
    /* 发布页会话：仅允许 /public/chat（及登录页），禁止进管理端 */
    if (isPublicChatSessionOnly()) {
      if (!isAllowedPathWhenPublicSessionOnly(to.path)) {
        next({ path: getPublicChatReturnPath(), replace: true })
        NProgress.done()
        return
      }
    }
    /* has token*/
    if (to.path === '/login') {
      next({ path: isPublicChatSessionOnly() ? getPublicChatReturnPath() : '/knowledgeBaseManagement' })
      NProgress.done()
    } else if (isWhiteList(to.path)) {
      next()
    } else {
      // 静态路由列表（constantRoutes中的路由）
      const staticPaths = ['/', '/knowledgeBaseManagement', '/agentManagement', '/agentChat', '/workArtifactPreview', '/workbenchSkills', '/skillCenter', '/partner', '/user/profile']
      const isStaticPath = staticPaths.some(p => to.path.startsWith(p) && p !== '/')
      
      // 如果 roles 为空，需要先获取用户信息
      if (store.getters.roles.length === 0) {
        // 判断当前用户是否已拉取完user_info信息（勿用 isRelogin.show，会与 request 里 401 弹窗互斥标志冲突导致重复弹框）
        store.dispatch('GetInfo').then(() => {
          store.dispatch('permission/GenerateRoutes').then(accessRoutes => {
            // 根据roles权限生成可访问的路由表
            router.addRoutes(accessRoutes) // 动态添加可访问路由表
            // 404 通配符路由必须最后添加，确保其他路由都能正确匹配
            // router.addRoutes([{ path: '*', redirect: '/404', hidden: true }])
            // constantRoutes 中的静态路由，直接跳转
            if (to.path === '/' || (isPublicChatSessionOnly() && !isAllowedPathWhenPublicSessionOnly(to.path))) {
              next({
                path: isPublicChatSessionOnly() ? getPublicChatReturnPath() : '/knowledgeBaseManagement',
                replace: true
              })
            } else if (staticPaths.some(p => to.path.startsWith(p) && p !== '/')) {
              // 静态路由直接放行
              next({ ...to, replace: true })
            } else {
              // 其他路由使用 to.fullPath 重新解析
              next({ path: to.fullPath, replace: true })
            }
          })
        }).catch(err => {
            const preserve = isPublicChatSessionOnly()
            const loginRedirect = preserve
              ? getPublicChatReturnPath()
              : (to.fullPath && to.fullPath !== '/' ? to.fullPath : undefined)
            store.dispatch('FedLogOut', { preservePublicChatSession: preserve }).then(() => {
              Message.error(err || '登录状态已失效，请重新登录')
              next({
                path: '/login',
                query: loginRedirect ? { redirect: loginRedirect } : {},
                replace: true
              })
            })
          })
      } else {
        // roles 已有值，但需要检查是否已生成路由
        if (store.getters.sidebarRouters.length === 0) {
          // 侧边栏路由为空，需要生成路由
          store.dispatch('permission/GenerateRoutes').then(accessRoutes => {
            router.addRoutes(accessRoutes)
            next({ ...to, replace: true })
          }).catch(() => {
            // 如果获取路由失败，至少显示静态路由
            const visibleConstantRoutes = constantRoutes.filter(route => !route.hidden)
            store.commit('permission/SET_SIDEBAR_ROUTERS', visibleConstantRoutes)
            next()
          })
        } else {
          // 确保侧边栏在纯左侧模式下显示
          const navType = store.state.settings.navType
          if (navType === 1) {
            store.dispatch('app/toggleSideBarHide', false)
          }
          next()
        }
      }
    }
  } else {
    // 没有token
    if (
      isWhiteList(to.path) ||
      isPublicChatPath(to.path) ||
      isPublicSkillDetailPath(to.path) ||
      isPublicSkillUsePath(to.path) ||
      isPublicAgentDetailPath(to.path)
    ) {
      // 在免登录白名单或发布页，直接进入
      next()
    } else {
      next(`/login?redirect=${encodeURIComponent(to.fullPath)}`) // 否则全部重定向到登录页
      NProgress.done()
    }
  }
})

router.afterEach(() => {
  NProgress.done()
})
