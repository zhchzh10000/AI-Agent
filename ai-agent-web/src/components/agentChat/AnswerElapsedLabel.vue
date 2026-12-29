<template>
  <span v-if="label" class="answer-time-hint">{{ label }}</span>
</template>

<script>
export default {
  name: 'AnswerElapsedLabel',
  props: {
    answerStartTime: { type: Number, default: null },
    answerDuration: { type: Number, default: null },
    isStreaming: { type: Boolean, default: false },
    visible: { type: Boolean, default: false }
  },
  data () {
    return { tick: 0, timer: null }
  },
  computed: {
    label () {
      // eslint-disable-next-line no-unused-expressions
      this.tick
      if (!this.visible) return ''
      if (this.isStreaming && this.answerStartTime) {
        const s = Math.max(0, Math.floor((Date.now() - this.answerStartTime) / 1000))
        return '回答中 ' + s + 's'
      }
      if (this.answerDuration != null) return '回答耗时 ' + this.answerDuration + 's'
      return ''
    }
  },
  watch: {
    isStreaming: 'syncTimer',
    answerStartTime: 'syncTimer',
    visible: 'syncTimer'
  },
  mounted () {
    this.syncTimer()
  },
  beforeDestroy () {
    this.stopTimer()
  },
  methods: {
    syncTimer () {
      const active = this.visible && this.isStreaming && this.answerStartTime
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
