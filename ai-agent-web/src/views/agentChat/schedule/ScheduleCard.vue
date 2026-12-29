<template>
  <div class="schedule-card" :class="[stateMeta.className, { 'is-running': isRunning }]">
    <div class="schedule-card-head">
      <span class="schedule-status" :class="stateMeta.className">
        <i v-if="isRunning" class="el-icon-loading"></i>
        {{ isRunning ? stateMeta.label + ' · 执行中' : stateMeta.label }}
      </span>
      <span class="schedule-mode-tag" :class="modeMeta.className">{{ modeMeta.label }}</span>
      <el-dropdown
        trigger="click"
        placement="bottom-end"
        popper-class="schedule-card-dropdown"
        @command="onCommand"
      >
        <span class="schedule-more" title="更多操作">
          <svg viewBox="0 0 16 16" width="14" height="14" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
            <g fill="currentColor">
              <circle cx="3" cy="8" r="1.5"/>
              <circle cx="8" cy="8" r="1.5"/>
              <circle cx="13" cy="8" r="1.5"/>
            </g>
          </svg>
        </span>
        <el-dropdown-menu slot="dropdown">
          <el-dropdown-item command="edit" :disabled="isRunning">
            <i class="el-icon-edit"></i> 编辑
          </el-dropdown-item>
          <el-dropdown-item command="copy" :disabled="!canCreateMore">
            <i class="el-icon-document-copy"></i> 复制
          </el-dropdown-item>
          <el-dropdown-item v-if="task.state === 'enabled'" command="pause">
            <i class="el-icon-video-pause"></i> 暂停
          </el-dropdown-item>
          <el-dropdown-item
            v-if="task.state === 'paused'"
            command="resume"
            :disabled="isRunning || !canEnableMore"
          >
            <i class="el-icon-video-play"></i> 恢复
          </el-dropdown-item>
          <el-dropdown-item command="delete" :disabled="isRunning" class="schedule-action-delete">
            <i class="el-icon-delete"></i> 删除
          </el-dropdown-item>
        </el-dropdown-menu>
      </el-dropdown>
    </div>

    <div class="schedule-title" :title="title" @click="$emit('view', task)">
      <span class="schedule-title-text">{{ title }}</span>
      <span v-if="task.unread" class="schedule-unread">{{ task.unread > 99 ? '99+' : task.unread }}</span>
    </div>

    <div class="schedule-prompt" :title="prompt">{{ promptPreview }}</div>

    <div class="schedule-meta">
      <span class="schedule-cycle">{{ scheduleText }}</span>
      <span v-if="task.nextRun" class="schedule-next">下次 {{ task.nextRun }}</span>
      <span v-else-if="task.state === 'completed'" class="schedule-next">已结束</span>
      <span v-else-if="task.state === 'paused'" class="schedule-next">已暂停</span>
    </div>

    <div v-if="lastRunText" class="schedule-last-run" :class="{ 'is-failed': task.runState === 'failed' }">
      上次：{{ lastRunText }}
    </div>
    <div v-if="task.errorText" class="schedule-error" :title="task.errorText">
      {{ truncateText(task.errorText, 80) }}
    </div>

    <div class="schedule-card-footer">
      <el-button type="text" size="small" @click="$emit('history', task)">执行记录</el-button>
      <div class="schedule-card-actions">
        <el-button type="text" size="small" @click="$emit('view', task)">查看对话</el-button>
        <el-button type="text" size="small" :disabled="!canExecute" @click="$emit('execute', task)">
          立即执行
        </el-button>
      </div>
    </div>
  </div>
</template>

<script>
import {
  formatSchedule,
  runStateMeta,
  scheduleModeMeta,
  taskStateMeta,
  truncateText
} from './constants'

export default {
  name: 'ScheduleCard',
  props: {
    task: { type: Object, required: true },
    canCreateMore: { type: Boolean, default: true },
    canEnableMore: { type: Boolean, default: true }
  },
  computed: {
    stateMeta () {
      return taskStateMeta(this.task.state)
    },
    modeMeta () {
      return scheduleModeMeta(this.task.mode)
    },
    isRunning () {
      return this.task.runState === 'running'
    },
    canExecute () {
      return !this.isRunning
    },
    title () {
      return (this.task.spec && this.task.spec.title) || '未命名任务'
    },
    prompt () {
      return (this.task.spec && this.task.spec.prompt) || ''
    },
    promptPreview () {
      return truncateText(this.prompt, 90) || '暂无任务内容'
    },
    scheduleText () {
      return formatSchedule(this.task.spec)
    },
    lastRunText () {
      if (!this.task.runState) return ''
      return runStateMeta(this.task.runState).label
    }
  },
  methods: {
    truncateText,
    onCommand (command) {
      if (command === 'delete') {
        this.$emit('delete', this.task)
        return
      }
      this.$emit(command, this.task)
    }
  }
}
</script>

<style scoped>
.schedule-card {
  display: flex;
  flex-direction: column;
  min-height: 208px;
  padding: 18px 20px 12px;
  border: 1px solid #e3e8f1;
  border-radius: 15px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(31, 35, 41, 0.04);
  transition: box-shadow 0.18s ease, border-color 0.18s ease;
}
.schedule-card:hover {
  border-color: #d7dcf0;
  box-shadow: 0 6px 18px rgba(31, 35, 41, 0.08);
}
.schedule-card.is-running {
  border-color: #d9d3ff;
}
.schedule-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.schedule-status {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 8px;
  border-radius: 11px;
  font-size: 12px;
  line-height: 22px;
  background: #f2f4f8;
  color: #606266;
}
.schedule-status.is-enabled { background: #e8f7ee; color: #1f9d55; }
.schedule-status.is-paused { background: #fff4e5; color: #b7791f; }
.schedule-status.is-completed { background: #f1f2f5; color: #909399; }
.schedule-mode-tag {
  height: 20px;
  padding: 0 6px;
  margin-left: 8px;
  margin-right: auto;
  border-radius: 4px;
  font-size: 11px;
  line-height: 20px;
  background: #f4f5f9;
  color: #7d8597;
}
.schedule-mode-tag.is-work { background: #f0edff; color: #5146d4; }
.schedule-card.is-running .schedule-status { background: #f0edff; color: #5146d4; }
.schedule-more {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 6px;
  color: #8b93a7;
  cursor: pointer;
}
.schedule-more:hover { background: #f4f5f9; color: #5146d4; }
.schedule-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 16px;
  font-weight: 600;
  color: #1f2329;
  cursor: pointer;
  overflow: hidden;
}
.schedule-title-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.schedule-title:hover { color: #5146d4; }
.schedule-unread {
  flex: none;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: #ff4d4f;
  color: #fff;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
}
.schedule-prompt {
  margin-top: 6px;
  min-height: 38px;
  color: #646a73;
  font-size: 13px;
  line-height: 19px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.schedule-meta {
  margin-top: 10px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  color: #3f4652;
  font-size: 13px;
}
.schedule-cycle { font-weight: 500; }
.schedule-next { color: #8b93a7; font-size: 12px; }
.schedule-last-run {
  margin-top: 8px;
  color: #6b7280;
  font-size: 12px;
}
.schedule-last-run.is-failed { color: #d93026; }
.schedule-error {
  margin-top: 6px;
  padding: 6px 8px;
  border-radius: 6px;
  background: #fff1f0;
  color: #cf1322;
  font-size: 12px;
  line-height: 18px;
}
.schedule-card-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid #f0f2f7;
}
.schedule-card-actions {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.schedule-card-footer .el-button--text {
  padding: 0;
  color: #5146d4;
}
.schedule-card-footer .el-button--text.is-disabled {
  color: #c0c4cc;
}
.schedule-action-delete { color: #d93026; }
</style>
