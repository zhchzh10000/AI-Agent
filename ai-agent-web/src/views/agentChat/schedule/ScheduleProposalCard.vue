<template>
  <div class="schedule-proposal-card" :class="stateMeta.className">
    <div class="proposal-head">
      <span class="proposal-label">定时任务草案</span>
      <span class="schedule-mode-tag is-work">工作</span>
      <span class="proposal-state" :class="stateMeta.className">{{ stateMeta.label }}</span>
    </div>

    <div class="proposal-title">{{ title }}</div>

    <div class="proposal-prompt">
      <div class="proposal-prompt-text" :class="{ 'is-expanded': expanded }">{{ displayPrompt }}</div>
      <el-button
        v-if="promptExpandable"
        type="text"
        size="mini"
        class="proposal-prompt-toggle"
        @click="expanded = !expanded"
      >{{ expanded ? '收起' : '展开完整指令' }}</el-button>
    </div>

    <div class="proposal-meta">
      <span class="proposal-cycle">周期：{{ scheduleText }}</span>
      <span v-if="proposal.nextRun" class="proposal-next">下次执行：{{ proposal.nextRun }}</span>
      <span v-if="proposal.timezone" class="proposal-zone">时区：{{ proposal.timezone }}</span>
      <span v-if="proposal.agentName" class="proposal-agent">智能体：{{ proposal.agentName }}</span>
    </div>

    <div v-if="proposal.promptWarning" class="proposal-prompt-warning">{{ proposal.promptWarning }}</div>

    <div class="proposal-skill-hint">{{ skillHint }}</div>

    <div v-if="proposal._error" class="proposal-error">{{ proposal._error }}</div>

    <div class="proposal-actions">
      <template v-if="isPending">
        <el-button
          type="primary"
          size="mini"
          :loading="isSubmitting"
          :disabled="isSubmitting"
          @click="$emit('confirm', proposal)"
        >确认创建</el-button>
        <el-button
          size="mini"
          :disabled="isSubmitting"
          @click="$emit('cancel', proposal)"
        >取消</el-button>
      </template>
      <template v-else-if="proposal.state === 'confirmed'">
        <span v-if="taskDeleted" class="proposal-deleted">关联任务已删除</span>
        <el-button v-else type="text" size="mini" @click="$emit('view', proposal)">查看定时任务</el-button>
      </template>
    </div>
  </div>
</template>

<script>
import { formatSchedule, proposalStateMeta } from './constants'

const PROMPT_PREVIEW_LENGTH = 160

export default {
  name: 'ScheduleProposalCard',
  props: {
    proposal: { type: Object, required: true }
  },
  data () {
    return {
      expanded: false
    }
  },
  computed: {
    spec () {
      return (this.proposal && this.proposal.spec) || {}
    },
    title () {
      return this.spec.title || '未命名任务'
    },
    promptText () {
      return this.spec.prompt || ''
    },
    promptExpandable () {
      return this.promptText.length > PROMPT_PREVIEW_LENGTH
    },
    promptPreview () {
      if (!this.promptExpandable || this.expanded) return this.promptText
      return this.promptText.slice(0, PROMPT_PREVIEW_LENGTH) + '…'
    },
    displayPrompt () {
      return this.expanded ? this.promptText : this.promptPreview
    },
    scheduleText () {
      return formatSchedule(this.spec)
    },
    stateMeta () {
      return proposalStateMeta(this.proposal && this.proposal.state)
    },
    isPending () {
      return !!this.proposal && this.proposal.state === 'pending'
    },
    isSubmitting () {
      return !!(this.proposal && this.proposal._submitting)
    },
    taskDeleted () {
      return !!(this.proposal && this.proposal.state === 'confirmed' && this.proposal.taskState === 'deleted')
    },
    skillHint () {
      const count = Number(this.proposal && this.proposal.enabledWorkSkillCount) || 0
      if (count <= 0) {
        return '当前没有启用的工作技能；任务每次执行时仍可使用工作台内置工具，请确认无人值守工具的安全范围。'
      }
      return `当前启用 ${count} 个工作技能；任务每次执行时会按你届时启用的技能运行，请确认无人值守工具的安全范围。`
    }
  },
  watch: {
    'proposal.id' () {
      this.expanded = false
    }
  }
}
</script>

<style scoped>
.schedule-proposal-card {
  margin-top: 10px;
  padding: 12px 14px;
  border: 1px solid #e4e7ed;
  border-left: 3px solid #7b61ff;
  border-radius: 6px;
  background: #fafaff;
  color: #303133;
}
.schedule-proposal-card.is-confirmed {
  border-left-color: #67c23a;
}
.schedule-proposal-card.is-cancelled,
.schedule-proposal-card.is-expired {
  border-left-color: #c0c4cc;
  background: #f7f7f7;
}
.proposal-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #909399;
}
.proposal-label {
  font-weight: 600;
  color: #606266;
}
.schedule-mode-tag.is-work {
  padding: 1px 6px;
  border-radius: 3px;
  background: #f0ebff;
  color: #6a4bff;
}
.proposal-state {
  margin-left: auto;
  padding: 1px 8px;
  border-radius: 10px;
  background: #f4f4f5;
  color: #909399;
}
.proposal-state.is-pending {
  background: #fdf6ec;
  color: #e6a23c;
}
.proposal-state.is-confirmed {
  background: #f0f9eb;
  color: #67c23a;
}
.proposal-title {
  margin-top: 8px;
  font-size: 14px;
  font-weight: 600;
}
.proposal-prompt {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.6;
  color: #606266;
}
.proposal-prompt-text {
  white-space: pre-wrap;
  word-break: break-word;
}
.proposal-prompt-text:not(.is-expanded) {
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.proposal-prompt-toggle {
  padding: 0;
  margin-top: 2px;
}
.proposal-meta {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  font-size: 12px;
  color: #909399;
}
.proposal-prompt-warning {
  margin-top: 8px;
  padding: 6px 8px;
  border-radius: 4px;
  background: #fdf6ec;
  color: #e6a23c;
  font-size: 12px;
  line-height: 1.5;
  word-break: break-word;
}
.proposal-skill-hint {
  margin-top: 8px;
  padding: 6px 8px;
  border-radius: 4px;
  background: #fff8e6;
  color: #b88230;
  font-size: 12px;
  line-height: 1.5;
}
.proposal-error {
  margin-top: 8px;
  padding: 6px 8px;
  border-radius: 4px;
  background: #fef0f0;
  color: #f56c6c;
  font-size: 12px;
  line-height: 1.5;
  word-break: break-word;
}
.proposal-actions {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.proposal-deleted {
  font-size: 12px;
  color: #f56c6c;
}
</style>
