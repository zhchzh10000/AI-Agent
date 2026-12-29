<template>
  <el-dialog
    :visible="visible"
    title="执行记录"
    width="640px"
    top="8vh"
    custom-class="schedule-history-dialog"
    :close-on-click-modal="false"
    append-to-body
    @close="$emit('close')"
  >
    <div class="schedule-history-body">
      <div v-if="loading && !runs.length" class="schedule-history-loading">
        <i class="el-icon-loading"></i> 加载中...
      </div>

      <div v-else-if="!runs.length" class="schedule-history-empty">
        <i class="el-icon-time"></i>
        <p>暂无执行记录</p>
      </div>

      <div v-else class="schedule-history-list">
        <div v-for="run in runs" :key="run.id" class="schedule-history-item">
          <div class="schedule-history-head" @click="toggle(run.id)">
            <div class="schedule-history-title">
              <span class="schedule-history-id">#{{ run.id }}</span>
              <span class="schedule-history-trigger">{{ triggerKindLabel(run.triggerKind) }}</span>
              <span class="schedule-history-mode" :class="modeMeta(run.mode).className">
                {{ modeMeta(run.mode).label }}
              </span>
              <span class="schedule-history-state" :class="stateMeta(run.state).className">
                {{ stateMeta(run.state).label }}
              </span>
              <span class="schedule-history-time">{{ run.startedAt || '-' }}</span>
              <span class="schedule-history-seconds">{{ secondsText(run) }}</span>
            </div>
            <div class="schedule-history-actions" @click.stop>
              <el-button type="text" size="small" @click="toggle(run.id)">
                {{ isExpanded(run.id) ? '收起' : '展开' }}
              </el-button>
              <el-button type="text" size="small" @click="enterSession">进入对话</el-button>
            </div>
          </div>

          <transition name="schedule-history-expand">
            <div v-if="isExpanded(run.id)" class="schedule-history-detail">
              <div class="schedule-history-label">任务指令</div>
              <pre class="schedule-history-text">{{ run.prompt || '（无）' }}</pre>

              <template v-if="run.errorText">
                <div class="schedule-history-label is-error">错误</div>
                <pre class="schedule-history-text is-error">{{ run.errorText }}</pre>
              </template>

              <template v-if="run.answer">
                <div class="schedule-history-label">回答预览</div>
                <pre class="schedule-history-text">{{ run.answer }}</pre>
              </template>
            </div>
          </transition>
        </div>

        <div class="schedule-history-more">
          <el-button
            v-if="hasMore"
            type="text"
            :loading="loading"
            @click="loadMore"
          >加载更多</el-button>
          <span v-else class="schedule-history-end">没有更多了</span>
        </div>
      </div>
    </div>
  </el-dialog>
</template>

<script>
import { getScheduleHistory } from '@/api/schedule'
import { runStateMeta, scheduleModeMeta, triggerKindLabel } from './constants'

const PAGE_SIZE = 20

export default {
  name: 'ScheduleHistoryDialog',
  props: {
    visible: { type: Boolean, default: false },
    task: { type: Object, default: null }
  },
  data () {
    return {
      runs: [],
      loading: false,
      hasMore: true,
      before: null,
      expanded: {},
      requestSeq: 0
    }
  },
  watch: {
    visible (value) {
      if (value) this.loadFirst()
    },
    task () {
      if (this.visible) this.loadFirst()
    }
  },
  methods: {
    triggerKindLabel,
    modeMeta (mode) {
      return scheduleModeMeta(mode)
    },
    stateMeta (state) {
      return runStateMeta(state)
    },
    secondsText (run) {
      if (run.state === 'running') return '执行中'
      return run.seconds == null ? '-' : run.seconds + ' 秒'
    },
    isExpanded (id) {
      return !!this.expanded[id]
    },
    toggle (id) {
      this.$set(this.expanded, id, !this.expanded[id])
    },
    async loadFirst () {
      this.runs = []
      this.before = null
      this.hasMore = true
      this.expanded = {}
      await this.load(true)
    },
    async loadMore () {
      if (this.loading || !this.hasMore) return
      await this.load(false)
    },
    async load (reset) {
      if (!this.task || !this.task.id) return
      const seq = ++this.requestSeq
      this.loading = true
      try {
        const res = await getScheduleHistory(this.task.id, reset ? null : this.before)
        if (seq !== this.requestSeq) return
        const list = res && res.code === 200 && Array.isArray(res.data) ? res.data : []
        if (reset) {
          this.runs = list
        } else {
          this.runs = this.runs.concat(list)
        }
        this.hasMore = list.length >= PAGE_SIZE
        if (list.length) {
          this.before = list[list.length - 1].id
        }
      } catch (e) {
        // 全局请求拦截器已提示
      } finally {
        if (seq === this.requestSeq) this.loading = false
      }
    },
    enterSession () {
      if (!this.task) return
      this.$emit('open-session', { task: this.task })
    }
  }
}
</script>

<style scoped>
.schedule-history-body {
  max-height: 60vh;
  overflow-y: auto;
}
.schedule-history-loading,
.schedule-history-empty {
  padding: 40px 0;
  text-align: center;
  color: #8b93a7;
  font-size: 13px;
}
.schedule-history-empty i {
  font-size: 30px;
  color: #c0c4cc;
}
.schedule-history-empty p {
  margin: 10px 0 0;
}
.schedule-history-item {
  border: 1px solid #edf0f5;
  border-radius: 10px;
  margin-bottom: 10px;
  overflow: hidden;
}
.schedule-history-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 12px;
  background: #fafbfc;
  cursor: pointer;
}
.schedule-history-title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  min-width: 0;
  font-size: 12px;
  color: #646a73;
}
.schedule-history-id {
  color: #1f2329;
  font-weight: 600;
}
.schedule-history-trigger {
  padding: 0 6px;
  border-radius: 4px;
  background: #f0f2f7;
  color: #646a73;
}
.schedule-history-mode {
  padding: 0 6px;
  border-radius: 4px;
  background: #f0f2f7;
  color: #646a73;
}
.schedule-history-mode.is-work { background: #f0edff; color: #5146d4; }
.schedule-history-state {
  padding: 0 6px;
  border-radius: 4px;
  background: #f0f2f7;
}
.schedule-history-state.is-running { background: #f0edff; color: #5146d4; }
.schedule-history-state.is-success { background: #e8f7ee; color: #1f9d55; }
.schedule-history-state.is-failed { background: #fff1f0; color: #cf1322; }
.schedule-history-time { color: #8b93a7; }
.schedule-history-seconds { color: #8b93a7; }
.schedule-history-actions {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.schedule-history-actions .el-button--text {
  padding: 0;
  color: #5146d4;
}
.schedule-history-detail {
  padding: 10px 12px 12px;
  border-top: 1px solid #edf0f5;
}
.schedule-history-label {
  margin: 8px 0 4px;
  color: #3f4652;
  font-size: 12px;
  font-weight: 600;
}
.schedule-history-label.is-error {
  color: #cf1322;
}
.schedule-history-text {
  margin: 0;
  padding: 8px 10px;
  border-radius: 6px;
  background: #f7f8fa;
  color: #3f4652;
  font-family: inherit;
  font-size: 12px;
  line-height: 18px;
  white-space: pre-wrap;
  word-break: break-word;
}
.schedule-history-text.is-error {
  background: #fff1f0;
  color: #cf1322;
}
.schedule-history-more {
  padding: 8px 0 2px;
  text-align: center;
}
.schedule-history-end {
  color: #b0b6c3;
  font-size: 12px;
}
.schedule-history-expand-enter-active,
.schedule-history-expand-leave-active {
  transition: opacity 0.15s ease;
}
.schedule-history-expand-enter,
.schedule-history-expand-leave-to {
  opacity: 0;
}
</style>

<style>
.schedule-history-dialog {
  max-width: 94vw;
}
</style>
