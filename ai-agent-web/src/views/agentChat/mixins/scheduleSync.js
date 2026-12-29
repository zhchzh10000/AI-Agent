import { checkPermi } from '@/utils/permission'
import {
  listSchedules,
  getScheduleProgress,
  markScheduleRead
} from '@/api/schedule'

/**
 * 聊天页定时任务同步 mixin。
 *
 * 依赖主组件已有：agentInfo、sessions、currentSessionId、loadMessages、fetchSessions、
 * sessionSwitchLoading、isCurrentSessionStreaming、$router、$message。
 */
export default {
  data () {
    return {
      scheduleOpen: false,
      scheduleTasks: [],
      scheduleProgressBySession: {},
      scheduleLoading: false,
      scheduleTimer: null,
      scheduleInFlight: false,
      schedulePending: false,
      scheduleSeq: 0,
      scheduleDestroyed: false
    }
  },

  computed: {
    canUseSchedule () {
      if (!this.isLoggedIn) return false
      if (!checkPermi(['know:agent:list'])) return false
      if (this.isGeneralAgent) {
        return this.agentInfo.scheduleEnabled === true
      }
      return true
    },
    /** 发布页只展示/操作当前智能体的任务；管理端聊天页保持全部任务 */
    scheduleTasksForCurrentAgent () {
      if (!this.isPublicPage) return this.scheduleTasks
      const agentId = this.agentInfo && this.agentInfo.id
      if (agentId == null) return this.scheduleTasks
      return this.scheduleTasks.filter(task => task && String(task.agentId) === String(agentId))
    },
    /** 当前用户全部任务中启用的工作任务数（配额按用户全局统计） */
    scheduleWorkEnabledCount () {
      return this.scheduleTasks.filter(task => task && task.state === 'enabled' && task.mode === 'work').length
    },
    scheduleTaskBySession () {
      const map = {}
      for (const task of this.scheduleTasks) {
        if (task && task.sessionId != null) map[task.sessionId] = task
      }
      return map
    },
    scheduleUnreadBySession () {
      const map = {}
      for (const task of this.scheduleTasks) {
        if (task && task.unread > 0) map[task.sessionId] = task.unread
      }
      return map
    },
    scheduleUnreadTotal () {
      return this.scheduleTasksForCurrentAgent.reduce((sum, task) => sum + (task.unread || 0), 0)
    },
    scheduleTaskCount () {
      return this.scheduleTasks.length
    },
    scheduleEnabledCount () {
      return this.scheduleTasks.filter(task => task.state === 'enabled').length
    },
    currentScheduleTask () {
      return this.scheduleTaskBySession[this.currentSessionId] || null
    },
    isScheduleRunningForCurrentSession () {
      return !!(this.currentScheduleTask && this.currentScheduleTask.runState === 'running')
    },
    currentScheduleProgress () {
      if (this.currentSessionId == null) return ''
      return this.scheduleProgressBySession[this.currentSessionId] || ''
    }
  },

  watch: {
    currentSessionId () {
      if (this.scheduleOpen) this.scheduleOpen = false
    },
    skillPanelOpen (value) {
      if (value && this.scheduleOpen) this.scheduleOpen = false
    },
    refPanelOpen (value) {
      if (value && this.scheduleOpen) this.scheduleOpen = false
    }
  },

  mounted () {
    if (this.canUseSchedule) {
      this.scheduleRefreshSoon(0)
    }
  },

  beforeDestroy () {
    this.scheduleDestroyed = true
    if (this.scheduleTimer) {
      clearTimeout(this.scheduleTimer)
      this.scheduleTimer = null
    }
  },

  methods: {
    openSchedulePanel () {
      this.scheduleOpen = true
      if (typeof this.closeSkillPanel === 'function') this.closeSkillPanel()
      if (typeof this.closeReferencePanel === 'function') this.closeReferencePanel()
      this.scheduleRefreshSoon(0)
    },

    closeSchedulePanel () {
      this.scheduleOpen = false
      this.scheduleRefreshSoon(200)
    },

    scheduleRefreshSoon (delay) {
      this._scheduleNext(typeof delay === 'number' ? delay : 200)
    },

    _scheduleNext (delay) {
      if (this.scheduleDestroyed || !this.canUseSchedule) return
      if (this.scheduleTimer) clearTimeout(this.scheduleTimer)
      this.scheduleTimer = setTimeout(() => {
        this.scheduleTimer = null
        this.refreshScheduleTasks()
      }, delay == null ? this._nextScheduleDelay() : delay)
    },

    _nextScheduleDelay () {
      if (this.scheduleTasks.some(task => task.runState === 'running')) {
        return 1200
      }
      const dueSoon = this.scheduleTasks.some(task => {
        const seconds = this._secondsUntilRun(task.nextRun)
        return seconds != null && seconds >= -60 && seconds <= 12
      })
      if (dueSoon) return 1200
      const base = this.scheduleOpen ? 5000 : 10000
      return typeof document !== 'undefined' && document.hidden ? Math.max(30000, base) : base
    },

    _secondsUntilRun (nextRun) {
      if (!nextRun) return null
      // Safari 对 yyyy-MM-dd HH:mm 解析不稳定，统一替换为斜杠
      const timestamp = new Date(String(nextRun).replace(/-/g, '/')).getTime()
      if (Number.isNaN(timestamp)) return null
      return Math.round((timestamp - Date.now()) / 1000)
    },

    async refreshScheduleTasks () {
      if (!this.canUseSchedule || this.scheduleDestroyed) return
      if (this.scheduleInFlight) {
        this.schedulePending = true
        return
      }
      this.scheduleInFlight = true
      const seq = ++this.scheduleSeq
      if (!this.scheduleTasks.length) this.scheduleLoading = true
      try {
        const res = await listSchedules({ skipErrorHandler: true })
        if (seq !== this.scheduleSeq || this.scheduleDestroyed) return
        if (res && res.code === 200) {
          this._applyScheduleTasks(res.data || [])
        }
      } catch (e) {
        // 轮询失败保留上一轮数据
      } finally {
        this.scheduleInFlight = false
        this.scheduleLoading = false
        if (this.schedulePending) {
          this.schedulePending = false
          this._scheduleNext(150)
        } else {
          this._scheduleNext()
        }
      }
    },

    _applyScheduleTasks (list) {
      const oldMap = this.scheduleTaskBySession
      this.scheduleTasks = Array.isArray(list) ? list : []
      const newMap = this.scheduleTaskBySession

      const current = newMap[this.currentSessionId]
      if (current) {
        const old = oldMap[current.sessionId]
        const wasRunning = old && old.runState === 'running'
        const nowRunning = current.runState === 'running'
        if (nowRunning) {
          this._fetchScheduleProgress(current)
        } else {
          this.$delete(this.scheduleProgressBySession, current.sessionId)
          if (wasRunning) this._onScheduleRunFinished(current)
        }
      }

      const changedForCurrentAgent = this.scheduleTasks.some(task => {
        const old = oldMap[task.sessionId]
        return old
          && String(task.agentId) === String(this.agentInfo.id)
          && (old.runId !== task.runId || old.runState !== task.runState)
      })
      if (changedForCurrentAgent && typeof this.fetchSessions === 'function') {
        this.fetchSessions()
      }
    },

    async _onScheduleRunFinished (task) {
      if (this.isCurrentSessionStreaming || this.sessionSwitchLoading) return
      if (String(this.currentSessionId) !== String(task.sessionId)) return
      try {
        await this.loadMessages(task.sessionId)
      } catch (e) {
        // 消息加载失败由 loadMessages 自身提示
      }
      this._markScheduleRead(task)
    },

    async _fetchScheduleProgress (task) {
      if (!task) return
      try {
        const res = await getScheduleProgress(task.id)
        if (res && res.code === 200) {
          this.$set(this.scheduleProgressBySession, task.sessionId, res.data || '')
        }
      } catch (e) {
        // 进度轮询失败静默
      }
    },

    async _markScheduleRead (task) {
      if (!task || !task.runId || task.runState === 'running') return
      if (!task.unread || task.unread <= 0) return
      if (typeof document !== 'undefined' && document.hidden) return
      if (this.sessionSwitchLoading) return
      if (String(this.currentSessionId) !== String(task.sessionId)) return
      try {
        await markScheduleRead(task.id, task.runId)
        task.unread = 0
        this.scheduleRefreshSoon(200)
      } catch (e) {
        // 已读失败下次轮询再试
      }
    },

    async openScheduleSession (payload) {
      const task = payload && payload.task ? payload.task : payload
      if (!task) return
      if (payload && payload.runId) {
        task.runState = 'running'
        task.runId = payload.runId
      }
      if (!task.agentUniqueKey) {
        this.$message.error('智能体已删除，无法打开会话')
        return
      }

      const sameAgent = String(task.agentId) === String(this.agentInfo.id)
      if (!sameAgent && this.isPublicPage) {
        this.$message.warning('请在对应智能体的发布页查看该任务')
        return
      }
      this.scheduleOpen = false
      this.scheduleRefreshSoon(200)

      if (sameAgent) {
        let session = this.sessions.find(item => String(item.id) === String(task.sessionId))
        if (!session && typeof this.fetchSessions === 'function') {
          await this.fetchSessions()
          session = this.sessions.find(item => String(item.id) === String(task.sessionId))
        }
        if (!session) {
          this.$message.error('会话已删除，请复制任务重新创建')
          return
        }
        const targetMode = this.isWorkSession(session) ? 'work' : 'chat'
        if (targetMode === 'work' && !this.canUseWorkbench) {
          this.$message.warning('当前账号无工作台权限，无法打开工作模式任务会话')
          return
        }
        if (targetMode !== this.agentMode) {
          this.agentMode = targetMode
          if (targetMode === 'work' && typeof this.loadWorkSkills === 'function') {
            this.loadWorkSkills()
          }
        }
        try {
          await this.loadMessages(task.sessionId)
        } catch (e) {
          // 消息加载失败由 loadMessages 自身提示
        }
        this._markScheduleRead(task)
      } else {
        this.$router.push({
          path: '/agentChat',
          query: {
            id: task.agentId,
            uniqueKey: task.agentUniqueKey,
            name: task.agentName,
            stage: task.agentStage,
            sessionId: task.sessionId
          }
        })
      }
    },

    scheduleRedDotForSession (sessionId) {
      return this.sessionIdsWithRedDot.indexOf(sessionId) !== -1
        || !!this.scheduleUnreadBySession[sessionId]
    },

    scheduleRedDotTitle (sessionId) {
      return this.scheduleUnreadBySession[sessionId]
        ? '定时任务有新结果'
        : '有回答更新'
    },

    scheduleSessionBadge (session) {
      if (!session) return '对话'
      // 工作模式的定时任务会话来源是 workbench，但同样属于定时任务会话
      if (this.scheduleTaskBySession[session.id] || session.source === 'schedule') return '定时'
      if (session.source === 'workbench') return '工作'
      return '对话'
    },

    scheduleSessionBadgeClass (session) {
      if (!session) return 'is-chat'
      if (this.scheduleTaskBySession[session.id] || session.source === 'schedule') return 'is-schedule'
      if (session.source === 'workbench') return 'is-work'
      return 'is-chat'
    }
  }
}
