<template>
  <span v-if="label" class="typing-stage-text">{{ label }}</span>
</template>

<script>
export default {
  name: 'StreamStageFallbackLabel',
  props: {
    startTime: { type: Number, default: 0 },
    active: { type: Boolean, default: false }
  },
  data () {
    return { tick: 0, timer: null }
  },
  computed: {
    label () {
      // eslint-disable-next-line no-unused-expressions
      this.tick
      if (!this.active || !this.startTime) return ''
      const elapsed = (Date.now() - this.startTime) / 1000
      if (elapsed < 2) return '知识库搜索中...'
      if (elapsed < 5) return '大模型回答中...'
      if (elapsed < 10) return '思考中...'
      return '大模型回答中...'
    }
  },
  watch: {
    active: 'syncTimer',
    startTime: 'syncTimer'
  },
  mounted () {
    this.syncTimer()
  },
  beforeDestroy () {
    this.stopTimer()
  },
  methods: {
    syncTimer () {
      if (this.active && this.startTime > 0) {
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
