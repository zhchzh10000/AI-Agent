import axios from 'axios'
import { Notification, Message, Loading } from 'element-ui'
import store from '@/store'
import router from '@/router'
import { getToken } from '@/utils/auth'
import {
  enterPublicChatFlow,
  getPublicChatReturnPath,
  isPublicChatRoutePath,
  isPublicChatSessionOnly,
  rememberPublicChatReturnPath
} from '@/utils/publicChatSession'
import errorCode from '@/utils/errorCode'
import { tansParams, blobValidate } from "@/utils/ruoyi"
import cache from '@/plugins/cache'
import { saveAs } from 'file-saver'

let downloadLoadingInstance
/** 是否已开始会话过期跳转（避免并发 401 重复整页转向） */
export let isRelogin = { show: false }

/** 业务 code 401 或 HTTP 401：清前端态并跳转登录（发布页带回跳，不进平台首页） */
function redirectToLoginOnUnauthorized () {
  if (isRelogin.show || typeof window === 'undefined') return
  let preservePublicChat = isPublicChatSessionOnly()
  try {
    const route = router.currentRoute
    const path = route && route.path
    if (path === '/login' || (typeof path === 'string' && path.startsWith('/login'))) {
      return
    }
    const full = (route && route.fullPath)
      ? route.fullPath
      : (typeof window !== 'undefined' ? (window.location.pathname + window.location.search) : '')
    if (isPublicChatRoutePath(full)) {
      rememberPublicChatReturnPath(full)
      enterPublicChatFlow(full)
      preservePublicChat = true
    }
  } catch (e) { /* ignore */ }
  const target = loginUrlWithCurrentRedirect()
  isRelogin.show = true
  store.dispatch('FedLogOut', { preservePublicChatSession: preservePublicChat }).then(() => {
    window.location.href = target
  }).catch(() => {
    window.location.href = target
  })
}

/** 会话过期跳转登录；发布页流程固定回跳到 /public/chat（含 query） */
function loginUrlWithCurrentRedirect () {
  try {
    const route = router.currentRoute
    const full = (route && route.fullPath)
      ? route.fullPath
      : (typeof window !== 'undefined' ? (window.location.pathname + window.location.search) : '/')
    if (!full || full === '/login' || full.startsWith('/login?')) {
      return '/login'
    }
    if (isPublicChatRoutePath(full)) {
      rememberPublicChatReturnPath(full)
      return '/login?redirect=' + encodeURIComponent(full)
    }
    if (isPublicChatSessionOnly()) {
      return '/login?redirect=' + encodeURIComponent(getPublicChatReturnPath())
    }
    return '/login?redirect=' + encodeURIComponent(full)
  } catch (e) {
    return '/login'
  }
}

// 注意：不要在这里设置默认的 Content-Type，因为 FormData 需要浏览器自动设置
// axios.defaults.headers['Content-Type'] = 'application/json;charset=utf-8'
// 创建axios实例
const service = axios.create({
  // axios中请求配置有baseURL选项，表示请求URL公共部分
  baseURL: process.env.VUE_APP_BASE_API,
  // 超时（流式响应使用更长的超时时间）
  timeout: 300000 // 5分钟，流式响应可能需要更长时间
})

// request拦截器
service.interceptors.request.use(config => {
  // 确保 headers 对象已初始化（不要覆盖已有的 headers）
  if (!config.headers) {
    config.headers = {}
  }
  
  // 是否需要设置 token（默认需要，除非明确设置为 false）
  const isToken = config.headers.isToken === false
  // 是否需要防止数据重复提交
  const isRepeatSubmit = config.headers.repeatSubmit === false
  // 业务层自行展示错误（避免与组件内 Message 重复弹窗）
  config.skipErrorHandler = config.headers.skipErrorHandler === true
  
  // 设置 token（优先设置，确保不会被后续操作删除）
  if (getToken() && !isToken) {
    // 如果已经有 Authorization，保留它；否则设置新的
    if (!config.headers['Authorization']) {
      config.headers['Authorization'] = 'Bearer ' + getToken()
    }
  }
  
  // 是否是 FormData（文件上传）
  const isFormData = config.data instanceof FormData
  
  // 如果是 FormData，删除默认的 Content-Type，让浏览器自动设置（包括 boundary）
  // 但确保 Authorization 不被删除
  if (isFormData) {
    // 先保存 Authorization
    const authHeader = config.headers['Authorization']
    delete config.headers['Content-Type']
    // 恢复 Authorization（防止被删除）
    if (authHeader) {
      config.headers['Authorization'] = authHeader
    }
  } else {
    // 非 FormData 请求，如果没有 Content-Type，设置默认值
    if (!config.headers['Content-Type']) {
      config.headers['Content-Type'] = 'application/json;charset=utf-8'
    }
  }
  
  // 删除自定义标志（不是真正的 HTTP header）
  delete config.headers['isToken']
  delete config.headers['repeatSubmit']
  delete config.headers['skipErrorHandler']
  // get请求映射params参数
  if (config.method === 'get' && config.params) {
    let url = config.url + '?' + tansParams(config.params)
    url = url.slice(0, -1)
    config.params = {}
    config.url = url
  }
  // FormData 请求不进行防重复提交验证
  if (!isRepeatSubmit && (config.method === 'post' || config.method === 'put') && !isFormData) {
    const requestObj = {
      url: config.url,
      data: typeof config.data === 'object' ? JSON.stringify(config.data) : config.data,
      time: new Date().getTime()
    }
    const requestSize = Object.keys(JSON.stringify(requestObj)).length // 请求数据大小
    const limitSize = 5 * 1024 * 1024 // 限制存放数据5M
    if (requestSize >= limitSize) {
      console.warn(`[${config.url}]: ` + '请求数据大小超出允许的5M限制，无法进行防重复提交验证。')
      return config
    }
    const sessionObj = cache.session.getJSON('sessionObj')
    if (sessionObj === undefined || sessionObj === null || sessionObj === '') {
      cache.session.setJSON('sessionObj', requestObj)
    } else {
      const s_url = sessionObj.url                  // 请求地址
      const s_data = sessionObj.data                // 请求数据
      const s_time = sessionObj.time                // 请求时间
      const interval = 1000                         // 间隔时间(ms)，小于此时间视为重复提交
      if (s_data === requestObj.data && requestObj.time - s_time < interval && s_url === requestObj.url) {
        const message = '数据正在处理，请勿重复提交'
        console.warn(`[${s_url}]: ` + message)
        return Promise.reject(new Error(message))
      } else {
        cache.session.setJSON('sessionObj', requestObj)
      }
    }
  }
  return config
}, error => {
    console.log(error)
    Promise.reject(error)
})

// 响应拦截器
service.interceptors.response.use(res => {
    // 未设置状态码则默认成功状态
    const code = res.data.code || 200
    // 获取错误信息
    const msg = errorCode[code] || res.data.msg || errorCode['default']
    // 二进制数据则直接返回
    if (res.request.responseType ===  'blob' || res.request.responseType ===  'arraybuffer') {
      return res.data
    }
    const skipErrorHandler = !!(res.config && res.config.skipErrorHandler)
    if (code === 401) {
      redirectToLoginOnUnauthorized()
      return Promise.reject('无效的会话，或者会话已过期，请重新登录。')
    } else if (code === 500) {
      if (!skipErrorHandler) {
        Message({ message: msg, type: 'error' })
      }
      return Promise.reject(new Error(msg))
    } else if (code === 601) {
      if (!skipErrorHandler) {
        Message({ message: msg, type: 'warning' })
      }
      return Promise.reject('error')
    } else if (code !== 200) {
      if (!skipErrorHandler) {
        Notification.error({ title: msg })
      }
      return Promise.reject('error')
    } else {
      return res.data
    }
  },
  error => {
    /* AbortController / axios 取消：不弹全局错误提示 */
    if (error && (error.code === 'ERR_CANCELED' || error.name === 'CanceledError' || (typeof axios.isCancel === 'function' && axios.isCancel(error)))) {
      return Promise.reject(error)
    }
    if (error.response && error.response.status === 401) {
      redirectToLoginOnUnauthorized()
      return Promise.reject(error)
    }
    console.log('err' + error)
    let { message } = error
    if (message == "Network Error") {
      message = "后端接口连接异常"
    } else if (message.includes("timeout")) {
      message = "系统接口请求超时"
    } else if (message.includes("Request failed with status code")) {
      message = "系统接口" + message.substr(message.length - 3) + "异常"
    }
    if (!(error.config && error.config.skipErrorHandler)) {
      Message({ message: message, type: 'error', duration: 5 * 1000 })
    }
    return Promise.reject(error)
  }
)

// 通用下载方法
export function download(url, params, filename, config) {
  downloadLoadingInstance = Loading.service({ text: "正在下载数据，请稍候", spinner: "el-icon-loading", background: "rgba(0, 0, 0, 0.7)", })
  return service.post(url, params, {
    transformRequest: [(params) => { return tansParams(params) }],
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    responseType: 'blob',
    ...config
  }).then(async (data) => {
    const isBlob = blobValidate(data)
    if (isBlob) {
      const blob = new Blob([data])
      saveAs(blob, filename)
    } else {
      const resText = await data.text()
      const rspObj = JSON.parse(resText)
      const errMsg = errorCode[rspObj.code] || rspObj.msg || errorCode['default']
      Message.error(errMsg)
    }
    downloadLoadingInstance.close()
  }).catch((r) => {
    console.error(r)
    Message.error('下载文件出现错误，请联系管理员！')
    downloadLoadingInstance.close()
  })
}

export default service
