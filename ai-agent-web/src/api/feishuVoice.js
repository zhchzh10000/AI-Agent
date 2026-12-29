import request from '@/utils/request'
import { getToken } from '@/utils/auth'

const BASE = process.env.VUE_APP_BASE_API

function speechStreamBase (publicPage) {
  return publicPage ? `${BASE}/public/chat/speech/stream` : `${BASE}/know/chat/speech/stream`
}

function authHeaders () {
  const headers = {}
  const token = getToken()
  if (token) {
    headers.Authorization = 'Bearer ' + token
  }
  return headers
}

/** 从飞书客户端打开的 URL 中读取入口 AppId（工作台跳转时通常自动附带 app_id） */
export function detectFeishuEntryAppId () {
  if (typeof window === 'undefined') return undefined
  try {
    const u = new URL(window.location.href)
    for (const key of ['app_id', 'appId', 'appid']) {
      const v = u.searchParams.get(key)
      if (v != null && String(v).trim()) return String(v).trim()
    }
  } catch (e) { /* ignore */ }
  return undefined
}

/** 飞书 H5 JSAPI 鉴权参数 */
export function getFeishuJsapiConfig (params) {
  return request({
    url: params.public ? '/public/feishu/jsapi-config' : '/know/feishu/jsapi-config',
    method: 'get',
    headers: { isToken: false, skipErrorHandler: true },
    params: {
      url: params.url,
      uniqueKey: params.uniqueKey || undefined,
      feishuAppId: params.feishuAppId || undefined,
      channelId: params.channelId || undefined
    }
  })
}

/** 上传录音并转写为文字（非流式，备用） */
export function transcribeSpeech (formData, publicPage) {
  const base = publicPage ? '/public/chat/speech/transcribe' : '/know/chat/speech/transcribe'
  return request({
    url: base,
    method: 'post',
    data: formData,
    headers: { 'Content-Type': 'multipart/form-data', skipErrorHandler: true },
    timeout: 120000
  })
}

/** 创建流式语音识别会话 */
export function createSpeechStreamSession (publicPage) {
  return request({
    url: (publicPage ? '/public/chat/speech/stream/session' : '/know/chat/speech/stream/session'),
    method: 'post',
    headers: { skipErrorHandler: true },
    timeout: 30000
  })
}

/** 上传 PCM 分片 */
export function sendSpeechStreamChunk (sessionId, pcmBuffer, publicPage) {
  const url = `${speechStreamBase(publicPage)}/${sessionId}/chunk`
  return fetch(url, {
    method: 'POST',
    credentials: 'include',
    headers: {
      ...authHeaders(),
      'Content-Type': 'application/octet-stream'
    },
    body: pcmBuffer
  }).then((resp) => {
    if (!resp.ok) {
      return resp.text().then((t) => {
        throw new Error(t || ('分片上传失败 HTTP ' + resp.status))
      })
    }
    return resp
  })
}

/** 结束流式识别 */
export function finishSpeechStream (sessionId, publicPage) {
  return request({
    url: (publicPage ? '/public/chat/speech/stream/' : '/know/chat/speech/stream/') + sessionId + '/finish',
    method: 'post',
    headers: { skipErrorHandler: true },
    timeout: 30000
  })
}

/** 取消流式识别（上滑取消/放弃） */
export function cancelSpeechStream (sessionId, publicPage) {
  if (!sessionId) return Promise.resolve()
  return request({
    url: (publicPage ? '/public/chat/speech/stream/' : '/know/chat/speech/stream/') + sessionId + '/cancel',
    method: 'post',
    headers: { skipErrorHandler: true },
    timeout: 10000
  }).catch(() => {})
}

/**
 * 订阅流式识别 SSE。
 * @returns {{ abort: Function }} 调用 abort() 关闭连接
 */
export function subscribeSpeechStreamEvents (sessionId, publicPage, handlers) {
  const url = `${speechStreamBase(publicPage)}/${sessionId}/events`
  const controller = new AbortController()
  const headers = authHeaders()
  headers.Accept = 'text/event-stream'

  ;(async () => {
    try {
      const resp = await fetch(url, {
        method: 'GET',
        credentials: 'include',
        headers,
        signal: controller.signal
      })
      if (!resp.ok || !resp.body) {
        throw new Error('流式识别连接失败')
      }
      const reader = resp.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      let eventName = 'message'
      let dataLines = []

      const flush = () => {
        if (!dataLines.length) return
        const data = dataLines.join('\n')
        dataLines = []
        if (eventName === 'partial' && handlers.onPartial) {
          handlers.onPartial(data)
        } else if (eventName === 'ready' && handlers.onReady) {
          handlers.onReady(data)
        } else if (eventName === 'complete' && handlers.onComplete) {
          handlers.onComplete(data)
        } else if (eventName === 'error' && handlers.onError) {
          handlers.onError(data)
        } else if (eventName === 'warn' && handlers.onWarn) {
          handlers.onWarn(data)
        }
        eventName = 'message'
      }

      while (true) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const lines = buffer.split('\n')
        buffer = lines.pop() || ''
        for (const line of lines) {
          if (line.startsWith('event:')) {
            flush()
            eventName = line.slice(6).trim()
          } else if (line.startsWith('data:')) {
            dataLines.push(line.slice(5).trim())
          } else if (line.trim() === '') {
            flush()
          }
        }
      }
      flush()
    } catch (e) {
      if (e.name !== 'AbortError' && handlers.onError) {
        handlers.onError(e.message || '流式识别中断')
      }
    }
  })()

  return { abort: () => controller.abort() }
}
