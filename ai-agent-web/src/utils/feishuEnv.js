import { getFeishuJsapiConfig, detectFeishuEntryAppId } from '@/api/feishuVoice'

/** 飞书官方 JSSDK（须页面主动引入，客户端不会自动注入 h5sdk） */
const FEISHU_SDK_URLS = [
  'https://lf-scm-cn.feishucdn.com/lark/op/h5-js-sdk-1.5.44.js',
  'https://lf1-cdn-tos.bytegoofy.com/goofy/lark/op/h5-js-sdk/h5-js-sdk-1.5.26.js'
]

let sdkLoadPromise = null
let lastFeishuVoiceInitError = null

function isFeishuUa () {
  if (typeof navigator === 'undefined') return false
  return /Lark|Feishu/i.test(navigator.userAgent || '')
}

function hasH5Sdk () {
  return typeof window !== 'undefined' && window.h5sdk && typeof window.h5sdk.ready === 'function'
}

/** 飞书 App 会在页面加载后异步注入 h5sdk，需轮询等待 */
function waitForNativeH5Sdk (maxWaitMs = 15000) {
  if (hasH5Sdk()) {
    return Promise.resolve(true)
  }
  if (!isFeishuUa()) {
    return Promise.resolve(false)
  }
  return new Promise((resolve) => {
    const start = Date.now()
    const tick = () => {
      if (hasH5Sdk()) {
        resolve(true)
        return
      }
      if (Date.now() - start >= maxWaitMs) {
        resolve(false)
        return
      }
      setTimeout(tick, 150)
    }
    tick()
  })
}

function loadScriptOnce (src) {
  const exists = document.querySelector(`script[src="${src}"]`)
  if (exists) {
    return new Promise((resolve, reject) => {
      if (hasH5Sdk()) {
        resolve()
        return
      }
      exists.addEventListener('load', () => resolve())
      exists.addEventListener('error', () => reject(new Error('script error')))
      setTimeout(() => {
        if (hasH5Sdk()) resolve()
        else reject(new Error('script timeout'))
      }, 8000)
    })
  }
  return new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = src
    script.async = true
    script.setAttribute('data-feishu-h5-sdk', '1')
    script.onload = () => resolve()
    script.onerror = () => reject(new Error('script error'))
    document.head.appendChild(script)
  })
}

/** 最近一次飞书语音初始化失败原因（便于页面展示） */
export function getLastFeishuVoiceInitError () {
  return lastFeishuVoiceInitError
}

/** 将后端 / 飞书 SDK 错误转为可读文案 */
export function formatFeishuVoiceError (err) {
  if (!err) return '未知错误'
  if (typeof err === 'string') return err
  const msg = err.message || err.msg || err.errMsg || ''
  const code = err.errCode != null ? err.errCode : (err.errorCode != null ? err.errorCode : err.code)
  if (code === 333447 || code === '333447') {
    return 'H5 可信域名未配置（333447）：请在飞书开放平台 → 安全设置 → H5 可信域名 添加 http://IP:端口'
  }
  if (code === 333448 || code === '333448') {
    return '当前页面不在 H5 可信域名内（333448）：可信域名须为 http://IP:端口，与地址栏一致'
  }
  if (code === 333441 || code === '333441') {
    return 'JSAPI 签名错误（333441）：请确认外部渠道 h5_app 的 AppId/AppSecret 与入口飞书应用一致'
  }
  if (msg) return msg
  try {
    return JSON.stringify(err)
  } catch (e) {
    return '飞书 JSAPI 鉴权失败'
  }
}

/** 是否在飞书手机客户端内（用于展示语音入口；PC/外部浏览器不展示） */
export function isFeishuMobileApp () {
  if (typeof window === 'undefined') return false
  const ua = navigator.userAgent || ''
  const mobile = /Android|iPhone|iPad|iPod|Mobile/i.test(ua)
  const inFeishu = /Lark|Feishu/i.test(ua)
  if (typeof window.h5sdk !== 'undefined' && mobile) {
    return true
  }
  return mobile && inFeishu
}

function loadFeishuSdkScript () {
  if (typeof window === 'undefined') {
    return Promise.reject(new Error('no window'))
  }
  if (hasH5Sdk()) {
    return Promise.resolve()
  }
  if (sdkLoadPromise) {
    return sdkLoadPromise
  }
  sdkLoadPromise = (async () => {
    // 少数环境下客户端会预注入，先短暂等待
    await waitForNativeH5Sdk(2000)
    if (hasH5Sdk()) {
      return
    }
    let lastErr = null
    for (const url of FEISHU_SDK_URLS) {
      try {
        await loadScriptOnce(url)
        await waitForNativeH5Sdk(5000)
        if (hasH5Sdk()) return
      } catch (e) {
        lastErr = e
      }
    }
    const host = typeof window !== 'undefined' ? (window.location.host || '') : ''
    const trusted = host ? `http://${host}` : 'http://IP:端口'
    throw lastErr || new Error(
      `飞书 SDK 加载失败：请确认网络可访问 feishucdn.com，且 H5 可信域名已配置为 ${trusted} 并已发布`
    )
  })().catch((err) => {
    sdkLoadPromise = null
    throw err
  })
  return sdkLoadPromise
}

function waitH5SdkReady () {
  return new Promise((resolve, reject) => {
    if (!hasH5Sdk()) {
      reject(new Error('h5sdk 不可用（请确认在飞书 App 内通过网页应用打开）'))
      return
    }
    let settled = false
    const timer = setTimeout(() => {
      if (settled) return
      settled = true
      reject(new Error('h5sdk ready 超时'))
    }, 12000)
    window.h5sdk.ready(() => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      resolve()
    })
  })
}

function bindH5SdkErrorOnce () {
  if (!window.h5sdk || typeof window.h5sdk.error !== 'function') return
  if (window.__feishuVoiceH5SdkErrorBound) return
  window.__feishuVoiceH5SdkErrorBound = true
  window.h5sdk.error((err) => {
    console.warn('[feishu-voice] h5sdk.error', err)
    lastFeishuVoiceInitError = formatFeishuVoiceError(err)
  })
}

function configJsapi ({ appId, timestamp, nonceStr, signature }) {
  return new Promise((resolve, reject) => {
    bindH5SdkErrorOnce()
    window.h5sdk.config({
      appId: String(appId),
      timestamp: Number(timestamp),
      nonceStr: String(nonceStr),
      signature: String(signature),
      jsApiList: ['getRecorderManager'],
      onSuccess: (res) => resolve(res),
      onFail: (err) => reject(err || new Error('JSAPI 鉴权失败'))
    })
  })
}

/**
 * 加载飞书 SDK 并完成 JSAPI 鉴权（聊天页进入时调用一次）。
 * @param {{ uniqueKey?: string, channelId?: number|string, publicPage?: boolean }} opts
 */
export async function initFeishuVoiceJsapi (opts) {
  lastFeishuVoiceInitError = null
  if (!isFeishuMobileApp()) {
    return false
  }
  await loadFeishuSdkScript()
  await waitH5SdkReady()
  if (!window.tt || typeof window.tt.getRecorderManager !== 'function') {
    throw new Error('飞书录音 API 不可用（tt.getRecorderManager），请更新飞书客户端')
  }
  const pageUrl = window.location.href.split('#')[0]
  const uniqueKey = opts && opts.uniqueKey != null && opts.uniqueKey !== ''
    ? String(opts.uniqueKey).trim()
    : undefined
  const feishuAppId = (opts && opts.feishuAppId) || detectFeishuEntryAppId()
  const channelId = opts && opts.channelId != null && opts.channelId !== ''
    ? Number(opts.channelId)
    : undefined
  let res
  try {
    res = await getFeishuJsapiConfig({
      url: pageUrl,
      uniqueKey,
      feishuAppId,
      channelId,
      public: !!(opts && opts.publicPage)
    })
  } catch (e) {
    const msg = formatFeishuVoiceError(e)
    lastFeishuVoiceInitError = msg
    throw new Error(msg)
  }
  if (!res || !res.data) {
    const msg = (res && res.msg) || '获取飞书鉴权参数失败'
    lastFeishuVoiceInitError = msg
    throw new Error(msg)
  }
  try {
    await configJsapi(res.data)
  } catch (e) {
    const appHint = res.data.appId ? `（AppId: ${res.data.appId}）` : ''
    const msg = formatFeishuVoiceError(e) + appHint
    lastFeishuVoiceInitError = msg
    console.warn('[feishu-voice] config failed', { pageUrl, appId: res.data.appId, err: e })
    throw new Error(msg)
  }
  console.info('[feishu-voice] init ok', {
    appId: res.data.appId,
    credentialSource: res.data.credentialSource,
    uniqueKey,
    feishuAppId,
    pageUrl
  })
  return true
}

/** 读取飞书录音临时文件为 Blob */
export function readFeishuTempAudioFile (tempFilePath) {
  return new Promise((resolve, reject) => {
    if (!window.tt || typeof window.tt.getFileSystemManager !== 'function') {
      reject(new Error('飞书文件 API 不可用'))
      return
    }
    const fs = window.tt.getFileSystemManager()
    fs.readFile({
      filePath: tempFilePath,
      success (res) {
        const data = res.data
        if (data instanceof ArrayBuffer) {
          resolve(new Blob([data], { type: 'audio/aac' }))
          return
        }
        if (data instanceof Blob) {
          resolve(data)
          return
        }
        reject(new Error('无法读取录音数据'))
      },
      fail (err) {
        reject(new Error((err && err.errMsg) || '读取录音文件失败'))
      }
    })
  })
}

/** 获取飞书 RecorderManager（须先 initFeishuVoiceJsapi） */
export function getFeishuRecorderManager () {
  if (!window.tt || typeof window.tt.getRecorderManager !== 'function') {
    throw new Error('getRecorderManager 不可用')
  }
  return window.tt.getRecorderManager()
}

function isFeishuIos () {
  return typeof navigator !== 'undefined' && /iPhone|iPad|iPod/i.test(navigator.userAgent || '')
}

function isFeishuAndroidOrHarmony () {
  const ua = typeof navigator !== 'undefined' ? (navigator.userAgent || '') : ''
  return /Android|Harmony/i.test(ua)
}

/**
 * 流式录音参数（onFrameRecorded 分片）。
 * 飞书不支持 pcm：Android/Harmony 默认 wav；iOS 需显式 wav 或 aac。
 */
export function buildFeishuStreamRecorderOptions (durationMs = 60000) {
  const opts = {
    duration: durationMs,
    sampleRate: 16000,
    numberOfChannels: 1,
    frameSize: 16
  }
  if (isFeishuIos()) {
    opts.format = 'wav'
  }
  return opts
}

/** 整段录音（松手后上传文件） */
export function buildFeishuFileRecorderOptions (durationMs = 60000) {
  const opts = {
    duration: durationMs,
    sampleRate: 16000,
    numberOfChannels: 1
  }
  if (isFeishuIos()) {
    opts.format = 'aac'
  }
  return opts
}

/** 按优先级返回可尝试的 start 参数（流式 → 降级整段） */
export function getFeishuRecorderStartAttempts (durationMs = 60000, preferStream = true) {
  const attempts = []
  if (preferStream) {
    attempts.push(buildFeishuStreamRecorderOptions(durationMs))
    if (isFeishuAndroidOrHarmony()) {
      attempts.push({
        duration: durationMs,
        sampleRate: 16000,
        numberOfChannels: 1,
        frameSize: 16
      })
    }
  }
  attempts.push(buildFeishuFileRecorderOptions(durationMs))
  return attempts
}
