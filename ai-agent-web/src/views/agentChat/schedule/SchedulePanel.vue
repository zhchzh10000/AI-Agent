<template>
  <div class="schedule-panel">
    <div class="schedule-panel-header">
      <div class="schedule-panel-title">
        <button type="button" class="schedule-back" title="返回对话" @click="$emit('close')">
          <i class="el-icon-back"></i>
          <span>返回对话</span>
        </button>
        <h2>定时任务</h2>
      </div>
      <div class="schedule-panel-header-right">
        <span class="schedule-quota">{{ quotaText }}</span>
        <el-button
          type="primary"
          size="small"
          icon="el-icon-plus"
          :disabled="!canCreateMore"
          @click="openCreate"
        >新建任务</el-button>
      </div>
    </div>

    <div class="schedule-filters">
      <button
        v-for="tab in tabs"
        :key="tab.key"
        type="button"
        class="schedule-filter"
        :class="{ active: filter === tab.key }"
        @click="filter = tab.key"
      >
        {{ tab.label }}
        <span class="schedule-filter-count">{{ counts[tab.key] }}</span>
      </button>
    </div>

    <div v-if="!tasks.length" class="schedule-empty">
      <i class="el-icon-time"></i>
      <p>还没有定时任务</p>
      <span>创建一个任务，到点由服务端自动执行。</span>
      <el-button type="primary" size="small" :disabled="!canCreateMore" @click="openCreate">
        创建定时任务
      </el-button>
    </div>
    <div v-else-if="!filteredTasks.length" class="schedule-empty is-filter">
      当前分组暂无任务
    </div>
    <div v-else class="schedule-grid">
      <ScheduleCard
        v-for="task in filteredTasks"
        :key="task.id"
        :task="task"
        :can-create-more="canCreateMore"
        :can-enable-more="canEnableMore"
        @edit="openEdit"
        @copy="openCopy"
        @pause="pauseTask"
        @resume="resumeTask"
        @delete="deleteTask"
        @execute="executeTask"
        @history="openHistory"
        @view="viewTask"
      />
    </div>

    <ScheduleFormDialog
      :visible="formVisible"
      :mode="formMode"
      :task="formTask"
      :agents="formAgents"
      :models="options.models"
      :current-agent-id="currentAgentId"
      :lock-agent-id="lockAgentId"
      :quota="formQuota"
      :workbench-enabled="options.workbenchEnabled"
      :can-use-workbench="options.canUseWorkbench"
      :enabled-work-skill-count="options.enabledWorkSkillCount"
      :general-schedule-enabled="options.generalScheduleEnabled"
      @close="formVisible = false"
      @saved="handleSaved"
    />

    <ScheduleHistoryDialog
      :visible="historyVisible"
      :task="historyTask"
      @close="historyVisible = false"
      @open-session="payload => $emit('open-session', payload)"
    />
  </div>
</template>

<script>
import { getScheduleOptions, executeSchedule, pauseSchedule, resumeSchedule, deleteSchedule } from '@/api/schedule'
import ScheduleCard from './ScheduleCard.vue'
import ScheduleFormDialog from './ScheduleFormDialog.vue'
import ScheduleHistoryDialog from './ScheduleHistoryDialog.vue'

export default {
  name: 'SchedulePanel',
  components: { ScheduleCard, ScheduleFormDialog, ScheduleHistoryDialog },
  props: {
    visible: { type: Boolean, default: false },
    tasks: { type: Array, default: () => [] },
    currentAgentId: { type: [String, Number], default: null },
    /** 发布页锁定当前已发布智能体；为空时管理端保持原有自由选择 */
    lockAgentId: { type: [String, Number], default: null },
    quota: {
      type: Object,
      default: () => ({ total: 0, enabled: 0, maxTotal: 50, maxEnabled: 3, maxWorkEnabled: 2 })
    }
  },
  data () {
    return {
      filter: 'all',
      tabs: [
        { key: 'all', label: '全部' },
        { key: 'enabled', label: '已启用' },
        { key: 'paused', label: '已暂停' },
        { key: 'completed', label: '已结束' }
      ],
      options: {
        agents: [],
        models: [],
        workbenchEnabled: false,
        canUseWorkbench: false,
        enabledWorkSkillCount: 0,
        generalScheduleEnabled: false,
        generalAgent: null,
        maxTotal: 0,
        maxEnabled: 0,
        maxWorkEnabled: 0
      },
      optionsLoading: false,
      formVisible: false,
      formMode: 'create',
      formTask: null,
      historyVisible: false,
      historyTask: null
    }
  },
  computed: {
    counts () {
      const result = { all: this.tasks.length, enabled: 0, paused: 0, completed: 0 }
      for (const task of this.tasks) {
        if (result[task.state] != null) result[task.state] += 1
      }
      return result
    },
    filteredTasks () {
      if (this.filter === 'all') return this.tasks
      return this.tasks.filter(task => task.state === this.filter)
    },
    /** 容量上限以后端 options 返回的 wanji.schedule.* 配置为准，未返回时回退旧默认值 */
    quotaLimits () {
      return {
        maxTotal: Number(this.options.maxTotal) || Number(this.quota.maxTotal) || 50,
        maxEnabled: Number(this.options.maxEnabled) || Number(this.quota.maxEnabled) || 3,
        maxWorkEnabled: Number(this.options.maxWorkEnabled) || Number(this.quota.maxWorkEnabled) || 2
      }
    },
    quotaText () {
      const total = Number(this.quota.total || 0)
      const enabled = Number(this.quota.enabled || 0)
      return '任务 ' + total + '/' + this.quotaLimits.maxTotal
        + ' · 已启用 ' + enabled + '/' + this.quotaLimits.maxEnabled
    },
    workEnabledCount () {
      if (this.quota && this.quota.workEnabled != null) {
        return Number(this.quota.workEnabled)
      }
      return this.tasks.filter(task => task.state === 'enabled' && task.mode === 'work').length
    },
    formQuota () {
      return {
        ...this.quota,
        ...this.quotaLimits,
        workEnabled: this.workEnabledCount
      }
    },
    formAgents () {
      const list = (this.options.agents || []).slice()
      const general = this.options.generalAgent
      if (general && general.canUseGeneralWork) {
        list.push({
          id: general.id,
          name: general.name,
          uniqueKey: general.uniqueKey,
          agentType: 'GENERAL',
          scopeMode: 'DYNAMIC',
          canUseGeneralWork: !!general.canUseGeneralWork,
          accessibleKbCount: Number(general.accessibleKbCount || 0),
          accessibleKbHardLimit: Number(general.accessibleKbHardLimit || 200),
          knowledgeScopeOk: general.knowledgeScopeOk !== false,
          enabledWorkSkillCount: Number(general.enabledWorkSkillCount || 0),
          libraries: []
        })
      }
      if (this.lockAgentId != null) {
        return list.filter(agent => String(agent.id) === String(this.lockAgentId))
      }
      return list
    },
    canCreateMore () {
      return !this.optionsLoading
        && this.formAgents.length > 0
        && Number(this.quota.total || 0) < this.quotaLimits.maxTotal
    },
    canEnableMore () {
      return Number(this.quota.enabled || 0) < this.quotaLimits.maxEnabled
    }
  },
  watch: {
    visible (value) {
      if (value) {
        this.loadOptions(true)
      } else {
        // 面板隐藏时关闭 append-to-body 的弹窗，避免残留
        this.formVisible = false
        this.historyVisible = false
      }
    }
  },
  mounted () {
    if (this.visible) this.loadOptions(true)
  },
  methods: {
    async loadOptions (force) {
      if (this.optionsLoading) return
      if (!force && this.options.agents.length) return
      this.optionsLoading = true
      try {
        const res = await getScheduleOptions()
        if (res && res.code === 200 && res.data) {
          this.options = {
            agents: res.data.agents || [],
            models: res.data.models || [],
            workbenchEnabled: !!res.data.workbenchEnabled,
            canUseWorkbench: !!res.data.canUseWorkbench,
            enabledWorkSkillCount: Number(res.data.enabledWorkSkillCount || 0),
            generalScheduleEnabled: !!res.data.generalScheduleEnabled,
            generalAgent: res.data.generalAgent || null,
            maxTotal: Number(res.data.maxTotal || 0),
            maxEnabled: Number(res.data.maxEnabled || 0),
            maxWorkEnabled: Number(res.data.maxWorkEnabled || 0)
          }
        }
      } catch (e) {
        // 全局请求拦截器已提示
      } finally {
        this.optionsLoading = false
      }
    },
    openCreate () {
      if (!this.canCreateMore) {
        this.$message.warning('单个用户最多创建 ' + this.quotaLimits.maxTotal + ' 个定时任务')
        return
      }
      this.formMode = 'create'
      this.formTask = null
      this.formVisible = true
    },
    openEdit (task) {
      this.formMode = 'edit'
      this.formTask = task
      this.formVisible = true
    },
    openCopy (task) {
      if (!this.canCreateMore) {
        this.$message.warning('单个用户最多创建 ' + this.quotaLimits.maxTotal + ' 个定时任务')
        return
      }
      this.formMode = 'copy'
      this.formTask = task
      this.formVisible = true
    },
    handleSaved () {
      this.formVisible = false
      this.$emit('refresh')
    },
    async pauseTask (task) {
      try {
        await pauseSchedule(task.id)
        this.$message.success('任务已暂停')
        this.$emit('refresh')
      } catch (e) { /* 全局提示 */ }
    },
    async resumeTask (task) {
      if (!this.canEnableMore) {
        this.$message.warning('同时启用的定时任务最多 ' + this.quotaLimits.maxEnabled + ' 个，请先暂停其他任务')
        return
      }
      try {
        await resumeSchedule(task.id)
        this.$message.success('任务已恢复')
        this.$emit('refresh')
      } catch (e) { /* 全局提示 */ }
    },
    deleteTask (task) {
      this.$confirm('删除后停止调度，保留原有聊天记录', '删除定时任务', {
        type: 'warning',
        confirmButtonText: '删除',
        cancelButtonText: '取消'
      }).then(async () => {
        try {
          await deleteSchedule(task.id)
          this.$message.success('任务已删除')
          this.$emit('refresh')
        } catch (e) { /* 全局提示 */ }
      }).catch(() => {})
    },
    async executeTask (task) {
      try {
        const res = await executeSchedule(task.id)
        const runId = res && res.code === 200 ? res.data : null
        this.$emit('open-session', { task, runId })
      } catch (e) { /* 全局提示 */ }
    },
    openHistory (task) {
      this.historyTask = task
      this.historyVisible = true
    },
    viewTask (task) {
      this.$emit('open-session', { task })
    }
  }
}
</script>

<style scoped>
.schedule-panel {
  height: 100%;
  overflow-y: auto;
  padding: 32px 5%;
  box-sizing: border-box;
}
.schedule-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  max-width: 1050px;
  margin: 0 auto;
}
.schedule-panel-title {
  display: flex;
  align-items: center;
  gap: 18px;
  min-width: 0;
}
.schedule-panel-title h2 {
  margin: 0;
  font-size: 25px;
  font-weight: 600;
  color: #1f2329;
}
.schedule-back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 0;
  border: none;
  background: transparent;
  color: #646a73;
  font-size: 13px;
  cursor: pointer;
}
.schedule-back:hover { color: #5146d4; }
.schedule-panel-header-right {
  display: flex;
  align-items: center;
  gap: 14px;
  flex: none;
}
.schedule-quota {
  color: #8b93a7;
  font-size: 12px;
  white-space: nowrap;
}
.schedule-filters {
  display: flex;
  align-items: center;
  gap: 24px;
  max-width: 1050px;
  margin: 22px auto 18px;
  border-bottom: 1px solid #edf0f5;
  overflow-x: auto;
}
.schedule-filter {
  position: relative;
  padding: 0 0 12px;
  border: none;
  background: transparent;
  color: #646a73;
  font-size: 14px;
  white-space: nowrap;
  cursor: pointer;
}
.schedule-filter.active {
  color: #5146d4;
  font-weight: 600;
}
.schedule-filter.active::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -1px;
  height: 2px;
  border-radius: 1px;
  background: #5146d4;
}
.schedule-filter-count {
  margin-left: 4px;
  color: #a0a6b4;
  font-size: 12px;
}
.schedule-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  max-width: 1050px;
  margin: 0 auto;
}
.schedule-empty {
  max-width: 1050px;
  margin: 64px auto 0;
  padding: 48px 20px;
  text-align: center;
  color: #8b93a7;
}
.schedule-empty i {
  font-size: 42px;
  color: #c8cdd9;
}
.schedule-empty p {
  margin: 14px 0 6px;
  color: #3f4652;
  font-size: 16px;
  font-weight: 500;
}
.schedule-empty span {
  display: block;
  margin-bottom: 18px;
  font-size: 13px;
}
.schedule-empty.is-filter {
  margin-top: 40px;
  padding: 36px 20px;
  font-size: 13px;
}
@media (max-width: 780px) {
  .schedule-panel {
    padding: 22px 16px;
  }
  .schedule-panel-header {
    align-items: flex-start;
  }
  .schedule-panel-title {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
  .schedule-panel-title h2 { font-size: 21px; }
  .schedule-grid {
    grid-template-columns: 1fr;
  }
  .schedule-quota { display: none; }
}
</style>
