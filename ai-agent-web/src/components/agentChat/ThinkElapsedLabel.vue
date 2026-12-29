<template>
  <span class="think-header-text">{{ label }}</span>
</template>

<script>
export default {
  name: 'ThinkElapsedLabel',
  props: {
    thinkStartTime: { type: Number, default: null },
    thinkDuration: { type: Number, default: null },
    isStreaming: { type: Boolean, default: false },
    hasThinkClose: { type: Boolean, default: false },
    charCount: { type: Number, default: 0 }
  },
  data () {
    return { tick: 0, timer: null }
  },
  computed: {
    label () {
      // eslint-disable-next-line no-unused-expressions
      this.tick
      const done = this.hasThinkClose
      if (this.isStreaming && !done) {
        if (this.thinkStartTime) {
          const s = Math.max(0, Math.floor((Date.now() - this.thinkStartTime) / 1000))
          return '正在深度思考 ' + s + 's'
        }
        return '正在深度思考...'
      }
      if (done) {
        const parts = ['已完成深度思考']
        if (this.thinkDuration != null) parts.push(this.thinkDuration + 's')
        if (this.charCount > 0) parts.push(this.charCount + '字')
        return parts.join(' · ')
      }
      if (this.charCount >= 1000) {
        return '约 ' + (this.charCount / 1000).toFixed(1) + ' 千字'
      }
      if (this.charCount > 0) return this.charCount + ' 字'
      return '思考过程'
    }
  },
  watch: {
    isStreaming: 'syncTimer',
    thinkStartTime: 'syncTimer',
    hasThinkClose (closed) {
      if (closed) this.stopTimer()
      else this.syncTimer()
    }
  },
  mounted () {
    this.syncTimer()
  },
  beforeDestroy () {
    this.stopTimer()
  },
  methods: {
    syncTimer () {
      const active = this.isStreaming && !this.hasThinkClose
      if (active) {
        if (!this.timer) {
          this.timer = setInterval(() => { this.tick++ }, 1000)
        }
      } else {
        this.stopTimer()
      }
    },
    stopTimer () {
      if (this.timer) {
        clearInterval(this.timer)
        this.timer = null
      }
    }
  }
}
</script>
