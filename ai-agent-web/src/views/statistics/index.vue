<template>
  <div class="statistics-container">
    <div class="page-toolbar">
      <div class="toolbar-title-wrap">
        <h2 class="page-title">统计首页</h2>
        <span class="page-subtitle">知识资产、文档分布与智能体趋势</span>
      </div>
      <div class="toolbar-controls">
        <el-date-picker
          v-model="overviewDateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="yyyy-MM-dd"
          size="small"
          :picker-options="datePickerOptions"
          class="overview-date-picker"
        />
        <el-button type="primary" size="small" icon="el-icon-refresh" :loading="overviewLoading" @click="loadOverviewStats">
          刷新
        </el-button>
      </div>
    </div>

    <div class="kpi-section">
      <div class="kpi-card kpi-blue">
        <div class="kpi-icon"><i class="el-icon-folder-opened"></i></div>
        <div class="kpi-body">
          <div class="kpi-value">{{ knowledgeStats.totalCount || 0 }}</div>
          <div class="kpi-label">知识库总数</div>
        </div>
      </div>
      <div class="kpi-card kpi-green">
        <div class="kpi-icon"><i class="el-icon-document"></i></div>
        <div class="kpi-body">
          <div class="kpi-value">{{ displayDocCount }}</div>
          <div class="kpi-label">
            <template v-if="deptDocOverride != null">可用文档数 · {{ deptOverrideName }}</template>
            <template v-else>可用文档数</template>
          </div>
        </div>
      </div>
      <div class="kpi-card kpi-amber">
        <div class="kpi-icon"><i class="el-icon-chat-dot-round"></i></div>
        <div class="kpi-body">
          <div class="kpi-value">{{ agentStats.totalQueryCount || 0 }}</div>
          <div class="kpi-label">询问总数</div>
        </div>
      </div>
      <div class="kpi-card kpi-sky">
        <div class="kpi-icon"><i class="el-icon-success"></i></div>
        <div class="kpi-body">
          <div class="kpi-value">{{ avgOnceResolvedRate }}%</div>
          <div class="kpi-label">平均一次解决率</div>
        </div>
      </div>
      <div class="kpi-card kpi-rose">
        <div class="kpi-icon"><i class="el-icon-pie-chart"></i></div>
        <div class="kpi-body">
          <div class="kpi-value">{{ avgUsageRate }}%</div>
          <div class="kpi-label">使用率</div>
        </div>
      </div>
    </div>

    <div class="dash-grid">
      <home-stat-card
        class="dash-panel dash-panel-dist"
        :knowledge-stats="knowledgeStats"
        :dept-doc-list="deptDocList"
        :loading="knowledgeLoading || deptDocLoading"
        :date-range="knowledgeDateRange"
        :queue-status="queueStatus"
        @select-dept="onSelectDept"
        @refresh-queue="loadQueueStatus"
      />

      <div class="panel dash-panel dash-panel-agent">
        <div class="panel-header panel-header-agent">
          <div class="panel-title-wrap">
            <h3>智能体趋势</h3>
            <span class="panel-hint">左轴看量级与反馈，右轴看比率</span>
          </div>
          <div class="agent-controls">
            <el-select
              v-model="selectedAgentIds"
              multiple
              collapse-tags
              filterable
              clearable
              placeholder="选择智能体（空=全部）"
              size="small"
              class="agent-select"
              @change="onAgentSelectChange"
            >
              <el-option v-for="a in agentList" :key="String(a.id)" :label="a.name || ('ID:' + a.id)" :value="a.id" />
            </el-select>
          </div>
        </div>
        <div class="metric-toggles">
          <button
            v-for="m in metricOptions"
            :key="m.key"
            type="button"
            class="metric-chip"
            :class="{ active: visibleSeries.includes(m.key), 'is-rate': m.isRate }"
            :style="chipStyle(m)"
            @click="toggleMetric(m.key)"
          >
            <i class="chip-dot" :style="{ background: m.color }" />
            <span>{{ m.name }}</span>
            <span class="chip-axis">{{ m.isRate ? '%' : '量' }}</span>
          </button>
        </div>
        <div class="chart-wrap" ref="agentChartRef" v-loading="agentLoading"></div>
      </div>
    </div>
  </div>
</template>

<script>
import * as echarts from 'echarts'
import 'echarts/theme/macarons'
import { getStatisticsKnowledge, getStatisticsDeptDocCount, getStatisticsAgent, list_agent, getProcessStatus } from '@/api/knowledgeBaseManagement'
import HomeStatCard from '@/components/HomeStatCard'

export default {
  name: 'Statistics',
  components: { HomeStatCard },
  data() {
    const end = new Date()
    const start = new Date()
    start.setMonth(start.getMonth() - 1)
    const defaultRange = [this.fmtDate(start), this.fmtDate(end)]
    return {
      overviewDateRange: defaultRange,
      knowledgeDateRange: defaultRange,
      agentDateRange: defaultRange,
      datePickerOptions: {
        disabledDate(time) {
          return time.getTime() > Date.now()
        }
      },
      knowledgeStats: { totalCount: 0, list: [], dailyDocCount: [] },
      deptDocList: [],
      deptDocLoading: false,
      // 部门联动：null=全部（显示全局总数），否则为选中部门的可用文档数覆盖值
      deptDocOverride: null,
      deptOverrideName: '',
      agentStats: { totalQueryCount: 0, dailyStats: [], agentList: [] },
      agentList: [],
      selectedAgentIds: [],
      overviewLoading: false,
      knowledgeLoading: false,
      agentLoading: false,
      /** 文档处理队列回显 */
      queueStatus: { processing: 0, queued: 0 },
      queuePollTimer: null,
      visibleSeries: ['queryCount', 'onceResolvedRate'],
      metricOptions: [
        { key: 'queryCount', name: '询问次数', color: '#2F88FF', isRate: false, chartType: 'bar' },
        { key: 'likeCount', name: '点赞', color: '#22A06B', isRate: false, chartType: 'line' },
        { key: 'dislikeCount', name: '拉踩', color: '#E24B4A', isRate: false, chartType: 'line' },
        { key: 'usageRate', name: '使用率', color: '#F08C2E', isRate: true, chartType: 'line' },
        { key: 'onceResolvedRate', name: '一次解决率', color: '#7B6CFF', isRate: true, chartType: 'line' }
      ],
      agentChart: null,
      _agentChartResizeObserver: null
    }
  },
  computed: {
    /** 与 HomeStatCard 的 isAdmin 保持一致：仅 admin 角色显示"各部门可用文档数"并请求对应接口 */
    isAdmin() {
      const roles = this.$store.getters && this.$store.getters.roles ? this.$store.getters.roles : []
      return Array.isArray(roles) && roles.some(r => r === 'admin')
    },
    totalDocCount() {
      if (!this.knowledgeStats.list) return 0
      return this.knowledgeStats.list.reduce((s, k) => s + (k.docCount || 0), 0)
    },
    /** 可用文档数 KPI：选中部门时显示该部门值，否则全局总数（联动） */
    displayDocCount() {
      return this.deptDocOverride != null ? this.deptDocOverride : this.totalDocCount
    },
    avgUsageRate() {
      const raw = this.agentStats && this.agentStats.periodUsageRate
      if (raw !== undefined && raw !== null && Number.isFinite(Number(raw))) {
        return (Number(raw) * 100).toFixed(2)
      }
      const stats = this.agentStats.dailyStats || []
      const withData = stats.filter(d => d.usageRate != null)
      if (withData.length === 0) return '0.00'
      const sum = withData.reduce((s, d) => s + (d.usageRate || 0) * 100, 0)
      return (sum / withData.length).toFixed(2)
    },
    avgOnceResolvedRate() {
      const stats = this.agentStats.dailyStats || []
      let sumAssistant = 0
      let weightedOnce = 0
      for (const d of stats) {
        const ta = d.totalAssistant || 0
        if (ta > 0) {
          sumAssistant += ta
          weightedOnce += (d.onceResolvedRate || 0) * ta
        }
      }
      if (sumAssistant === 0) return '0.00'
      return ((weightedOnce / sumAssistant) * 100).toFixed(2)
    }
  },
  mounted() {
    this.loadAgentOptions()
    this.loadKnowledgeStats()
    this.loadDeptDocStats()
    this.loadAgentStats()
    window.addEventListener('resize', this.handleResize)
    this.$nextTick(() => this.bindAgentChartResize())
    this.startQueuePoll()
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.handleResize)
    if (this._agentChartResizeObserver) {
      this._agentChartResizeObserver.disconnect()
      this._agentChartResizeObserver = null
    }
    this.agentChart && this.agentChart.dispose()
    this.clearQueuePoll()
  },
  watch: {
    visibleSeries() {
      this.updateAgentChart()
    },
    overviewDateRange: {
      handler(val) {
        if (val && val.length === 2) {
          this.knowledgeDateRange = [...val]
          this.agentDateRange = [...val]
          this.loadKnowledgeStats()
        }
      }
    },
    agentDateRange: {
      handler() {
        if (this.agentDateRange && this.agentDateRange.length === 2) {
          this.loadAgentStats()
        }
      }
    },
    agentStats: {
      deep: true,
      handler() {
        this.$nextTick(() => this.updateAgentChart())
      }
    }
  },
  methods: {
    fmtDate(d) {
      return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0')
    },
    loadOverviewStats() {
      if (!this.overviewDateRange || this.overviewDateRange.length !== 2) return
      this.knowledgeDateRange = [...this.overviewDateRange]
      this.agentDateRange = [...this.overviewDateRange]
      this.overviewLoading = true
      const p1 = this.loadKnowledgeStats()
      const p2 = this.loadDeptDocStats()
      const p3 = this.loadAgentStats()
      Promise.all([p1, p2, p3]).finally(() => { this.overviewLoading = false })
    },
    /** 文档处理队列回显：拉取处理中/待处理 */
    loadQueueStatus() {
      getProcessStatus().then(res => {
        if (res && res.code === 200 && res.data) {
          this.queueStatus = { processing: res.data.processing || 0, queued: res.data.queued || 0 }
        }
      }).catch(() => {})
    },
    startQueuePoll() {
      this.clearQueuePoll()
      this.loadQueueStatus()
      this.queuePollTimer = setInterval(() => {
        this.loadQueueStatus()
      }, 10000)
    },
    clearQueuePoll() {
      if (this.queuePollTimer) {
        clearInterval(this.queuePollTimer)
        this.queuePollTimer = null
      }
    },
    handleResize() {
      this.agentChart && this.agentChart.resize()
    },
    bindAgentChartResize() {
      const wrap = this.$refs.agentChartRef
      if (!wrap || typeof ResizeObserver === 'undefined') return
      if (this._agentChartResizeObserver) this._agentChartResizeObserver.disconnect()
      this._agentChartResizeObserver = new ResizeObserver(() => {
        this.agentChart && this.agentChart.resize()
      })
      this._agentChartResizeObserver.observe(wrap)
    },
    loadAgentOptions() {
      list_agent({ pageNum: 1, pageSize: 9999 }).then(res => {
        if (res && res.code === 200) {
          this.agentList = res.rows || []
        }
      }).catch(() => {
        this.agentList = []
      })
    },
    onAgentSelectChange() {
      if (this.agentDateRange && this.agentDateRange.length === 2) {
        this.loadAgentStats()
      }
    },
    loadKnowledgeStats() {
      const [start, end] = this.knowledgeDateRange || []
      if (!start || !end) return Promise.resolve()
      this.knowledgeLoading = true
      return getStatisticsKnowledge({ startDate: start, endDate: end }).then(res => {
        this.knowledgeLoading = false
        if (res && res.code === 200) {
          this.knowledgeStats = res.data || {}
        } else {
          this.$message.error(res.msg || '加载失败')
        }
      }).catch(() => { this.knowledgeLoading = false })
    },
    loadDeptDocStats() {
      // 普通用户（非 admin）不显示"各部门可用文档数"卡片，也不请求该接口
      if (!this.isAdmin) {
        this.deptDocList = []
        this.deptDocOverride = null
        this.deptOverrideName = ''
        return Promise.resolve()
      }
      this.deptDocLoading = true
      return getStatisticsDeptDocCount().then(res => {
        this.deptDocLoading = false
        if (res && res.code === 200) {
          this.deptDocList = res.data || []
        } else {
          this.deptDocList = []
          if (res && res.code !== 403) this.$message.error(res.msg || '加载部门文档统计失败')
        }
      }).catch(() => { this.deptDocLoading = false; this.deptDocList = [] })
    },
    /** 部门联动：首页可用文档数 KPI 切换为点击部门的值（null=全部，复位全局） */
    onSelectDept(dept) {
      if (!dept) {
        this.deptDocOverride = null
        this.deptOverrideName = ''
      } else {
        this.deptDocOverride = dept.docCount
        this.deptOverrideName = dept.deptName
      }
    },
    loadAgentStats() {
      const [start, end] = this.agentDateRange || []
      if (!start || !end) return Promise.resolve()
      this.agentLoading = true
      const params = { startDate: start, endDate: end }
      if (this.selectedAgentIds && this.selectedAgentIds.length) {
        params.agentIds = this.selectedAgentIds.join(',')
      }
      return getStatisticsAgent(params).then(res => {
        this.agentLoading = false
        if (res && res.code === 200) {
          this.agentStats = res.data || {}
        } else {
          this.$message.error(res.msg || '加载失败')
        }
      }).catch(() => { this.agentLoading = false })
    },
    getDateRangeForChart() {
      const [start, end] = this.agentDateRange || []
      if (!start || !end) return []
      const dates = []
      const s = new Date(start + 'T00:00:00')
      const e = new Date(end + 'T00:00:00')
      for (let d = new Date(s); d <= e; d.setDate(d.getDate() + 1)) {
        dates.push(this.fmtDate(d))
      }
      return dates
    },
    toggleMetric(key) {
      const idx = this.visibleSeries.indexOf(key)
      if (idx >= 0) {
        if (this.visibleSeries.length === 1) return
        this.visibleSeries = this.visibleSeries.filter(k => k !== key)
      } else {
        this.visibleSeries = this.visibleSeries.concat(key)
      }
    },
    chipStyle(m) {
      if (!this.visibleSeries.includes(m.key)) return null
      return {
        borderColor: m.color,
        background: m.color + '14',
        color: '#1f2a37'
      }
    },
    formatAxisDate(dateStr) {
      if (!dateStr || typeof dateStr !== 'string') return dateStr
      const parts = dateStr.split('-')
      if (parts.length !== 3) return dateStr
      return `${Number(parts[1])}/${Number(parts[2])}`
    },
    updateAgentChart() {
      const wrap = this.$refs.agentChartRef
      if (!wrap || this.agentLoading) return
      const daily = this.agentStats.dailyStats || []
      const dateRange = this.getDateRangeForChart()
      const dates = dateRange.length > 0 ? dateRange : daily.map(d => d.date)
      const byDate = {}
      daily.forEach(row => {
        if (row && row.date) byDate[row.date] = row
      })

      const activeKeys = this.visibleSeries.length ? this.visibleSeries : ['queryCount']
      const activeMetrics = this.metricOptions.filter(m => activeKeys.includes(m.key))
      const showCountAxis = activeMetrics.some(m => !m.isRate)
      const showRateAxis = activeMetrics.some(m => m.isRate)

      const series = activeMetrics.map((m) => {
        const data = dates.map(d => {
          const row = byDate[d]
          return row != null ? (row[m.key] ?? 0) : 0
        })
        if (m.chartType === 'bar') {
          return {
            name: m.name,
            type: 'bar',
            yAxisIndex: 0,
            barMaxWidth: 18,
            barGap: '20%',
            data,
            itemStyle: {
              color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                { offset: 0, color: m.color },
                { offset: 1, color: m.color + '99' }
              ]),
              borderRadius: [4, 4, 0, 0]
            },
            emphasis: {
              focus: 'series',
              itemStyle: { color: m.color }
            },
            z: 1
          }
        }
        return {
          name: m.name,
          type: 'line',
          yAxisIndex: m.isRate ? 1 : 0,
          smooth: 0.35,
          showSymbol: dates.length <= 14,
          symbol: 'circle',
          symbolSize: 5,
          data,
          itemStyle: { color: m.color },
          lineStyle: {
            width: m.isRate ? 2.4 : 2,
            color: m.color,
            type: m.isRate ? 'dashed' : 'solid'
          },
          areaStyle: m.isRate
            ? undefined
            : {
              color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                { offset: 0, color: m.color + '33' },
                { offset: 1, color: m.color + '00' }
              ])
            },
          emphasis: {
            focus: 'series',
            scale: true,
            lineStyle: { width: 3 }
          },
          z: m.isRate ? 3 : 2
        }
      })

      if (!this.agentChart) {
        this.agentChart = echarts.init(wrap)
      }

      const labelStep = dates.length > 20 ? Math.ceil(dates.length / 10) : (dates.length > 12 ? 2 : 1)
      const option = {
        backgroundColor: 'transparent',
        animationDuration: 360,
        tooltip: {
          trigger: 'axis',
          confine: true,
          axisPointer: {
            type: showCountAxis && activeMetrics.some(m => m.chartType === 'bar') ? 'shadow' : 'line',
            lineStyle: { color: '#9db5ce', width: 1, type: 'dashed' },
            shadowStyle: { color: 'rgba(47, 136, 255, 0.08)' }
          },
          backgroundColor: '#fff',
          borderColor: '#e8eef6',
          borderWidth: 1,
          padding: [8, 10],
          extraCssText: 'box-shadow: 0 4px 12px rgba(16, 38, 73, 0.1); border-radius: 6px; max-width: 240px;',
          textStyle: { color: '#1f2a37', fontSize: 12, lineHeight: 18 },
          formatter: (params) => {
            if (!params || !params.length) return ''
            const date = params[0].axisValue
            const rows = params.map((p) => {
              const cfg = this.metricOptions.find(c => c.name === p.seriesName)
              const val = p.value
              const display = (cfg && cfg.isRate)
                ? (Number(val) * 100).toFixed(2) + '%'
                : val
              return (
                `<div style="display:flex;align-items:center;justify-content:space-between;gap:12px;line-height:18px;margin-top:4px">` +
                `<span style="color:#5d6b7c;white-space:nowrap">${p.marker}${p.seriesName}</span>` +
                `<span style="font-weight:600;color:#1f2a37;font-variant-numeric:tabular-nums">${display}</span>` +
                `</div>`
              )
            }).join('')
            return `<div style="font-weight:600;font-size:12px;line-height:18px;color:#1f2a37">${date}</div>${rows}`
          }
        },
        legend: { show: false },
        grid: {
          left: showCountAxis ? 8 : 8,
          right: showRateAxis ? 8 : 8,
          bottom: dates.length > 21 ? 28 : 8,
          top: 28,
          containLabel: true
        },
        dataZoom: dates.length > 21
          ? [{
            type: 'inside',
            xAxisIndex: 0,
            filterMode: 'none',
            zoomOnMouseWheel: false,
            moveOnMouseMove: true,
            moveOnMouseWheel: true
          }, {
            type: 'slider',
            height: 14,
            bottom: 2,
            borderColor: '#e8eef6',
            fillerColor: 'rgba(47,136,255,0.12)',
            handleSize: 10,
            showDetail: false,
            brushSelect: false
          }]
          : [],
        xAxis: {
          type: 'category',
          data: dates,
          boundaryGap: showCountAxis && activeMetrics.some(m => m.chartType === 'bar'),
          axisLine: { lineStyle: { color: '#d9e4f0' } },
          axisTick: { show: false },
          axisLabel: {
            color: '#7a8ba0',
            fontSize: 11,
            hideOverlap: true,
            interval: labelStep - 1,
            formatter: (v) => this.formatAxisDate(v)
          }
        },
        yAxis: [
          {
            type: 'value',
            name: showCountAxis ? '数量' : '',
            position: 'left',
            show: showCountAxis,
            minInterval: 1,
            nameTextStyle: { color: '#7a8ba0', fontSize: 11, padding: [0, 0, 0, 0] },
            axisLine: { show: false },
            axisTick: { show: false },
            axisLabel: { color: '#7a8ba0', fontSize: 11 },
            splitLine: {
              show: true,
              lineStyle: { color: 'rgba(106, 153, 201, 0.16)', type: 'dashed' }
            }
          },
          {
            type: 'value',
            name: showRateAxis ? '比率' : '',
            position: 'right',
            show: showRateAxis,
            min: 0,
            max: 1,
            interval: 0.2,
            nameTextStyle: { color: '#7a8ba0', fontSize: 11 },
            axisLine: { show: false },
            axisTick: { show: false },
            axisLabel: {
              color: '#7a8ba0',
              fontSize: 11,
              formatter: v => (Number(v) * 100).toFixed(0) + '%'
            },
            splitLine: { show: false }
          }
        ],
        series: series.length
          ? series
          : [{ type: 'line', data: [] }]
      }
      this.agentChart.setOption(option, { notMerge: true })
      this.$nextTick(() => this.agentChart && this.agentChart.resize())
    }
  }
}
</script>

<style lang="scss" scoped>
.statistics-container {
  height: calc(100vh - 84px);
  min-height: calc(100vh - 84px);
  padding: 12px 16px 14px;
  background: #eef2f7;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.page-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 12px;
  flex-shrink: 0;
}
.toolbar-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.page-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #1a2332;
  letter-spacing: 0.2px;
}
.page-subtitle {
  font-size: 12px;
  color: #7b8794;
}
.toolbar-controls {
  display: flex;
  align-items: center;
  gap: 10px;
}
.overview-date-picker {
  ::v-deep .el-range-input { background: #fff; }
}

.kpi-section {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 12px;
  flex-shrink: 0;
}
.kpi-card {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  padding: 10px 12px 10px 14px;
  background: #fff;
  border-radius: 10px;
  border: 1px solid #e8eef6;
  box-shadow: 0 1px 2px rgba(16, 38, 73, 0.04);
  position: relative;
  overflow: hidden;
  &::before {
    content: '';
    position: absolute;
    left: 0;
    top: 0;
    bottom: 0;
    width: 3px;
  }
}
.kpi-icon {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  flex-shrink: 0;
}
.kpi-body { min-width: 0; }
.kpi-value {
  font-size: 20px;
  font-weight: 700;
  color: #1a2332;
  line-height: 1.15;
  letter-spacing: -0.4px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.kpi-label {
  margin-top: 2px;
  font-size: 12px;
  color: #7b8794;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.kpi-blue {
  &::before { background: #2f88ff; }
  .kpi-icon { background: #eaf3ff; color: #2f88ff; }
}
.kpi-green {
  &::before { background: #22a06b; }
  .kpi-icon { background: #e8f8f0; color: #22a06b; }
}
.kpi-amber {
  &::before { background: #e6a817; }
  .kpi-icon { background: #fff8e6; color: #d4920a; }
}
.kpi-sky {
  &::before { background: #0ea5e9; }
  .kpi-icon { background: #e7f6fd; color: #0ea5e9; }
}
.kpi-rose {
  &::before { background: #ef5d7a; }
  .kpi-icon { background: #ffeff2; color: #ef5d7a; }
}

.dash-grid {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.dash-panel {
  flex: 1 1 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.dash-panel-dist {
  flex: 1.05 1 0;
}
.dash-panel-agent {
  flex: 0.95 1 0;
}
.panel {
  background: #fff;
  border-radius: 12px;
  padding: 12px 16px 10px;
  border: 1px solid #e8eef6;
  box-shadow: 0 1px 2px rgba(16, 38, 73, 0.04);
  min-width: 0;
  box-sizing: border-box;
}
.panel-header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
  flex-shrink: 0;
  h3 {
    margin: 0;
    font-size: 15px;
    font-weight: 600;
    color: #1f2a37;
  }
}
.panel-header-agent {
  align-items: center;
  flex-wrap: wrap;
}
.panel-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.panel-hint {
  font-size: 12px;
  color: #8a97a8;
}
.agent-controls {
  display: flex;
  align-items: center;
  gap: 8px;
}
.agent-select {
  width: 280px;
}
.trend-legend {
  margin-bottom: 6px;
  flex-shrink: 0;
  .el-checkbox-group { display: flex; flex-wrap: wrap; gap: 8px; }
}
.metric-toggles {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.metric-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px solid #e4ebf3;
  background: #f7f9fc;
  color: #6b7785;
  font-size: 12px;
  line-height: 1;
  cursor: pointer;
  transition: all 0.18s ease;
  outline: none;
  .chip-dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    flex-shrink: 0;
    opacity: 0.45;
  }
  .chip-axis {
    font-size: 10px;
    color: #9aa7b5;
    padding: 1px 5px;
    border-radius: 999px;
    background: rgba(148, 163, 184, 0.14);
  }
  &:hover {
    border-color: #c9d7e8;
    color: #3d4a5c;
  }
  &.active {
    font-weight: 600;
    .chip-dot { opacity: 1; }
    .chip-axis {
      color: inherit;
      background: rgba(255, 255, 255, 0.7);
    }
  }
}
.chart-wrap {
  flex: 1;
  min-height: 0;
  height: auto;
  ::v-deep > div { width: 100% !important; height: 100% !important; }
}

@media (max-width: 1100px) {
  .kpi-section {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .statistics-container {
    height: auto;
    min-height: calc(100vh - 84px);
    overflow: auto;
  }
  .dash-grid {
    flex: none;
  }
  .dash-panel,
  .dash-panel-dist,
  .dash-panel-agent {
    flex: none;
    min-height: 280px;
  }
  .chart-wrap {
    height: 260px;
    min-height: 260px;
  }
}
@media (max-width: 640px) {
  .kpi-section {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .agent-select {
    width: 100%;
  }
}
</style>
