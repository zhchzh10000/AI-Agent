/** 浏览器麦克风录音 → 16kHz mono PCM 分片（供流式 ASR） */

const TARGET_SAMPLE_RATE = 16000
/** 每片约 0.1s：16000 * 2 * 0.1 = 3200 bytes */
const CHUNK_BYTES = 3200

/**
 * 是否展示浏览器麦克风入口。
 * 不做 isSecureContext 拦截：HTTP 也显示，点按失败时再提示原因。
 */
export function isBrowserVoiceSupported () {
  return typeof navigator !== 'undefined' && typeof window !== 'undefined'
}

export function getBrowserVoiceBlockReason () {
  if (typeof window === 'undefined') return '当前环境不支持浏览器录音'
  if (window.isSecureContext === false) {
    const host = (window.location && window.location.host) || ''
    return `当前为非安全上下文（http${host ? `://${host}` : ''}），多数浏览器不允许麦克风。请改用 https，或本机用 http://localhost 打开后再试`
  }
  if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
    return '浏览器未提供 getUserMedia（常见于 http 访问局域网 IP），请改用 https 或 localhost'
  }
  if (!(window.AudioContext || window.webkitAudioContext)) {
    return '当前浏览器不支持 Web Audio'
  }
  return ''
}

function getAudioContextClass () {
  return window.AudioContext || window.webkitAudioContext
}

function downsampleFloat (input, fromRate, toRate) {
  if (fromRate === toRate) {
    return input
  }
  const ratio = fromRate / toRate
  const outLen = Math.max(1, Math.floor(input.length / ratio))
  const out = new Float32Array(outLen)
  for (let i = 0; i < outLen; i++) {
    const start = Math.floor(i * ratio)
    const end = Math.min(input.length, Math.floor((i + 1) * ratio))
    let sum = 0
    let count = 0
    for (let j = start; j < end; j++) {
      sum += input[j]
      count++
    }
    out[i] = count > 0 ? sum / count : input[Math.min(input.length - 1, start)]
  }
  return out
}

function floatToInt16 (float32) {
  const out = new Int16Array(float32.length)
  for (let i = 0; i < float32.length; i++) {
    const s = Math.max(-1, Math.min(1, float32[i]))
    out[i] = s < 0 ? s * 0x8000 : s * 0x7fff
  }
  return out
}

function int16ToArrayBuffer (samples) {
  const buf = new ArrayBuffer(samples.length * 2)
  const view = new DataView(buf)
  for (let i = 0; i < samples.length; i++) {
    view.setInt16(i * 2, samples[i], true)
  }
  return buf
}

function concatInt16 (a, b) {
  if (!a || a.length === 0) return b
  if (!b || b.length === 0) return a
  const out = new Int16Array(a.length + b.length)
  out.set(a, 0)
  out.set(b, a.length)
  return out
}

export function pcmInt16ToWavBlob (samples, sampleRate = TARGET_SAMPLE_RATE) {
  const pcm = int16ToArrayBuffer(samples)
  const dataSize = pcm.byteLength
  const header = new ArrayBuffer(44)
  const view = new DataView(header)
  const writeStr = (offset, str) => {
    for (let i = 0; i < str.length; i++) {
      view.setUint8(offset + i, str.charCodeAt(i))
    }
  }
  writeStr(0, 'RIFF')
  view.setUint32(4, 36 + dataSize, true)
  writeStr(8, 'WAVE')
  writeStr(12, 'fmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true)
  view.setUint16(22, 1, true)
  view.setUint32(24, sampleRate, true)
  view.setUint32(28, sampleRate * 2, true)
  view.setUint16(32, 2, true)
  view.setUint16(34, 16, true)
  writeStr(36, 'data')
  view.setUint32(40, dataSize, true)
  return new Blob([header, pcm], { type: 'audio/wav' })
}

/**
 * 浏览器 PCM 录音器（API 形态对齐飞书 RecorderManager 子集）。
 * @returns {{ start: Function, stop: Function, onFrameRecorded: Function, onStop: Function, onError: Function }}
 */
export function createBrowserPcmRecorder () {
  let audioContext = null
  let mediaStream = null
  let processor = null
  let source = null
  let silentGain = null
  let pendingSamples = new Int16Array(0)
  let allSamples = new Int16Array(0)
  let onFrameCb = null
  let onStopCb = null
  let onErrorCb = null
  let active = false

  function emitError (err) {
    const msg = (err && err.message) || String(err || '录音失败')
    if (onErrorCb) onErrorCb({ errMsg: msg })
  }

  function flushPending (forceAll) {
    if (!onFrameCb) return
    const bytesPerSample = 2
    while (pendingSamples.length * bytesPerSample >= CHUNK_BYTES || (forceAll && pendingSamples.length > 0)) {
      const sampleCount = forceAll && pendingSamples.length * bytesPerSample < CHUNK_BYTES
        ? pendingSamples.length
        : Math.floor(CHUNK_BYTES / bytesPerSample)
      if (sampleCount <= 0) break
      const chunk = pendingSamples.slice(0, sampleCount)
      pendingSamples = pendingSamples.slice(sampleCount)
      onFrameCb({ frameBuffer: int16ToArrayBuffer(chunk) })
      if (forceAll && pendingSamples.length === 0) break
      if (!forceAll && pendingSamples.length * bytesPerSample < CHUNK_BYTES) break
    }
  }

  function cleanupGraph () {
    try {
      if (processor) processor.disconnect()
      if (source) source.disconnect()
      if (silentGain) silentGain.disconnect()
    } catch (e) { /* ignore */ }
    processor = null
    source = null
    silentGain = null
    if (mediaStream) {
      mediaStream.getTracks().forEach((t) => t.stop())
      mediaStream = null
    }
    if (audioContext) {
      audioContext.close().catch(() => {})
      audioContext = null
    }
  }

  async function start () {
    if (active) return
    pendingSamples = new Int16Array(0)
    allSamples = new Int16Array(0)
    active = true
    try {
      if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        throw new Error(getBrowserVoiceBlockReason() || '浏览器不支持麦克风录音')
      }
      mediaStream = await navigator.mediaDevices.getUserMedia({
        audio: {
          channelCount: 1,
          echoCancellation: true,
          noiseSuppression: true
        },
        video: false
      })
      const Ctx = getAudioContextClass()
      if (!Ctx) {
        throw new Error('当前浏览器不支持 Web Audio')
      }
      audioContext = new Ctx()
      // 浏览器常在创建后处于 suspended，不 resume 则 onaudioprocess 无数据 → 识别为空
      if (audioContext.state === 'suspended') {
        await audioContext.resume()
      }
      source = audioContext.createMediaStreamSource(mediaStream)
      processor = audioContext.createScriptProcessor(4096, 1, 1)
      silentGain = audioContext.createGain()
      silentGain.gain.value = 0
      processor.onaudioprocess = (e) => {
        if (!active) return
        if (audioContext && audioContext.state === 'suspended') {
          audioContext.resume().catch(() => {})
          return
        }
        const input = e.inputBuffer.getChannelData(0)
        const down = downsampleFloat(input, audioContext.sampleRate, TARGET_SAMPLE_RATE)
        const i16 = floatToInt16(down)
        allSamples = concatInt16(allSamples, i16)
        pendingSamples = concatInt16(pendingSamples, i16)
        flushPending(false)
      }
      source.connect(processor)
      processor.connect(silentGain)
      silentGain.connect(audioContext.destination)
    } catch (e) {
      active = false
      cleanupGraph()
      if (e && (e.name === 'NotAllowedError' || e.name === 'PermissionDeniedError')) {
        emitError(new Error('麦克风权限被拒绝，请在浏览器设置中允许访问'))
      } else if (e && e.name === 'NotFoundError') {
        emitError(new Error('未检测到麦克风设备'))
      } else if (e && e.name === 'NotSupportedError') {
        emitError(new Error(getBrowserVoiceBlockReason() || '当前页面不支持麦克风（多为 http 非 localhost）'))
      } else {
        emitError(e)
      }
      throw e
    }
  }

  function stop () {
    if (!active) return
    active = false
    flushPending(true)
    const samples = allSamples
    cleanupGraph()
    if (onStopCb) {
      const blob = samples.length > 0 ? pcmInt16ToWavBlob(samples) : null
      onStopCb({ tempBlob: blob })
    }
  }

  return {
    start,
    stop,
    onFrameRecorded (cb) {
      onFrameCb = cb
    },
    onStop (cb) {
      onStopCb = cb
    },
    onError (cb) {
      onErrorCb = cb
    }
  }
}
