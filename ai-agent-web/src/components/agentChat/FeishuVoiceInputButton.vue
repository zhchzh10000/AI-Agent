<template>
  <div
    class="feishu-voice-input"
    :class="{ 'is-recording': recording, 'is-busy': transcribing, 'is-not-ready': !voiceReady }"
  >
    <button
      type="button"
      class="feishu-voice-btn"
      :disabled="disabled || transcribing"
      :title="buttonTitle"
      @touchstart.prevent="onPressStart"
      @mousedown.prevent="onPressStart"
    >
      <i v-if="transcribing" class="el-icon-loading" />
      <i v-else class="el-icon-microphone" />
    </button>
    <transition name="feishu-voice-tip-fade">
      <div
        v-if="recording || transcribing"
        class="feishu-voice-overlay"
        :class="{ 'is-swipe-cancel': swipeCancelActive }"
        @touchmove.prevent="onPointerMove"
      >
        <div class="feishu-voice-panel" :class="{ 'is-swipe-cancel': swipeCancelActive }">
          <div v-if="recording && !swipeCancelActive" class="feishu-voice-wave">
            <span v-for="n in 5" :key="n" class="feishu-voice-wave-bar" />
          </div>
          <div v-else-if="recording && swipeCancelActive" class="feishu-voice-cancel-icon">
            <i class="el-icon-close" />
          </div>
          <div v-if="recording || transcribing" class="feishu-voice-live-text">
            {{ partialText || (recording ? '…' : '') }}
          </div>
          <div class="feishu-voice-status">{{ statusText }}</div>
          <div v-if="recording" class="feishu-voice-timer">{{ formatDuration(recordSeconds) }}</div>
        </div>
      </div>
    </transition>
  </div>
</template>

<script>
import {
  cancelSpeechStream,
  createSpeechStreamSession,
  finishSpeechStream,
  sendSpeechStreamChunk,
  subscribeSpeechStreamEvents,
  transcribeSpeech
} from '@/api/feishuVoice'
import { createBrowserPcmRecorder, isBrowserVoiceSupported } from '@/utils/browserVoice'
import { getFeishuRecorderManager, getFeishuRecorderStartAttempts, isFeishuMobileApp, readFeishuTempAudioFile } from '@/utils/feishuEnv'

const MAX_DURATION_MS = 60000
const MIN_DURATION_MS = 500
/** 手指上滑超过此距离（px）进入取消态 */
const SWIPE_CANCEL_THRESHOLD = 80

export default {
  name: 'FeishuVoiceInputButton',
  props: {
    disabled: { type: Boolean, default: false },
    publicPage: { type: Boolean, default: false },
    voiceReady: { type: Boolean, default: false }
  },
  data () {
    return {
      recording: false,
      transcribing: false,
      recordSeconds: 0,
      recordTimer: null,
      recordStartedAt: 0,
      pressActive: false,
      recorder: null,
      streamSessionId: null,
      streamSse: null,
      partialText: '',
      streamReady: false,
      useStreamMode: true,
      streamAttemptIndex: 0,
      pcmQueue: [],
      pointerStartY: null,
      swipeCancelActive: false,
      pointerTrackingBound: false,
      /** 最近一次 stop 的录音结果（流式空结果时回退整段转写） */
      lastStopRes: null
    }
  },
  computed: {
    useBrowserVoice () {
      return !isFeishuMobileApp() && isBrowserVoiceSupported()
    },
    useFeishuVoice () {
      return isFeishuMobileApp()
    },
    buttonTitle () {
      if (this.transcribing) return '识别中…'
      if (this.recording) return '松手结束'
      if (!this.voiceReady) {
        return this.useBrowserVoice ? '点击允许麦克风后使用' : '语音未就绪，点击检查配置'
      }
      return '按住说话'
    },
    statusText () {
      if (this.transcribing) return '正在识别…'
      if (this.recording) {
        if (this.swipeCancelActive) return '松开手指，取消发送'
        return this.partialText ? '松手发送，上滑取消' : (this.useStreamMode ? '正在聆听，识别结果将实时显示…' : '正在录音…')
      }
      return ''
    }
  },
  beforeDestroy () {
    this.unbindPointerTracking()
    this.cleanupStream()
    this.cleanupRecordTimer()
    this.safeStopRecorder()
  },
  methods: {
    ensureRecorder () {
      if (!this.recorder) {
        if (this.useBrowserVoice) {
          this.recorder = createBrowserPcmRecorder()
        } else {
          this.recorder = getFeishuRecorderManager()
        }
        this.recorder.onStop((res) => this.handleRecordStop(res))
        this.recorder.onError((err) => {
          const msg = (err && err.errMsg) || '录音失败'
          if (this.useFeishuVoice && this.tryRecoverRecorderStart(msg)) {
            return
          }
          this.recording = false
          this.cleanupRecordTimer()
          this.unbindPointerTracking()
          this.cleanupStream()
          this.$emit('error', msg)
          this.$message.warning(msg)
        })
        if (typeof this.recorder.onFrameRecorded === 'function') {
          this.recorder.onFrameRecorded((res) => this.handleFrameRecorded(res))
        }
      }
      return this.recorder
    },
    onPressStart (e) {
      if (this.disabled || this.transcribing || this.recording) return
      if (!this.voiceReady) {
        this.$emit('init-request')
        return
      }
      this.pointerStartY = this.getClientY(e)
      this.swipeCancelActive = false
      this.pressActive = true
      this.bindPointerTracking()
      this.startRecording()
    },
    getClientY (e) {
      if (!e) return null
      if (e.touches && e.touches.length) return e.touches[0].clientY
      if (e.changedTouches && e.changedTouches.length) return e.changedTouches[0].clientY
      if (typeof e.clientY === 'number') return e.clientY
      return null
    },
    bindPointerTracking () {
      if (this.pointerTrackingBound) return
      this.pointerTrackingBound = true
      this._onDocTouchMove = (ev) => this.onPointerMove(ev)
      this._onDocPointerEnd = (ev) => this.handlePressRelease(ev)
      document.addEventListener('touchmove', this._onDocTouchMove, { passive: false })
      document.addEventListener('touchend', this._onDocPointerEnd)
      document.addEventListener('touchcancel', this._onDocPointerEnd)
      document.addEventListener('mousemove', this._onDocTouchMove)
      document.addEventListener('mouseup', this._onDocPointerEnd)
    },
    unbindPointerTracking () {
      if (!this.pointerTrackingBound) return
      this.pointerTrackingBound = false
      document.removeEventListener('touchmove', this._onDocTouchMove)
      document.removeEventListener('touchend', this._onDocPointerEnd)
      document.removeEventListener('touchcancel', this._onDocPointerEnd)
      document.removeEventListener('mousemove', this._onDocTouchMove)
      document.removeEventListener('mouseup', this._onDocPointerEnd)
      this._onDocTouchMove = null
      this._onDocPointerEnd = null
    },
    onPointerMove (e) {
      if (!this.pressActive && !this.recording) return
      const y = this.getClientY(e)
      if (y == null || this.pointerStartY == null) return
      this.swipeCancelActive = (this.pointerStartY - y) >= SWIPE_CANCEL_THRESHOLD
    },
    handlePressRelease () {
      if (!this.pressActive) return
      this.pressActive = false
      this.unbindPointerTracking()
      const shouldCancel = this.swipeCancelActive
      this.swipeCancelActive = false
      this.pointerStartY = null
      if (shouldCancel) {
        this.cancelRecording()
      } else if (this.recording) {
        this.stopRecording()
      }
    },
    getCurrentRecorderStartOptions () {
      const attempts = getFeishuRecorderStartAttempts(MAX_DURATION_MS, this.useStreamMode)
      const idx = Math.min(this.streamAttemptIndex, attempts.length - 1)
      return attempts[idx]
    },
    tryRecoverRecorderStart (errMsg) {
      const invalid = errMsg && /parameter value invalid|invalid/i.test(errMsg)
      if (!invalid || !this.recording) {
        return false
      }
      const attempts = getFeishuRecorderStartAttempts(MAX_DURATION_MS, this.useStreamMode)
      if (this.streamAttemptIndex + 1 >= attempts.length) {
        return false
      }
      this.streamAttemptIndex += 1
      const next = attempts[this.streamAttemptIndex]
      this.useStreamMode = !!(next && next.frameSize)
      if (!this.useStreamMode) {
        this.cleanupStream()
      }
      try {
        this.ensureRecorder().start(next)
        return true
      } catch (e) {
        return this.tryRecoverRecorderStart((e && e.message) || errMsg)
      }
    },
    async startRecording () {
      try {
        this.partialText = ''
        this.streamReady = false
        this.streamAttemptIndex = 0
        this.pcmQueue = []
        const rm = this.ensureRecorder()
        this.recordStartedAt = Date.now()
        this.recordSeconds = 0
        this.recording = true
        this.cleanupRecordTimer()
        this.recordTimer = setInterval(() => {
          this.recordSeconds = Math.floor((Date.now() - this.recordStartedAt) / 1000)
          if (Date.now() - this.recordStartedAt >= MAX_DURATION_MS) {
            this.stopRecording()
          }
        }, 200)
        if (this.useBrowserVoice) {
          this.useStreamMode = true
          // 必须先开麦：若先 await 建会话会打断用户手势，AudioContext 易一直 suspended 导致静音
          await rm.start()
          try {
            await this.startStreamSession()
          } catch (e) {
            this.useStreamMode = false
            this.$message.warning((e && e.message) || '流式识别不可用，松手后将使用普通识别')
          }
          return
        }
        const startOpts = this.getCurrentRecorderStartOptions()
        this.useStreamMode = !!(startOpts && startOpts.frameSize)
        if (this.useStreamMode) {
          try {
            await this.startStreamSession()
          } catch (e) {
            this.useStreamMode = false
            this.$message.warning((e && e.message) || '流式识别不可用，松手后将使用普通识别')
          }
        }
        rm.start(startOpts)
      } catch (e) {
        this.recording = false
        this.cleanupRecordTimer()
        this.unbindPointerTracking()
        this.cleanupStream()
        this.$emit('error', e.message || '无法启动录音')
        this.$message.warning(e.message || '无法启动录音')
      }
    },
    async startStreamSession () {
      const res = await createSpeechStreamSession(this.publicPage)
      if (!res || res.code !== 200 || !res.data || !res.data.sessionId) {
        throw new Error((res && res.msg) || '无法创建流式识别会话')
      }
      this.streamSessionId = res.data.sessionId
      await new Promise((resolve, reject) => {
        let settled = false
        const timeout = setTimeout(() => {
          if (settled) return
          settled = true
          reject(new Error('流式识别连接超时'))
        }, 10000)
        const settle = (fn) => {
          if (settled) return
          settled = true
          clearTimeout(timeout)
          fn()
        }
        this.streamSse = subscribeSpeechStreamEvents(this.streamSessionId, this.publicPage, {
          onReady: () => {
            this.streamReady = true
            this.flushPcmQueue()
            settle(resolve)
          },
          onPartial: (text) => this.handlePartialText(text),
          onComplete: (text) => this.handleStreamComplete(text),
          onWarn: () => { /* 火山侧重连，继续收音 */ },
          onError: (msg) => {
            if (!this.streamReady) {
              settle(() => reject(new Error(msg || '流式识别连接失败')))
              return
            }
            if (this.recording || this.transcribing) {
              this.$emit('error', msg)
            }
          }
        })
      })
    },
    flushPcmQueue (latestBuffer) {
      if (!this.streamSessionId) return
      const pending = this.pcmQueue.splice(0)
      if (latestBuffer) pending.push(latestBuffer)
      pending.forEach((buf) => {
        sendSpeechStreamChunk(this.streamSessionId, buf, this.publicPage).catch((e) => {
          console.warn('[voice] chunk upload failed', e && e.message)
        })
      })
    },
    handleFrameRecorded (res) {
      if (this.swipeCancelActive || !res || !res.frameBuffer) return
      if (!this.streamReady || !this.streamSessionId) {
        this.pcmQueue.push(res.frameBuffer)
        return
      }
      this.flushPcmQueue(res.frameBuffer)
    },
    handlePartialText (text) {
      if (this.swipeCancelActive || this._cancelled) return
      const t = (text || '').trim()
      if (!t) return
      this.partialText = t
      this.$emit('partial', t)
    },
    handleStreamComplete (text) {
      const t = (text || this.partialText || '').trim()
      this.transcribing = false
      this.cleanupStream()
      if (t) {
        this.$emit('transcribed', t)
        this.partialText = ''
        this.recordStartedAt = 0
        this.lastStopRes = null
        return
      }
      // 流式空结果：浏览器有 wav 则回退整段识别（常见于会话建晚/静音包）
      const stopRes = this.lastStopRes
      this.lastStopRes = null
      if (!this._cancelled && stopRes && (stopRes.tempBlob || stopRes.tempFilePath)) {
        this.fallbackFileTranscribe(stopRes)
        return
      }
      if (!this._cancelled) {
        this.$message.info('未识别到语音内容')
      }
      this.partialText = ''
      this.recordStartedAt = 0
    },
    stopRecording () {
      if (!this.recording) return
      this.recording = false
      this.pressActive = false
      this.unbindPointerTracking()
      this.cleanupRecordTimer()
      try {
        this.ensureRecorder().stop()
      } catch (e) {
        this.$message.warning('停止录音失败')
      }
    },
    cancelRecording () {
      this.recording = false
      this.cleanupRecordTimer()
      this.recordStartedAt = 0
      this.partialText = ''
      this._cancelled = true
      this.swipeCancelActive = false
      this.pointerStartY = null
      this.pressActive = false
      this.unbindPointerTracking()
      const sid = this.streamSessionId
      this.cleanupStream()
      if (sid) {
        cancelSpeechStream(sid, this.publicPage)
      }
      this.$emit('cancel')
      try {
        this.ensureRecorder().stop()
      } catch (e) { /* ignore */ }
    },
    safeStopRecorder () {
      this.cleanupRecordTimer()
      if (this.recorder && this.recording) {
        try { this.recorder.stop() } catch (e) { /* ignore */ }
      }
      this.recording = false
    },
    cleanupStream () {
      if (this.streamSse) {
        try { this.streamSse.abort() } catch (e) { /* ignore */ }
        this.streamSse = null
      }
      this.streamSessionId = null
      this.streamReady = false
      this.pcmQueue = []
    },
    cleanupRecordTimer () {
      if (this.recordTimer) {
        clearInterval(this.recordTimer)
        this.recordTimer = null
      }
    },
    async handleRecordStop (res) {
      this.lastStopRes = res || null
      if (this._cancelled) {
        this._cancelled = false
        return
      }
      const duration = Date.now() - this.recordStartedAt
      if (duration < MIN_DURATION_MS) {
        this.pressActive = false
        this.unbindPointerTracking()
        const sid = this.streamSessionId
        this.cleanupStream()
        if (sid) {
          cancelSpeechStream(sid, this.publicPage)
        }
        this.lastStopRes = null
        this.$message.info('录音时间太短')
        return
      }
      if (this.useStreamMode && this.streamSessionId) {
        this.transcribing = true
        try {
          await finishSpeechStream(this.streamSessionId, this.publicPage)
        } catch (e) {
          this.transcribing = false
          this.cleanupStream()
          await this.fallbackFileTranscribe(res)
        }
        return
      }
      await this.fallbackFileTranscribe(res)
    },
    async fallbackFileTranscribe (res) {
      let blob = null
      if (res && res.tempBlob) {
        blob = res.tempBlob
      } else if (res && res.tempFilePath) {
        blob = await readFeishuTempAudioFile(res.tempFilePath)
      }
      if (!blob) {
        this.$message.warning('未获取到录音文件')
        return
      }
      this.transcribing = true
      try {
        const form = new FormData()
        const name = blob.type && blob.type.includes('wav') ? 'voice.wav' : 'voice.aac'
        form.append('file', blob, name)
        const apiRes = await transcribeSpeech(form, this.publicPage)
        if (apiRes && apiRes.code === 200 && apiRes.data && apiRes.data.text) {
          this.$emit('transcribed', apiRes.data.text)
        } else {
          throw new Error((apiRes && apiRes.msg) || '识别失败')
        }
      } catch (e) {
        const msg = e.message || '语音识别失败'
        this.$emit('error', msg)
        this.$message.warning(msg)
      } finally {
        this.transcribing = false
        this.recordStartedAt = 0
        this.partialText = ''
      }
    },
    formatDuration (sec) {
      const m = Math.floor(sec / 60)
      const s = sec % 60
      return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
    }
  }
}
</script>

<style scoped lang="scss">
.feishu-voice-input {
  position: relative;
  display: inline-flex;
  align-items: center;
  margin-right: 8px;
}

.feishu-voice-btn {
  width: 36px;
  height: 36px;
  border: none;
  border-radius: 50%;
  background: #f3f4f6;
  color: #6b7280;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 18px;
  padding: 0;
  transition: background 0.15s, color 0.15s, transform 0.15s;

  &:disabled {
    opacity: 0.5;
    cursor: not-allowed;
  }
}

.feishu-voice-input.is-not-ready .feishu-voice-btn {
  opacity: 0.55;
}

.feishu-voice-input.is-recording .feishu-voice-btn {
  background: #fee2e2;
  color: #dc2626;
  transform: scale(1.05);
}

.feishu-voice-overlay {
  position: fixed;
  inset: 0;
  z-index: 3000;
  background: rgba(15, 23, 42, 0.35);
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: auto;
}

.feishu-voice-panel {
  min-width: 240px;
  max-width: 80vw;
  padding: 24px 28px;
  border-radius: 16px;
  background: rgba(17, 24, 39, 0.92);
  color: #fff;
  text-align: center;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.25);
}

.feishu-voice-panel.is-swipe-cancel {
  background: rgba(127, 29, 29, 0.92);
}

.feishu-voice-overlay.is-swipe-cancel {
  background: rgba(69, 10, 10, 0.45);
}

.feishu-voice-cancel-icon {
  font-size: 36px;
  color: #fecaca;
  line-height: 1;
}

.feishu-voice-live-text {
  margin-top: 8px;
  min-height: 48px;
  font-size: 18px;
  line-height: 1.5;
  color: #f3e8ff;
  word-break: break-word;
  max-height: 160px;
  overflow-y: auto;
  text-align: left;
}

.feishu-voice-status {
  font-size: 13px;
  margin-top: 10px;
  opacity: 0.85;
}

.feishu-voice-partial {
  display: none;
}

.feishu-voice-timer {
  font-size: 22px;
  font-weight: 600;
  margin-top: 8px;
  font-variant-numeric: tabular-nums;
}

.feishu-voice-wave {
  display: flex;
  align-items: flex-end;
  justify-content: center;
  gap: 4px;
  height: 32px;
}

.feishu-voice-wave-bar {
  width: 4px;
  height: 12px;
  border-radius: 2px;
  background: #a78bfa;
  animation: feishu-voice-wave 0.8s ease-in-out infinite;

  @for $i from 1 through 5 {
    &:nth-child(#{$i}) {
      animation-delay: #{$i * 0.08}s;
    }
  }
}

@keyframes feishu-voice-wave {
  0%, 100% { height: 10px; opacity: 0.6; }
  50% { height: 28px; opacity: 1; }
}

.feishu-voice-tip-fade-enter-active,
.feishu-voice-tip-fade-leave-active {
  transition: opacity 0.15s ease;
}
.feishu-voice-tip-fade-enter,
.feishu-voice-tip-fade-leave-to {
  opacity: 0;
}
</style>
