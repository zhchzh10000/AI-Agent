<template>
  <el-dialog
    :visible="visible"
    :title="dialogTitle"
    width="600px"
    top="6vh"
    custom-class="schedule-form-dialog"
    :close-on-click-modal="false"
    append-to-body
    @close="$emit('close')"
  >
    <div class="schedule-form-body">
      <div class="schedule-form-row">
        <label class="schedule-label">任务标题</label>
        <el-input
          v-model="form.title"
          maxlength="64"
          show-word-limit
          placeholder="例如：每周项目进展摘要"
        />
      </div>

      <div class="schedule-form-row">
        <label class="schedule-label">任务内容</label>
        <el-input
          v-model="form.prompt"
          type="textarea"
          :rows="4"
          maxlength="8000"
          show-word-limit
          placeholder="到点后要执行的问题或指令"
        />
      </div>

      <div class="schedule-form-row">
        <label class="schedule-label">执行模式</label>
        <el-radio-group v-model="form.mode" :disabled="modeLocked || submitting">
          <el-radio-button label="chat" :disabled="isGeneralAgent">对话模式</el-radio-button>
          <el-radio-button label="work" :disabled="!workModeAvailable">工作模式</el-radio-button>
        </el-radio-group>
        <div v-if="isGeneralAgent" class="schedule-field-hint schedule-field-hint--block">
          通用智能体仅支持工作模式定时任务。
        </div>
        <div v-else-if="form.mode === 'work'" class="schedule-field-hint schedule-field-hint--block">
          {{ workSkillHint }}
        </div>
        <div v-else-if="!workModeAvailable" class="schedule-field-hint schedule-field-hint--block">
          {{ workUnavailableHint }}
        </div>
        <div v-if="modeLocked && !isGeneralAgent" class="schedule-field-hint schedule-field-hint--block">
          执行模式创建后不可切换，如需变更请复制任务。
        </div>
      </div>

      <div class="schedule-form-grid">
        <div class="schedule-form-col">
          <label class="schedule-label">执行周期</label>
          <el-select v-model="form.frequency" :disabled="submitting">
            <el-option
              v-for="option in frequencyOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </div>
        <div class="schedule-form-col">
          <label class="schedule-label">{{ isHourly ? '每小时第几分' : '执行时间' }}</label>
          <el-select v-if="isHourly" v-model="form.hourlyMinute" :disabled="submitting">
            <el-option
              v-for="minute in minuteOptions"
              :key="minute"
              :label="Number(minute) + ' 分'"
              :value="minute"
            />
          </el-select>
          <el-time-picker
            v-else
            v-model="form.time"
            value-format="HH:mm"
            format="HH:mm"
            :clearable="false"
            placeholder="选择时间"
          />
        </div>
      </div>

      <div v-if="isOnce" class="schedule-form-row">
        <label class="schedule-label">执行日期</label>
        <el-date-picker
          v-model="form.date"
          type="date"
          value-format="yyyy-MM-dd"
          placeholder="选择日期"
          :picker-options="datePickerOptions"
        />
      </div>

      <div v-if="isWeekly" class="schedule-form-row">
        <label class="schedule-label">执行星期</label>
        <el-checkbox-group v-model="form.weekdays" class="schedule-weekdays">
          <el-checkbox v-for="day in weekdayOptions" :key="day.value" :label="day.value">
            {{ day.label }}
          </el-checkbox>
        </el-checkbox-group>
      </div>

      <div v-if="isMonthly" class="schedule-form-row">
        <label class="schedule-label">每月执行日</label>
        <el-input-number v-model="form.monthDay" :min="1" :max="31" controls-position="right" />
        <span class="schedule-field-hint">该月不存在该日期时跳过该月</span>
      </div>

      <div class="schedule-form-grid">
        <div class="schedule-form-col">
          <label class="schedule-label">智能体</label>
          <el-select
            v-model="form.agentId"
            :disabled="agentLocked || submitting"
            filterable
            placeholder="选择智能体"
          >
            <el-option
              v-for="agent in agents"
              :key="agent.id"
              :label="agent.name"
              :value="agent.id"
            />
          </el-select>
        </div>
        <div class="schedule-form-col">
          <label class="schedule-label">对话模型</label>
          <el-select
            v-if="!isGeneralAgent"
            v-model="form.modelId"
            clearable
            placeholder="默认模型"
            :disabled="submitting"
          >
            <el-option
              v-for="model in models"
              :key="model.id"
              :label="model.name"
              :value="model.id"
            />
          </el-select>
          <div v-else class="schedule-general-model-hint">使用通用智能体会话快照模型</div>
        </div>
      </div>

      <div
        class="schedule-knowledge-hint"
        :class="{ 'is-warning': isGeneralAgent && !generalKnowledgeScopeOk }"
      >
        <i class="el-icon-collection"></i>
        <span>{{ isGeneralAgent ? generalKnowledgeHint : knowledgeHint }}</span>
      </div>

      <div v-if="quotaHint" class="schedule-quota-hint">{{ quotaHint }}</div>
      <div v-if="agentUnavailable" class="schedule-warning">
        当前智能体已删除或不可见，无法保存；可取消后删除任务，或复制到其他智能体。
      </div>
      <div v-if="isEdit && task && task.state === 'completed'" class="schedule-warning">
        保存后任务将恢复启用；若已启用任务达到上限，请先暂停其他任务。
      </div>
    </div>

    <span slot="footer" class="schedule-dialog-footer">
      <el-button @click="$emit('close')">取消</el-button>
      <el-button
        type="primary"
        :loading="submitting"
        :disabled="agentUnavailable || (isGeneralAgent && !generalKnowledgeScopeOk)"
        @click="submit"
      >
        {{ submitText }}
      </el-button>
    </span>
  </el-dialog>
</template>

<script>
import { createSchedule, updateSchedule } from '@/api/schedule'
import { FREQUENCY_OPTIONS, WEEKDAY_OPTIONS } from './constants'

const MINUTE_OPTIONS = Array.from({ length: 60 }, (_, index) => String(index).padStart(2, '0'))

export default {
  name: 'ScheduleFormDialog',
  props: {
    visible: { type: Boolean, default: false },
    mode: { type: String, default: 'create' }, // create | edit | copy
    task: { type: Object, default: null },
    agents: { type: Array, default: () => [] },
    models: { type: Array, default: () => [] },
    currentAgentId: { type: [String, Number], default: null },
    /** 发布页锁定当前已发布智能体；为空时管理端保持原有自由选择 */
    lockAgentId: { type: [String, Number], default: null },
    quota: { type: Object, default: () => ({ total: 0, enabled: 0, maxTotal: 50, maxEnabled: 3, maxWorkEnabled: 2 }) },
    workbenchEnabled: { type: Boolean, default: false },
    canUseWorkbench: { type: Boolean, default: false },
    enabledWorkSkillCount: { type: Number, default: 0 },
    generalScheduleEnabled: { type: Boolean, default: false }
  },
  data () {
    return {
      frequencyOptions: FREQUENCY_OPTIONS,
      weekdayOptions: WEEKDAY_OPTIONS,
      minuteOptions: MINUTE_OPTIONS,
      submitting: false,
      initializingForm: false,
      form: this.emptyForm()
    }
  },
  computed: {
    isEdit () {
      return this.mode === 'edit'
    },
    isCopy () {
      return this.mode === 'copy'
    },
    dialogTitle () {
      if (this.isEdit) return '编辑定时任务'
      if (this.isCopy) return '复制定时任务'
      return '新建定时任务'
    },
    submitText () {
      if (this.isEdit) return '保存修改'
      if (this.isCopy) return '创建副本'
      return '创建任务'
    },
    agentLocked () {
      return this.isEdit || this.lockAgentId != null
    },
    modeLocked () {
      return this.isEdit || this.isGeneralAgent
    },
    isGeneralAgent () {
      return !!(this.selectedAgent && this.selectedAgent.agentType === 'GENERAL')
    },
    workModeAvailable () {
      if (this.isGeneralAgent) {
        return !!(this.selectedAgent && this.selectedAgent.canUseGeneralWork)
      }
      return this.canUseWorkbench
    },
    workSkillHint () {
      const count = Number(this.isGeneralAgent
        ? (this.selectedAgent ? this.selectedAgent.enabledWorkSkillCount : 0)
        : this.enabledWorkSkillCount)
      if (count > 0) {
        return '将使用你当前启用的 ' + count + ' 个工作技能，由服务端自动执行；请确认技能与工具的安全范围。'
      }
      return '当前没有启用的工作技能，任务只会使用工作台内置工具。'
    },
    workUnavailableHint () {
      if (this.isGeneralAgent) {
        if (!this.selectedAgent || !this.selectedAgent.workAvailable) {
          return '通用智能体工作模式未开放，请联系管理员。'
        }
        return '当前账号没有通用工作模式权限。'
      }
      if (!this.workbenchEnabled) return '工作模式未开放，请联系管理员。'
      return '当前账号没有工作模式权限。'
    },
    isHourly () {
      return this.form.frequency === 'hourly'
    },
    isOnce () {
      return this.form.frequency === 'once'
    },
    isWeekly () {
      return this.form.frequency === 'weekly'
    },
    isMonthly () {
      return this.form.frequency === 'monthly'
    },
    selectedAgent () {
      return this.agents.find(agent => String(agent.id) === String(this.form.agentId)) || null
    },
    knowledgeHint () {
      if (!this.selectedAgent) return '请选择智能体'
      const libraries = this.selectedAgent.libraries || []
      if (!libraries.length) return '该智能体未绑定知识库，本轮不进行知识库检索'
      return '将使用该智能体绑定的知识库（' + libraries.length + ' 个）'
    },
    generalKnowledgeScopeOk () {
      return !this.isGeneralAgent || !this.selectedAgent
        || this.selectedAgent.knowledgeScopeOk !== false
    },
    generalKnowledgeHint () {
      const agent = this.selectedAgent
      if (!agent) return '请选择智能体'
      const count = Number(agent.accessibleKbCount || 0)
      const limit = Number(agent.accessibleKbHardLimit || 200)
      if (agent.knowledgeScopeOk === false) {
        return '当前可访问知识库 ' + count + ' 个，超过平台上限 ' + limit
          + ' 个，无法创建；请联系管理员调整范围或上限。'
      }
      if (count <= 0) {
        return '当前没有可访问的知识库，任务将只使用通用工作技能/工具。'
      }
      return '将使用你当前可访问的全部 ' + count + ' 个知识库。'
    },
    agentUnavailable () {
      return this.isEdit
        && this.form.agentId != null
        && !this.agents.some(agent => String(agent.id) === String(this.form.agentId))
    },
    quotaHint () {
      if (!this.visible) return ''
      const total = Number(this.quota.total || 0)
      const enabled = Number(this.quota.enabled || 0)
      const maxTotal = Number(this.quota.maxTotal || 50)
      const maxEnabled = Number(this.quota.maxEnabled || 3)
      if (this.mode !== 'edit' && total >= maxTotal) {
        return '单个用户最多创建 ' + maxTotal + ' 个定时任务，请先删除不再使用的任务'
      }
      const willEnable = this.mode !== 'edit' || (this.task && this.task.state === 'completed')
      if (willEnable && enabled >= maxEnabled) {
        return '同时启用的定时任务最多 ' + maxEnabled + ' 个，请先暂停其他任务'
      }
      if (willEnable && this.form.mode === 'work') {
        const workEnabled = Number(this.quota.workEnabled || 0)
        const maxWorkEnabled = Number(this.quota.maxWorkEnabled || 2)
        if (workEnabled >= maxWorkEnabled) {
          return '同时启用的工作模式定时任务最多 ' + maxWorkEnabled + ' 个，请先暂停其他工作任务'
        }
      }
      return ''
    },
    datePickerOptions () {
      return {
        disabledDate: date => {
          const start = new Date()
          start.setHours(0, 0, 0, 0)
          return date.getTime() < start.getTime()
        }
      }
    }
  },
  watch: {
    visible (value) {
      if (value) this.initForm()
    },
    task () {
      if (this.visible) this.initForm()
    },
    'form.agentId' (value) {
      if (!this.visible || this.initializingForm) return
      const agent = this.agents.find(item => String(item.id) === String(value))
      if (agent && agent.agentType === 'GENERAL') {
        this.form.mode = 'work'
        this.form.modelId = null
      } else if (!this.isEdit && this.form.mode === 'work') {
        this.form.mode = 'chat'
      }
    }
  },
  methods: {
    emptyForm () {
      return {
        title: '',
        prompt: '',
        agentId: null,
        modelId: null,
        mode: 'chat',
        frequency: 'daily',
        time: '09:00',
        hourlyMinute: '00',
        date: '',
        weekdays: [1],
        monthDay: 1
      }
    },
    initForm () {
      this.initializingForm = true
      const base = this.emptyForm()
      const spec = this.task && this.task.spec ? JSON.parse(JSON.stringify(this.task.spec)) : null
      if ((this.isEdit || this.isCopy) && spec) {
        base.title = spec.title || ''
        base.prompt = spec.prompt || ''
        base.agentId = spec.agentId != null ? spec.agentId : this.currentAgentId
        base.modelId = spec.modelId != null ? spec.modelId : null
        base.mode = spec.mode === 'work' ? 'work' : 'chat'
        base.frequency = spec.frequency || 'daily'
        base.time = spec.time || '09:00'
        base.hourlyMinute = base.time && base.time.indexOf(':') >= 0
          ? base.time.split(':')[1]
          : '00'
        base.date = spec.date || ''
        base.weekdays = Array.isArray(spec.weekdays) && spec.weekdays.length
          ? spec.weekdays.slice()
          : [1]
        base.monthDay = spec.monthDay || 1
        if (this.isCopy) {
          base.title = (base.title || '未命名任务') + '副本'
          if (base.frequency === 'once' && this.isPastOnce(base.date, base.time)) {
            base.date = ''
          }
        }
      } else {
        base.agentId = this.resolveDefaultAgentId()
      }
      if (this.lockAgentId != null) {
        const locked = this.agents.find(
          agent => String(agent.id) === String(this.lockAgentId)
        )
        base.agentId = locked ? locked.id : this.lockAgentId
      }
      const targetAgent = this.agents.find(
        agent => String(agent.id) === String(base.agentId)
      )
      if (targetAgent) {
        // 下拉选项按严格相等匹配；统一成选项里的 id 类型，避免显示原始 ID
        base.agentId = targetAgent.id
      }
      if (targetAgent && targetAgent.agentType === 'GENERAL') {
        base.mode = 'work'
        base.modelId = null
      } else if (this.isCopy && base.mode === 'work' && !this.canUseWorkbench) {
        base.mode = 'chat'
      }
      this.form = base
      this.submitting = false
      this.$nextTick(() => {
        this.initializingForm = false
      })
    },
    resolveDefaultAgentId () {
      if (this.lockAgentId != null) {
        const locked = this.agents.find(
          agent => String(agent.id) === String(this.lockAgentId)
        )
        if (locked) return locked.id
      }
      const matched = this.agents.find(
        agent => String(agent.id) === String(this.currentAgentId)
      )
      if (matched) return matched.id
      return this.agents.length ? this.agents[0].id : null
    },
    effectiveTime () {
      return this.isHourly ? '00:' + this.form.hourlyMinute : (this.form.time || '')
    },
    isPastOnce (date, time) {
      if (!date || !time) return true
      const timestamp = new Date(String(date).replace(/-/g, '/') + ' ' + time).getTime()
      return Number.isNaN(timestamp) || timestamp <= Date.now()
    },
    validate () {
      const title = (this.form.title || '').trim()
      if (!title || title.length > 64) return '标题长度需为 1~64 个字符'
      const prompt = (this.form.prompt || '').trim()
      if (!prompt || prompt.length > 8000) return '任务内容长度需为 1~8000 个字符'
      if (!this.selectedAgent) return '请选择智能体'
      if (this.isGeneralAgent) {
        if (!this.workModeAvailable) return this.workUnavailableHint
        if (!this.generalKnowledgeScopeOk) return this.generalKnowledgeHint
      } else if (this.form.mode === 'work' && !this.canUseWorkbench) {
        return this.workUnavailableHint
      }
      const time = this.effectiveTime()
      if (!/^\d{2}:\d{2}$/.test(time)) return '时间格式必须为 HH:mm'
      if (this.isOnce) {
        if (!this.form.date) return '请选择单次执行日期'
        if (this.isPastOnce(this.form.date, time)) return '单次执行时间必须晚于当前时间'
      }
      if (this.isWeekly && (!this.form.weekdays || !this.form.weekdays.length)) {
        return '每周至少选择一个星期'
      }
      if (this.isMonthly && (this.form.monthDay < 1 || this.form.monthDay > 31)) {
        return '每月执行日需在 1~31 之间'
      }
      return ''
    },
    buildPayload () {
      return {
        title: (this.form.title || '').trim(),
        prompt: (this.form.prompt || '').trim(),
        agentId: this.form.agentId,
        modelId: this.isGeneralAgent
          ? null
          : (this.form.modelId != null ? this.form.modelId : null),
        mode: this.isGeneralAgent
          ? 'work'
          : (this.form.mode === 'work' ? 'work' : 'chat'),
        frequency: this.form.frequency,
        time: this.effectiveTime(),
        date: this.isOnce ? this.form.date : '',
        weekdays: this.isWeekly ? this.form.weekdays.slice() : [],
        monthDay: this.isMonthly ? this.form.monthDay : 1
      }
    },
    async submit () {
      const error = this.validate()
      if (error) {
        this.$message.warning(error)
        return
      }
      if (this.quotaHint) {
        this.$message.warning(this.quotaHint)
        return
      }
      this.submitting = true
      try {
        const payload = this.buildPayload()
        if (this.isEdit) {
          await updateSchedule(this.task.id, payload)
          this.$message.success('保存成功')
        } else {
          await createSchedule(payload)
          this.$message.success(this.isCopy ? '副本已创建' : '任务已创建')
        }
        this.$emit('saved')
      } catch (e) {
        // 全局请求拦截器已提示错误
      } finally {
        this.submitting = false
      }
    }
  }
}
</script>

<style scoped>
.schedule-form-body {
  max-height: 68vh;
  overflow-y: auto;
  padding-right: 4px;
}
.schedule-form-row {
  margin-bottom: 16px;
}
.schedule-form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-bottom: 16px;
}
.schedule-form-col {
  min-width: 0;
}
.schedule-label {
  display: block;
  margin-bottom: 7px;
  color: #3f4652;
  font-size: 13px;
  font-weight: 500;
}
.schedule-form-row .el-input,
.schedule-form-row .el-textarea,
.schedule-form-col .el-select,
.schedule-form-col .el-date-editor,
.schedule-form-row .el-date-editor {
  width: 100%;
}
.schedule-weekdays {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
}
.schedule-field-hint {
  margin-left: 10px;
  color: #8b93a7;
  font-size: 12px;
}
.schedule-field-hint--block {
  display: block;
  margin: 8px 0 0;
  line-height: 1.5;
}
.schedule-knowledge-hint {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-bottom: 12px;
  padding: 9px 12px;
  border-radius: 8px;
  background: #f6f7fb;
  color: #646a73;
  font-size: 12px;
  line-height: 18px;
}
.schedule-knowledge-hint i {
  margin-top: 2px;
  color: #5146d4;
}
.schedule-knowledge-hint.is-warning {
  background: #fff7e6;
  color: #b7791f;
}
.schedule-general-model-hint {
  display: flex;
  align-items: center;
  min-height: 40px;
  padding: 0 12px;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  background: #f7f8fa;
  color: #8b93a7;
  font-size: 13px;
}
.schedule-quota-hint,
.schedule-warning {
  margin-bottom: 12px;
  padding: 9px 12px;
  border-radius: 8px;
  background: #fff7e6;
  color: #b7791f;
  font-size: 12px;
  line-height: 18px;
}
.schedule-warning {
  background: #fff1f0;
  color: #cf1322;
}
.schedule-dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
@media (max-width: 640px) {
  .schedule-form-grid {
    grid-template-columns: 1fr;
  }
}
</style>

<style>
.schedule-form-dialog {
  max-width: 94vw;
}
.schedule-form-dialog .el-dialog__body {
  padding-top: 10px;
}
</style>
